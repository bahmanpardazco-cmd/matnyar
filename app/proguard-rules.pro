# The native part of the speech library looks these classes and fields up by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# It also calls the progress function we hand over, by the name "invoke".
-keep interface kotlin.jvm.functions.Function3 { *; }
