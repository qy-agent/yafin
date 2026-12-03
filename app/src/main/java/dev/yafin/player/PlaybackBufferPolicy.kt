package dev.yafin.player

object PlaybackBufferPolicy {
    /** Keep at most 10 seconds and a small byte budget without reducing forward buffering. */
    fun backBufferMs(bitrate: Long?, memoryClassMb: Int): Int {
        val budgetBytes = (memoryClassMb / 16).coerceIn(4, 16) * 1024L * 1024
        val bitsPerSecond = bitrate?.takeIf { it > 0 } ?: 120_000_000L
        return (budgetBytes * 8_000 / bitsPerSecond).coerceAtMost(10_000).toInt()
    }
}
