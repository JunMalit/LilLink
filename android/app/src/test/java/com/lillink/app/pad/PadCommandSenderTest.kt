package com.lillink.app.pad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PadCommandSenderTest {

    private class RecordingTransport : PadTransport {
        val sent = mutableListOf<String>()
        override fun sendMove(dx: Int, dy: Int): Boolean { sent += "move $dx,$dy"; return true }
        override fun sendClick(button: String): Boolean { sent += "click $button"; return true }
        override fun sendScroll(dx: Int, dy: Int): Boolean { sent += "scroll $dx,$dy"; return true }
        override fun sendButton(button: String, action: String): Boolean {
            sent += "button $button $action"
            return true
        }
    }

    private val transport = RecordingTransport()
    private var now = 1_000_000_000L
    private val sender = PadCommandSender(transport, clockNanos = { now })

    @Test
    fun movementIsSentAsWholePixelsWithTheRemainderCarried() {
        sender.move(1.5f, -0.5f)
        sender.pump(now)
        assertEquals(listOf("move 1,0"), transport.sent)
        sender.move(0.5f, -0.5f)
        sender.pump(now)
        assertEquals(listOf("move 1,0", "move 1,-1"), transport.sent)
    }

    @Test
    fun nothingIsSentWhenThereIsNothingToSend() {
        sender.pump(now)
        sender.flush(now)
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun pendingMovementIsSentBeforeAClick() {
        sender.move(5f, 0f)
        sender.click(PadButton.Left)
        assertEquals(listOf("move 5,0", "click left"), transport.sent)
    }

    @Test
    fun rightClickUsesTheRightButtonName() {
        sender.click(PadButton.Right)
        assertEquals(listOf("click right"), transport.sent)
    }

    @Test
    fun dragSendsDownMovesThenUpInOrder() {
        sender.buttonDown(PadButton.Left)
        sender.move(10f, 0f)
        sender.buttonUp(PadButton.Left)
        assertEquals(listOf("button left down", "move 10,0", "button left up"), transport.sent)
    }

    @Test
    fun pendingMovementIsSentBeforeTheButtonGoesDown() {
        sender.move(3f, 0f)
        sender.buttonDown(PadButton.Left)
        assertEquals(listOf("move 3,0", "button left down"), transport.sent)
    }

    @Test
    fun twoHoldersOfTheSameButtonSendOneDownAndOneUp() {
        sender.buttonDown(PadButton.Left)
        sender.buttonDown(PadButton.Left)
        sender.buttonUp(PadButton.Left)
        assertEquals(listOf("button left down"), transport.sent)
        sender.buttonUp(PadButton.Left)
        assertEquals(listOf("button left down", "button left up"), transport.sent)
    }

    @Test
    fun anUnmatchedUpIsIgnored() {
        sender.buttonUp(PadButton.Right)
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun aClickOnAHeldButtonIsIgnoredButTheOtherButtonStillClicks() {
        sender.buttonDown(PadButton.Left)
        sender.click(PadButton.Left)
        sender.click(PadButton.Right)
        assertEquals(listOf("button left down", "click right"), transport.sent)
    }

    @Test
    fun releaseAllReleasesEveryHeldButtonOnce() {
        sender.buttonDown(PadButton.Left)
        sender.buttonDown(PadButton.Left)
        sender.buttonDown(PadButton.Right)
        transport.sent.clear()
        sender.releaseAll()
        assertEquals(setOf("button left up", "button right up"), transport.sent.toSet())
        assertEquals(2, transport.sent.size)
        sender.releaseAll()
        assertEquals(2, transport.sent.size)
    }

    @Test
    fun closeReleasesHeldButtons() {
        sender.buttonDown(PadButton.Left)
        transport.sent.clear()
        sender.close()
        assertEquals(listOf("button left up"), transport.sent)
    }

    @Test
    fun scrollIsSentAsWholeUnitsAndRateLimited() {
        sender.scroll(0f, 40f)
        sender.pump(now)
        assertEquals(listOf("scroll 0,40"), transport.sent)

        sender.scroll(0f, 10f)
        sender.pump(now + 5_000_000L) // 5 ms later: too soon
        assertEquals(1, transport.sent.size)
        sender.pump(now + PadCommandSender.SCROLL_INTERVAL_NANOS)
        assertEquals(listOf("scroll 0,40", "scroll 0,10"), transport.sent)
    }

    @Test
    fun flushSendsScrollEvenInsideTheRateLimit() {
        sender.scroll(0f, 40f)
        sender.pump(now)
        sender.scroll(-7f, 0f)
        sender.flush(now + 1_000_000L)
        assertEquals(listOf("scroll 0,40", "scroll -7,0"), transport.sent)
    }

    @Test
    fun aNewGestureForgetsLeftoverFractions() {
        sender.move(0.75f, 0f)
        sender.gestureStarted()
        sender.gestureEnded()
        assertTrue(transport.sent.none { it.startsWith("move") })
        sender.close()
    }

    @Test
    fun theWorkerReportsEverySentMove() {
        val sentAt = mutableListOf<Long>()
        val s = PadCommandSender(transport, clockNanos = { now }, onMoveSent = { sentAt += it })
        s.move(2f, 0f)
        s.pump(now)
        assertEquals(listOf(now), sentAt)
    }
}
