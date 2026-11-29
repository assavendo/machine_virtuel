package com.assavendo.machinevirtuel.vm

import java.util.ArrayDeque
import java.util.concurrent.CopyOnWriteArrayList

object VmEventBus {
    private const val MAX_HISTORY = 256
    private val listeners = CopyOnWriteArrayList<VmEventListener>()
    private val history = ArrayDeque<VmEvent>()

    fun register(listener: VmEventListener) {
        listeners += listener
    }

    fun unregister(listener: VmEventListener) {
        listeners -= listener
    }

    fun emit(event: VmEvent) {
        synchronized(history) {
            history.addLast(event)
            while (history.size > MAX_HISTORY) history.removeFirst()
        }
        listeners.forEach { listener -> runCatching { listener.onEvent(event) } }
    }

    fun recent(limit: Int = MAX_HISTORY): List<VmEvent> {
        require(limit > 0) { "Event history limit must be positive." }
        return synchronized(history) { history.toList().takeLast(limit.coerceAtMost(MAX_HISTORY)) }
    }

    fun clearHistory() {
        synchronized(history) { history.clear() }
    }
}
