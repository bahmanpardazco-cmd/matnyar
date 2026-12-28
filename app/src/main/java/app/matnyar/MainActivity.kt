package app.matnyar

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

private enum class Mode(val button: Int, val hint: Int) {
    OFFLINE(R.id.offline, R.string.hint_offline),
    GROQ(R.id.online, R.string.hint_online),
    GOOGLE(R.id.google, R.string.hint_google),
}

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val keys by lazy { KeyStorage(this) }
    private val corrections by lazy { CorrectionStore(this) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var offlineEngine: OfflineEngine? = null // only touched on the worker thread
    private var recording: Uri? = null
    private var waitingForPermission = false
    private var running = false
    @Volatile private var cancelled = false

    private val modes by lazy { findViewById<RadioGroup>(R.id.mode) }
    private val split by lazy { findViewById<CheckBox>(R.id.split) }
    private val count by lazy { findViewById<Spinner>(R.id.count) }
    private val pick by lazy { findViewById<Button>(R.id.pick) }
    private val begin by lazy { findViewById<Button>(R.id.begin) }
    private val player by lazy { Player(this) }
    private val minutes by lazy { findViewById<EditText>(R.id.minutes) }
    private val bar by lazy { findViewById<ProgressBar>(R.id.bar) }
    private val status by lazy { findViewById<TextView>(R.id.status) }
    private val result by lazy { findViewById<EditText>(R.id.result) }
    private val mode get() = Mode.entries.first { it.button == modes.checkedRadioButtonId }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        val savedMode = Mode.entries.find { it.name == settings.getString("mode", null) } ?: Mode.OFFLINE
        modes.check(savedMode.button)
        showMode()
        modes.setOnCheckedChangeListener { _, _ -> showMode() }
        count.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.count_auto)) + (2..6).map { getString(R.string.count_people, it) },
        )
        split.isChecked = settings.getBoolean("split", false)
        count.isEnabled = split.isChecked
        split.setOnCheckedChangeListener { _, checked ->
            settings.edit().putBoolean("split", checked).apply()
            count.isEnabled = checked
        }
        findViewById<View>(R.id.correct).setOnClickListener { correctWord() }
        findViewById<View>(R.id.names).setOnClickListener { nameSpeakers() }
        findViewById<View>(R.id.saved).setOnClickListener { showSavedCorrections() }
        findViewById<View>(R.id.key).setOnClickListener { askForKey() }
        pick.setOnClickListener { pickFile() }
        begin.setOnClickListener { if (running) cancelled = true else start() }
        findViewById<View>(R.id.makeMinutes).setOnClickListener { confirmMinutes() }
        findViewById<View>(R.id.copy).setOnClickListener { copy(result) }
        findViewById<View>(R.id.share).setOnClickListener { share(result) }
        findViewById<View>(R.id.copyMinutes).setOnClickListener { copy(minutes) }
        findViewById<View>(R.id.shareMinutes).setOnClickListener { share(minutes) }
        if (state == null) openShared(intent)
    }

    private fun copy(from: TextView) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("text", from.text.toString()))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun share(from: TextView) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, from.text.toString())
        startActivity(Intent.createChooser(send, null))
    }

    override fun onPause() {
        player.pause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openShared(intent)
    }

    override fun onDestroy() {
        cancelled = true
        player.close()
        worker.execute { offlineEngine?.release(); offlineEngine = null }
        worker.shutdown()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun openShared(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { choose(it) }
    }

    /** Opens a recording without transcribing it yet, so that a part of it can be marked first. */
    private fun choose(uri: Uri) {
        if (running) return
        recording = uri
        player.open(uri)
        findViewById<TextView>(R.id.fileName).text = getString(R.string.file_chosen, nameOf(uri))
        begin.isEnabled = true
        status.setText(R.string.ready)
    }

    private fun nameOf(uri: Uri): String {
        val name = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: RuntimeException) {
            null // some apps share files without letting others ask for the name
        }
        return name ?: uri.lastPathSegment.orEmpty()
    }

    private fun confirmMinutes() {
        val transcript = result.text.toString().trim()
        if (transcript.isEmpty()) {
            Toast.makeText(this, R.string.minutes_empty, Toast.LENGTH_LONG).show()
            return
        }
        val key = keys.load()
        if (key == null) {
            askForKey()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.minutes)
            .setMessage(R.string.minutes_confirm)
            .setPositiveButton(R.string.minutes_send) { _, _ -> makeMinutes(transcript, key) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun makeMinutes(transcript: String, key: String) {
        if (running) return
        setRunning(true)
        status.setText(R.string.minutes_working)
        worker.execute {
            var text: String? = null
            val message = try {
                text = writeMinutes(transcript, { task, part -> askGroq(key, task, part, ::checkCancelled) }) {
                    showProgress(R.string.minutes_progress, it)
                }
                getString(R.string.minutes_done)
            } catch (e: CancellationException) {
                getString(R.string.cancelled)
            } catch (e: Exception) {
                getString(R.string.failed, e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                setRunning(false)
                status.text = message
                text?.let {
                    minutes.setText(it)
                    findViewById<View>(R.id.minutesPanel).visibility = View.VISIBLE
                }
            }
        }
    }

    private fun showMode() {
        settings.edit().putString("mode", mode.name).apply()
        findViewById<TextView>(R.id.modeHint).setText(mode.hint)
        findViewById<View>(R.id.key).visibility = if (mode == Mode.GROQ) View.VISIBLE else View.GONE
    }

    private fun askForKey() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            textDirection = View.TEXT_DIRECTION_LTR
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.set_key)
            .setMessage(R.string.key_help)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ -> keys.save(input.text.toString().trim()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Corrects the selected text, or the word at the cursor, and asks where else to apply it. */
    private fun correctWord() {
        val from = minOf(result.selectionStart, result.selectionEnd)
        val to = maxOf(result.selectionStart, result.selectionEnd)
        val range = if (from in 0 until to) from until to else wordAt(result.text, from)
        val wrong = range?.let { result.text.substring(it).trim() }
        if (range == null || wrong.isNullOrEmpty()) {
            Toast.makeText(this, R.string.correct_help, Toast.LENGTH_LONG).show()
            return
        }
        val at = result.text.indexOf(wrong, range.first)
        val input = EditText(this).apply { setText(wrong); selectAll() }
        val everywhere = CheckBox(this).apply { setText(R.string.correct_everywhere) }
        val remember = CheckBox(this).apply { setText(R.string.correct_remember) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.correct_title, wrong))
            .setView(form(listOf(input, everywhere, remember)))
            .setPositiveButton(R.string.save) { _, _ ->
                val right = input.text.toString().trim()
                if (right.isEmpty() || right == wrong) return@setPositiveButton
                if (remember.isChecked) corrections.save(wrong, right)
                if (result.text.startsWith(wrong, at)) result.text.replace(at, at + wrong.length, right)
                if (everywhere.isChecked) {
                    val fixed = applyCorrections(result.text.toString(), mapOf(wrong to right))
                    result.setText(fixed)
                    result.setSelection(minOf(at + right.length, fixed.length))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun form(views: List<View>): View {
        val padding = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.layoutDirection = View.LAYOUT_DIRECTION_RTL
        column.setPadding(padding, padding / 2, padding, 0)
        views.forEach { column.addView(it) }
        return ScrollView(this).apply { addView(column) }
    }

    private fun nameSpeakers() {
        val speakers = speakerNames(result.text.toString())
        if (speakers.isEmpty()) {
            Toast.makeText(this, R.string.names_none, Toast.LENGTH_LONG).show()
            return
        }
        val inputs = speakers.map { name ->
            EditText(this).apply { hint = name; contentDescription = name; setSingleLine() }
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.names)
            .setView(form(inputs))
            .setPositiveButton(R.string.save) { _, _ ->
                val names = speakers.zip(inputs) { old, input -> old to input.text.toString().replace(":", "").trim() }
                    .filter { it.second.isNotEmpty() }.toMap()
                result.setText(renameSpeakers(result.text.toString(), names))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSavedCorrections() {
        val saved = corrections.all().toList()
        val dialog = AlertDialog.Builder(this).setNegativeButton(R.string.close, null)
        if (saved.isEmpty()) {
            dialog.setTitle(R.string.saved).setMessage(R.string.saved_empty)
        } else {
            val items = saved.map { getString(R.string.saved_item, it.first, it.second) }.toTypedArray()
            dialog.setTitle(R.string.saved_help).setItems(items) { _, i ->
                corrections.remove(saved[i].first)
                showSavedCorrections()
            }
        }
        dialog.show()
    }

    @Suppress("DEPRECATION")
    private fun pickFile() {
        val open = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "application/ogg", "video/*"))
        startActivityForResult(open, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, code: Int, data: Intent?) {
        super.onActivityResult(request, code, data)
        if (code == RESULT_OK) data?.data?.let { choose(it) }
    }

    private fun start() {
        val uri = recording ?: return
        if (running) return
        val chosen = mode
        val key = if (chosen == Mode.GROQ) keys.load() else null
        if (chosen == Mode.GROQ && key == null) {
            status.setText(R.string.key_missing)
            askForKey()
            return
        }
        if (chosen == Mode.GOOGLE && !googleReady()) return
        player.pause()
        val part = player.part
        val splitSpeakers = split.isChecked
        val people = count.selectedItemPosition.takeIf { it > 0 }?.plus(1)
        val saved = corrections.all()
        setRunning(true)
        result.setText("")
        status.setText(R.string.reading)
        worker.execute {
            val pcm = File.createTempFile("audio", ".pcm", cacheDir)
            val message = try {
                decodeToPcm(this, uri, part, pcm, ::checkCancelled)
                val turns = if (splitSpeakers) {
                    findTurns(assets, pcm, people) { percent -> showProgress(R.string.finding_speakers, percent) }
                } else null
                checkCancelled()
                val engine = when {
                    key != null -> GroqEngine(key, saved.values)
                    chosen == Mode.GOOGLE && Build.VERSION.SDK_INT >= 33 -> GoogleEngine(applicationContext)
                    else -> offlineEngine ?: OfflineEngine(assets).also { offlineEngine = it }
                }
                var found = false
                val separator = if (turns == null) " " else "\n"
                val offset = part.first / 1_000_000f
                transcribe(pcm, engine, turns, offset, ::checkCancelled, { applyCorrections(it, saved) }) { text, percent ->
                    if (text.isNotEmpty()) {
                        found = true
                        runOnUiThread { result.append(if (result.length() == 0) text else separator + text) }
                    }
                    showProgress(R.string.progress, percent)
                }
                getString(if (found) R.string.done else R.string.no_speech)
            } catch (e: CancellationException) {
                getString(R.string.cancelled)
            } catch (e: Exception) {
                getString(R.string.failed, e.message ?: e.javaClass.simpleName)
            } finally {
                pcm.delete()
            }
            runOnUiThread {
                setRunning(false)
                status.text = message
            }
        }
    }

    /** Checks what the phone's speech service needs, asking for the permission if it is missing. */
    private fun googleReady(): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !SpeechRecognizer.isRecognitionAvailable(this)) {
            status.setText(R.string.google_unavailable)
            return false
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        waitingForPermission = true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
        return false
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (!waitingForPermission) return
        waitingForPermission = false
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) start()
        else status.setText(R.string.mic_denied)
    }

    private fun showProgress(message: Int, percent: Int) = runOnUiThread {
        bar.isIndeterminate = false
        bar.progress = percent
        status.text = getString(message, percent)
    }

    private fun checkCancelled() {
        if (cancelled) throw CancellationException()
    }

    private fun setRunning(value: Boolean) {
        running = value
        if (value) cancelled = false
        pick.isEnabled = !value
        begin.setText(if (value) R.string.cancel else R.string.begin)
        begin.isEnabled = value || recording != null
        findViewById<View>(R.id.makeMinutes).isEnabled = !value
        for (i in 0 until modes.childCount) modes.getChildAt(i).isEnabled = !value
        findViewById<View>(R.id.names).isEnabled = !value // later lines would still carry the old names
        split.isEnabled = !value
        count.isEnabled = !value && split.isChecked
        bar.isIndeterminate = value
        bar.visibility = if (value) View.VISIBLE else View.INVISIBLE
        val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (value) window.addFlags(flag) else window.clearFlags(flag)
    }
}
