package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.api.API_VERSION
import com.assavendo.machinevirtuel.api.VmIpcRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class VmIpcProtocolTest {
    @Test
    fun requestRoundTripsWithStableEnvelope() {
        val original = VmIpcRequest("req-1", API_VERSION, "metrics", "vm-1")
        val decoded = VmIpcRequest.decode(original.encode())
        assertEquals(original.requestId, decoded.requestId)
        assertEquals(original.apiVersion, decoded.apiVersion)
        assertEquals(original.method, decoded.method)
        assertEquals(original.vmId, decoded.vmId)
    }

    @Test
    fun rejectsUnsupportedVersionAndUnsafeIdentifiers() {
        assertFailsWith<IllegalArgumentException> {
            VmIpcRequest.decode(VmIpcRequest("req", API_VERSION + 1, "metrics").encode())
        }
        assertFailsWith<IllegalArgumentException> {
            VmIpcRequest.decode(VmIpcRequest("../escape", API_VERSION, "metrics").encode())
        }
        assertFailsWith<IllegalArgumentException> {
            VmIpcRequest.decode(VmIpcRequest("req", API_VERSION, "../escape").encode())
        }
    }

    @Test
    fun rejectsOversizedFrames() {
        val oversized = "{" + "x".repeat(VmIpcRequest.MAX_FRAME_BYTES)
        assertFailsWith<IllegalArgumentException> { VmIpcRequest.decode(oversized) }
    }
}
