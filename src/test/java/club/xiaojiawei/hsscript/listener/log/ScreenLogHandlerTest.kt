package club.xiaojiawei.hsscript.listener.log

import club.xiaojiawei.hsscript.status.Mode
import club.xiaojiawei.hsscriptbase.enums.ModeEnum
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScreenLogHandlerTest {
    private fun reader(vararg lines: String): () -> String? {
        val iterator = lines.iterator()
        return { if (iterator.hasNext()) iterator.next() else null }
    }

    @Test
    fun testNextModeAtEndOfLineDoesNotRequireATrailingSpace() {
        val change = ScreenLogHandler.parseModeChange("D 12:00:00.0000000 nextMode=HUB")!!
        assertEquals("HUB", change.name)
        assertFalse(change.current)
    }

    @Test
    fun testCurrentModeIgnoresTrailingFieldsAndWhitespace() {
        val change = ScreenLogHandler.parseModeChange("currMode=HUB\t extra=value ")!!
        assertEquals("HUB", change.name)
        assertTrue(change.current)
    }

    @Test
    fun testCurrentModeKeepsPrecedenceWhenBothFieldsArePresent() {
        val change = ScreenLogHandler.parseModeChange("nextMode=HUB currMode=TOURNAMENT")!!
        assertEquals("TOURNAMENT", change.name)
        assertTrue(change.current)
    }

    @Test
    fun testUnrelatedAndEmptyFieldsAreIgnored() {
        for (line in listOf("", "prevMode=HUB", "notcurrMode=HUB", "currMode=", "nextMode= ")) {
            assertNull(ScreenLogHandler.parseModeChange(line), line)
        }
    }

    @Test
    fun testJournalOnlyBecomesCurrentAfterLoadAndWaitsForConfirmedReturn() {
        val handler = ScreenLogHandler(ScreenLogListener::applyModeChange)
        Mode.reset()
        try {
            handler.readNewLog(reader("D 11:21:51.2614410 LoadingScreen.OnSceneLoaded() - prevMode=LOGIN currMode=HUB")) { true }
            handler.readNewLog(reader("D 11:21:51.2769829 LoadingScreen.OnScenePreUnload() - prevMode=HUB nextMode=JOURNAL m_phase=INVALID")) { true }
            assertEquals(ModeEnum.HUB, Mode.currMode)
            assertTrue(Mode.transitionPending)

            handler.readNewLog(reader("D 11:21:51.8578232 LoadingScreen.OnSceneLoaded() - prevMode=HUB currMode=JOURNAL")) { true }
            assertEquals(ModeEnum.JOURNAL, Mode.currMode)
            assertFalse(Mode.transitionPending)

            handler.readNewLog(reader("D 11:22:01.9115677 LoadingScreen.OnScenePreUnload() - prevMode=JOURNAL nextMode=HUB m_phase=INVALID")) { true }
            assertEquals(ModeEnum.JOURNAL, Mode.currMode)
            assertTrue(Mode.transitionPending)

            handler.readNewLog(reader("D 11:22:03.5298216 LoadingScreen.OnSceneLoaded() - prevMode=JOURNAL currMode=HUB")) { true }
            assertEquals(ModeEnum.HUB, Mode.currMode)
            assertFalse(Mode.transitionPending)
        } finally {
            Mode.reset()
        }
    }

    @Test
    fun testHistoricalUnsupportedScreenDoesNotOverrideLatestSupportedScreen() {
        val changes = mutableListOf<ScreenModeChange>()
        ScreenLogHandler(changes::add).readOldLog(reader("currMode=journey", "currMode=HUB"))
        assertEquals(listOf("HUB"), changes.map { it.name })
    }

    @Test
    fun testLatestUnsupportedScreenIsNotReplacedWithAnOlderSupportedScreen() {
        val changes = mutableListOf<ScreenModeChange>()
        ScreenLogHandler(changes::add).readOldLog(reader("currMode=HUB", "currMode=journey"))
        assertEquals(listOf("journey"), changes.map { it.name })
    }

    @Test
    fun testStartupDuringJournalExitRestoresPendingTransition() {
        Mode.reset()
        try {
            ScreenLogHandler(ScreenLogListener::applyModeChange).readOldLog(reader(
                "D 11:21:51.8578232 LoadingScreen.OnSceneLoaded() - prevMode=HUB currMode=JOURNAL",
                "D 11:22:01.9115677 LoadingScreen.OnScenePreUnload() - prevMode=JOURNAL nextMode=HUB m_phase=INVALID",
            ))
            assertEquals(ModeEnum.JOURNAL, Mode.currMode)
            assertTrue(Mode.transitionPending)
        } finally {
            Mode.reset()
        }
    }

    @Test
    fun testBlankLinesDoNotHideLaterTransitions() {
        val changes = mutableListOf<ScreenModeChange>()
        ScreenLogHandler(changes::add).readNewLog(reader("", "currMode=HUB")) { true }
        assertEquals(listOf("HUB"), changes.map { it.name })
    }

    @Test
    fun testReadFailureDoesNotDisableFuturePolls() {
        val changes = mutableListOf<ScreenModeChange>()
        val handler = ScreenLogHandler(changes::add)
        assertFailsWith<IOException> {
            handler.readNewLog({ throw IOException("read failed") }) { true }
        }
        handler.readNewLog(reader("currMode=HUB")) { true }
        assertEquals(listOf("HUB"), changes.map { it.name })
    }

    @Test
    fun testProcessingFailureDoesNotDisableFuturePolls() {
        val changes = mutableListOf<ScreenModeChange>()
        val handler = ScreenLogHandler({
            if (it.name == "journey") throw IllegalStateException("handler failed")
            changes.add(it)
        })
        assertFailsWith<IllegalStateException> {
            handler.readNewLog(reader("currMode=journey")) { true }
        }
        handler.readNewLog(reader("currMode=HUB")) { true }
        assertEquals(listOf("HUB"), changes.map { it.name })
    }

    @Test
    fun testInterruptionDoesNotDisableFuturePolls() {
        val changes = mutableListOf<ScreenModeChange>()
        val handler = ScreenLogHandler(changes::add) { throw InterruptedException() }
        assertFailsWith<InterruptedException> {
            handler.readNewLog(reader("OnDestroy()")) { true }
        }
        handler.readNewLog(reader("currMode=HUB")) { true }
        assertEquals(listOf("HUB"), changes.map { it.name })
    }

    @Test
    fun testPausingDuringProcessingStopsReadingFurtherLines() {
        var active = true
        val changes = mutableListOf<ScreenModeChange>()
        val readLine = reader("currMode=journey", "currMode=HUB")
        val handler = ScreenLogHandler({
            changes.add(it)
            active = false
        })
        handler.readNewLog(readLine) { active }
        assertEquals(listOf("journey"), changes.map { it.name })
        assertEquals("currMode=HUB", readLine())
    }

    @Test
    fun testInactiveListenerDoesNotReadAnyLines() {
        ScreenLogHandler({ error("must not dispatch") }).readNewLog({ error("must not read") }) { false }
    }

    @Test
    fun testOtherEventsAreHandledLiveButNotReplayedAtStartup() {
        val otherLines = mutableListOf<String>()
        val handler = ScreenLogHandler({}, otherLines::add)
        handler.readOldLog(reader("OnDestroy()"))
        assertTrue(otherLines.isEmpty())
        handler.readNewLog(reader("OnDestroy()")) { true }
        assertEquals(listOf("OnDestroy()"), otherLines)
    }
}
