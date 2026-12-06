package club.xiaojiawei.hsscript.listener.log

/** Processes screen logs without depending on the game window or native libraries. */
internal class ScreenLogHandler(
    private val onModeChange: (ScreenModeChange) -> Unit,
    private val onOtherLine: (String) -> Unit = {},
) {
    private var dealing = false

    fun resetDealing() {
        dealing = false
    }

    fun readOldLog(readLine: () -> String?) {
        var lastChange: ScreenModeChange? = null
        while (true) {
            val line = readLine() ?: break
            parseModeChange(line)?.let { lastChange = it }
        }
        // Only the final transition describes the screen at startup. An unsupported
        // screen earlier in the log must not prevent resuming on a supported screen.
        lastChange?.let(onModeChange)
    }

    fun readNewLog(readLine: () -> String?, isActive: () -> Boolean) {
        if (dealing) return
        dealing = true
        try {
            while (isActive()) {
                val line = readLine() ?: break
                val change = parseModeChange(line)
                if (change != null) {
                    onModeChange(change)
                } else {
                    onOtherLine(line)
                }
            }
        } finally {
            // The outer listener catches IO/processing errors and polls again.
            // Leaving this set would silently discard every subsequent poll.
            dealing = false
        }
    }

    companion object {
        private val currentMode = Regex("""(?:^|\s)currMode=(\S+)""")
        private val nextMode = Regex("""(?:^|\s)nextMode=(\S+)""")
        private val previousMode = Regex("""(?:^|\s)prevMode=(\S+)""")

        internal fun parseModeChange(line: String): ScreenModeChange? {
            currentMode.find(line)?.let {
                return ScreenModeChange(it.groupValues[1], true, line)
            }
            nextMode.find(line)?.let {
                return ScreenModeChange(it.groupValues[1], false, line, previousMode.find(line)?.groupValues?.get(1))
            }
            return null
        }
    }
}

internal data class ScreenModeChange(
    val name: String,
    val current: Boolean,
    val line: String,
    val previous: String? = null,
)
