package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.api.API_VERSION
import com.assavendo.machinevirtuel.api.MIN_SUPPORTED_API_VERSION
import com.assavendo.machinevirtuel.vm.VmEvent
import com.assavendo.machinevirtuel.vm.VmEventBus
import com.assavendo.machinevirtuel.vm.VmEventListener
import com.assavendo.machinevirtuel.vm.VmEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VmEngineApiContractTest {
    @Test
    fun apiVersionRangeIsExplicit() {
        assertEquals(1, MIN_SUPPORTED_API_VERSION)
        assertTrue(API_VERSION >= MIN_SUPPORTED_API_VERSION)
    }

    @Test
    fun eventBusDeliversAndStopsDeliveringAfterUnregister() {
        val received = mutableListOf<VmEvent>()
        val listener = VmEventListener { received += it }
        val event = VmEvent("vm-1", VmEventType.VM_STARTED, timestampMs = 10L)

        VmEventBus.register(listener)
        try {
            VmEventBus.emit(event)
            assertEquals(listOf(event), received)
        } finally {
            VmEventBus.unregister(listener)
        }
        VmEventBus.emit(event)

        assertEquals(1, received.size)
    }

    @Test
    fun eventHistoryKeepsRecentEventsForDiagnostics() {
        VmEventBus.clearHistory()
        try {
            val first = VmEvent("vm-1", VmEventType.VM_STARTED, timestampMs = 10L)
            val second = VmEvent("vm-1", VmEventType.VM_STOPPED, timestampMs = 20L)
            VmEventBus.emit(first)
            VmEventBus.emit(second)

            assertEquals(listOf(first, second), VmEventBus.recent(2))
        } finally {
            VmEventBus.clearHistory()
        }
    }
}
