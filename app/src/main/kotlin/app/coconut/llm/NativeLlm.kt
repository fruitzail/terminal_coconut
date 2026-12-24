package app.coconut.llm

object NativeLlm {
    init { System.loadLibrary("coconut_llm") }

    fun interface Sink { fun onText(utf8: ByteArray) }

    external fun load(backends: ByteArray, path: ByteArray, contextSize: Int, threads: Int): Long
    /** Returns a UTF-8 error message, empty on success. */
    external fun generate(handle: Long, roles: Array<ByteArray>, contents: Array<ByteArray>, maxTokens: Int, sink: Sink): ByteArray
    external fun stop(handle: Long)
    external fun free(handle: Long)
}
