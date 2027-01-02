package app.matnyar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.matnyar.App
import app.matnyar.data.State
import app.matnyar.work.RecordService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

private const val HOME = "home"
private const val RECORD = "record"
private const val SETTINGS = "settings"

/** All screens, one on top of the other. [wanted] is a meeting that a notification or another app asks to open. */
@Composable
fun Screens(app: App, wanted: MutableStateFlow<String?>) {
    // What is open, by name: a fixed screen or the number of a meeting. Survives a restart of the app.
    val stack = rememberSaveable(
        saver = listSaver<SnapshotStateList<String>, String>({ it.toList() }, { old ->
            old.filter { it != RECORD || RecordService.recording.value != null }.toMutableStateList()
        }),
    ) { mutableStateListOf(HOME) }
    val saved = rememberSaveableStateHolder()
    fun open(screen: String) {
        stack.remove(screen)
        stack.add(screen)
    }
    fun back() {
        if (stack.size > 1) saved.removeState(stack.removeAt(stack.lastIndex))
    }
    BackHandler(stack.size > 1) { back() }

    val asked by wanted.collectAsState()
    LaunchedEffect(asked) {
        asked?.let { open(it) }
        wanted.value = null
    }
    val recorded by RecordService.finished.collectAsState()
    LaunchedEffect(recorded) {
        recorded?.let {
            stack.remove(RECORD)
            if (it.isNotEmpty()) open(it)
        }
        RecordService.finished.value = null
    }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { app.messages.receiveAsFlow().collectLatest { snackbar.showSnackbar(it) } }

    val meetings by app.library.meetings.collectAsState()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Sideways, the camera hole must not cover anything.
        val clear = Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
        AnimatedContent(stack.last(), clear, { fadeIn() togetherWith fadeOut() }, label = "screen") { screen ->
            saved.SaveableStateProvider(screen) {
                when (screen) {
                    HOME -> HomeScreen(app, meetings, open = ::open, record = { open(RECORD) }, settings = { open(SETTINGS) })
                    RECORD -> RecordScreen(app, ::back)
                    SETTINGS -> SettingsScreen(app, ::back)
                    else -> {
                        val meeting = meetings?.find { it.id == screen }
                        when {
                            meeting == null -> LaunchedEffect(meetings == null) {
                                delay(200) // a new meeting may be on its way
                                if (meetings != null) back() // deleted
                            }
                            meeting.state == State.DRAFT -> SetupScreen(app, meeting, ::back)
                            else -> MeetingScreen(app, meeting, ::back)
                        }
                    }
                }
            }
        }
        // Above the buttons at the foot of some screens.
        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 88.dp), Alignment.BottomCenter) { SnackbarHost(snackbar) }
    }
}
