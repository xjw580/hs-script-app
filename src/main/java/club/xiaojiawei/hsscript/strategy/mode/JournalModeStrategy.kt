package club.xiaojiawei.hsscript.strategy.mode

import club.xiaojiawei.hsscript.bean.GameRect
import club.xiaojiawei.hsscript.listener.WorkTimeListener
import club.xiaojiawei.hsscript.status.Mode
import club.xiaojiawei.hsscript.status.PauseStatus
import club.xiaojiawei.hsscript.strategy.AbstractModeStrategy
import club.xiaojiawei.hsscriptbase.bean.LRunnable
import club.xiaojiawei.hsscriptbase.config.EXTRA_THREAD_POOL
import club.xiaojiawei.hsscriptbase.config.log
import club.xiaojiawei.hsscriptbase.enums.ModeEnum
import java.util.concurrent.TimeUnit

object JournalModeStrategy : AbstractModeStrategy<Any?>() {
    // Interior of the lower-left Back button, measured in the client area.
    private val BACK_RECT = GameRect(-0.446, -0.399, 0.348, 0.377)
    private const val MAX_CLICKS = 3
    private const val RETRY_INTERVAL_MS = 3000L
    private const val EXIT_TIMEOUT_MS = 13000L

    override fun wantEnter() {}

    override fun afterEnter(t: Any?) {
        val startedAt = System.nanoTime()
        var clicks = 0
        addEnteredTask(EXTRA_THREAD_POOL.scheduleWithFixedDelay(LRunnable {
            if (PauseStatus.isPause || !WorkTimeListener.working || Mode.currMode != ModeEnum.JOURNAL) {
                return@LRunnable
            }
            if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt) >= EXIT_TIMEOUT_MS) {
                log.warn { "未能确认已退出旅途，脚本暂停。请点击旅途左下角的返回按钮后继续。" }
                PauseStatus.isPause = true
            } else if (!Mode.transitionPending && clicks < MAX_CLICKS) {
                clicks++
                log.info { "点击旅途返回按钮（${clicks}/${MAX_CLICKS}）" }
                BACK_RECT.lClick(false)
            }
        }, DELAY_TIME, RETRY_INTERVAL_MS, TimeUnit.MILLISECONDS))
    }
}
