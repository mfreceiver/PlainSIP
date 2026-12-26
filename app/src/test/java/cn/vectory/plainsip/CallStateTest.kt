package cn.vectory.plainsip

import org.junit.Assert.*
import org.junit.Test
import org.linphone.core.Call
import org.linphone.core.Core
import org.linphone.core.Reason
import java.io.File

class CallStateTest {
    private val settings = Settings(host = "10.0.0.1", port = "5060", user = "1001", local = "", externalLine = "")
    private val caller = CallerIdentity(title = "Alice", number = "2001")

    private class FakePhone(
        private val onStatus: (String, Boolean) -> Unit,
        private val onFinished: (String, Boolean) -> Unit
    ) : CallHandle {
        override var isClosing = false
        override var isRecording = false
        override var streamsReady = false
        var accepted = false
        var acceptResult = true
        var declineResult = true
        var dialedNumber: String? = null
        var endedReason: String? = null
        private var pendingFinish: (() -> Unit)? = null

        override fun owns(candidate: Call) = false
        override fun attachIncoming(core: Core, incoming: Call) {}
        override fun dial(s: Settings, number: String) { dialedNumber = number }
        override fun accept(audioFile: File?): Boolean {
            if (isClosing || !acceptResult) return false
            accepted = true
            return true
        }
        override fun decline(reason: Reason): Boolean {
            if (isClosing || !declineResult) return false
            isClosing = true
            pendingFinish = { onFinished("declined", false) }
            return true
        }
        override fun mute(on: Boolean) = true
        override fun startRecording(): Boolean { isRecording = true; return true }
        override fun stopRecording() { isRecording = false }
        override fun end(reason: String?) {
            if (isClosing) return
            isClosing = true
            endedReason = reason
            pendingFinish = { onFinished(reason ?: "hung_up", reason == null) }
        }
        fun connect(streams: Boolean = true) {
            streamsReady = streams
            onStatus("in_call", true)
        }
        fun remoteEnd(reason: String = "ended") {
            isClosing = true
            onFinished(reason, false)
        }
        fun flushFinish() {
            val action = pendingFinish
            pendingFinish = null
            action?.invoke()
        }
    }

    private class FakeGateway : CallGateway {
        override var isTesting = false
        override var automaticRecording = false
        override var hasMicPermission = true
        var now = 1000L
        var nextId = 1
        var serviceReady: ((Boolean) -> Unit)? = null
        var serviceFinishedIds = mutableListOf<String>()
        var shownNotifications = mutableListOf<CallUi>()
        var cancelledNotifications = mutableListOf<String>()
        var savedHistory = mutableListOf<Entry>()
        var savedHistorySync = mutableListOf<Pair<String, Boolean>>()
        var endedEvents = mutableListOf<Triple<String, Boolean, Boolean>>()
        var lastPhone: FakePhone? = null

        override fun elapsedRealtime() = now
        override fun text(resId: Int) = "str:$resId"
        override fun beginHistory(title: String, number: String, direction: String, result: String): Entry {
            val entry = Entry(id = "call-${nextId++}", time = now, title = title, number = number,
                pickup = false, result = result, direction = direction)
            savedHistory += entry
            return entry
        }
        override fun saveHistory(entry: Entry, sync: Boolean) {
            savedHistory += entry
            savedHistorySync += entry.result to sync
        }
        override fun capture(entry: Entry): File? = null
        override fun finishCapture(file: File, done: (Boolean) -> Unit) = done(true)
        override fun aacFailed() {}
        override fun resolveIncoming(call: Call) = throw UnsupportedOperationException()
        override fun createPhone(
            file: File?,
            automatic: Boolean,
            routeChanged: () -> Unit,
            status: (String, Boolean) -> Unit,
            finished: (String, Boolean) -> Unit
        ): CallHandle = FakePhone(status, finished).also { lastPhone = it }
        override fun beginService(id: String, phone: CallHandle, ready: (Boolean) -> Unit) {
            serviceReady = ready
        }
        override fun updateService(id: String, message: String, connected: Boolean, recording: Boolean) {}
        override fun finishService(id: String) { serviceFinishedIds += id }
        override fun renderOverlay(call: CallUi?, uiVisible: Boolean) {}
        override fun hideOverlay() {}
        override fun publishCall(call: CallUi?) {}
        override fun setCallActive(active: Boolean) {}
        override fun publishCallEnded(reason: String, fromPad: Boolean, connected: Boolean) {
            endedEvents += Triple(reason, fromPad, connected)
        }
        override fun showIncoming(call: CallUi) { shownNotifications += call }
        override fun cancelIncoming(id: String) { cancelledNotifications += id }
    }

    @Test fun incomingSingleSlotAndTestingBusy() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        gateway.isTesting = true
        assertFalse(controller.startIncoming(caller, settings) {})
        assertNull(controller.currentCall())

        gateway.isTesting = false
        assertTrue(controller.startIncoming(caller, settings) {})
        assertEquals(CallPhase.RINGING, controller.currentCall()?.phase)
        assertFalse(controller.startIncoming(CallerIdentity("Bob", "2002"), settings) {})
        assertFalse(controller.dial(settings, "3003", "Carol", false))
        assertEquals("call-1", controller.currentCall()?.id)
    }

    @Test fun incomingHistoryStartsMissedAndPersistsConnectedImmediately() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.startIncoming(caller, settings) {})
        assertEquals(listOf("missed"), gateway.savedHistory.map { it.result })

        val id = controller.currentCall()!!.id
        assertTrue(controller.answer(id))
        gateway.serviceReady!!.invoke(true)
        assertTrue(gateway.lastPhone!!.accepted)

        gateway.now = 5000L
        gateway.lastPhone!!.connect(streams = true)
        assertEquals("connected", gateway.savedHistory.last().result)
        assertEquals("connected" to true, gateway.savedHistorySync.last())
        assertEquals(CallPhase.CONNECTED, controller.currentCall()?.phase)

        gateway.now = 12000L
        gateway.lastPhone!!.remoteEnd()
        assertNull(controller.currentCall())
        assertEquals("connected", gateway.savedHistory.last().result)
        assertEquals(7L, gateway.savedHistory.last().seconds)
    }

    @Test fun answerRaceWithRemoteCancelBeforeServiceReadyDoesNotAccept() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.startIncoming(caller, settings) {})
        val id = controller.currentCall()!!.id
        val phone = gateway.lastPhone!!

        assertTrue(controller.answer(id))
        val pendingReady = gateway.serviceReady!!
        phone.remoteEnd("cancelled_remotely")
        assertNull(controller.currentCall())
        assertEquals("missed", gateway.savedHistory.last().result)
        assertTrue(gateway.serviceFinishedIds.contains(id))

        pendingReady.invoke(true)
        assertFalse(phone.accepted)
        assertNull(controller.currentCall())
        assertEquals(1, gateway.shownNotifications.size)
    }

    @Test fun answerServiceFailureRevertsToRingingAndReshowsNotification() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.startIncoming(caller, settings) {})
        val id = controller.currentCall()!!.id

        assertTrue(controller.answer(id))
        assertEquals(1, gateway.cancelledNotifications.size)
        gateway.serviceReady!!.invoke(false)

        assertEquals(CallPhase.RINGING, controller.currentCall()?.phase)
        assertEquals(2, gateway.shownNotifications.size)
        assertTrue(gateway.serviceFinishedIds.contains(id))
    }

    @Test fun declineRaceDoesNotOverwriteRemoteCancel() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.startIncoming(caller, settings) {})
        val id = controller.currentCall()!!.id
        val phone = gateway.lastPhone!!
        phone.declineResult = false

        assertFalse(controller.decline(id))
        assertEquals(CallPhase.RINGING, controller.currentCall()?.phase)
        assertTrue(gateway.cancelledNotifications.isEmpty())

        phone.remoteEnd()
        assertNull(controller.currentCall())
        assertEquals("missed", gateway.savedHistory.last().result)
    }

    @Test fun declineSuccessRecordsDeclinedAndIsIdempotent() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.startIncoming(caller, settings) {})
        val id = controller.currentCall()!!.id
        val phone = gateway.lastPhone!!

        assertTrue(controller.decline(id))
        assertFalse(controller.decline(id))
        assertEquals(CallPhase.ENDING, controller.currentCall()?.phase)
        assertEquals(listOf(id), gateway.cancelledNotifications)

        phone.flushFinish()
        assertNull(controller.currentCall())
        assertEquals("declined", gateway.savedHistory.last().result)
        assertTrue(controller.dial(settings, "2002", "Bob", true))
    }

    @Test fun outgoingServiceFailureEndsCleanly() {
        val gateway = FakeGateway()
        val controller = CallController(gateway)
        assertTrue(controller.dial(settings, "2002", "Bob", true))
        val phone = gateway.lastPhone!!
        gateway.serviceReady!!.invoke(false)
        assertNull(phone.dialedNumber)
        assertNotNull(phone.endedReason)

        phone.flushFinish()
        assertNull(controller.currentCall())
        assertEquals("unanswered", gateway.savedHistory.last().result)
        assertEquals(1, gateway.endedEvents.size)
        assertTrue(gateway.endedEvents.first().second)
        assertFalse(gateway.endedEvents.first().third)
    }
}
