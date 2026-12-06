package club.xiaojiawei.hsscript.listener.log

import club.xiaojiawei.hsscript.consts.GAME_MODE_LOG_NAME
import club.xiaojiawei.hsscript.core.Core
import club.xiaojiawei.hsscript.listener.WorkTimeListener
import club.xiaojiawei.hsscript.status.Mode
import club.xiaojiawei.hsscript.status.PauseStatus
import club.xiaojiawei.hsscript.utils.GameUtil
import club.xiaojiawei.hsscriptbase.config.log
import club.xiaojiawei.hsscriptbase.enums.ModeEnum
import club.xiaojiawei.hsscriptbase.util.isFalse
import java.time.Duration
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * 游戏界面监听器
 * @author 肖嘉威
 * @date 2023/7/5 14:55
 */
object ScreenLogListener :
    AbstractLogListener(GAME_MODE_LOG_NAME, 0, 50L, TimeUnit.MILLISECONDS) {

    private val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSSSSSS")

    private val handler = ScreenLogHandler(::applyModeChange, ::resolveOtherLog)

    fun resetDealing() {
        handler.resetDealing()
    }

    override fun dealOldLog() {
        logFile?.let { handler.readOldLog(it::readLine) }
    }

    override fun dealNewLog() {
        logFile?.let {
            handler.readNewLog(it::readLine) {
                !PauseStatus.isPause && WorkTimeListener.working
            }
        }
    }

    internal fun applyModeChange(change: ScreenModeChange) {
        val mode = ModeEnum.fromString(change.name)
        if (change.current) {
            runCatching {
                val logTime = LocalTime.parse(change.line.substring(2, 18), formatter)
                val nowTime = LocalTime.now()
                val logDiffTime = Duration.between(logTime, nowTime).toMillis()
                if (logDiffTime > 1500) {
                    log.warn { "${GAME_MODE_LOG_NAME}日志实际打印时间与输出时间相差过大，diff:${logDiffTime}，log:${change.line}，logTime:${logTime}，nowTime:${nowTime}" }
                }
            }.onFailure {
                log.warn { "日志打印时间解析出错" }
            }
            Mode.confirmMode(mode)
        } else {
            Mode.expectMode(mode, leavingJournal = change.previous.equals(ModeEnum.JOURNAL.name, ignoreCase = true))
        }
    }

    private fun resolveOtherLog(line: String) {
        if (line.contains("OnDestroy()")) {
            Thread.sleep(2000)
            GameUtil.isAliveOfGame().isFalse {
                log.info { "检测到游戏关闭，准备重启游戏" }
                Core.restart()
            }
        }
    }
}
