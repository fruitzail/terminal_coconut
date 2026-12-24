# Called from native code by name.
-keep class app.coconut.llm.NativeLlm { *; }
-keep interface app.coconut.llm.NativeLlm$Sink { *; }
-keep class com.termux.terminal.JNI { *; }
# Instantiated by Shizuku in another process.
-keep class app.coconut.shell.PrivilegedShell { *; }
