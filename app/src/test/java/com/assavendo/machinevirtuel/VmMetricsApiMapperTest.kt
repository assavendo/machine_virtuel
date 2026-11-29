package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.api.VmMetricsApiMapper
import com.assavendo.machinevirtuel.performance.VmMetricsSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VmMetricsApiMapperTest {
    @Test
    fun mapsTheRequestedVmSampleWithStableNames() {
        val sample = VmMetricsSample(
            timestampMs = 42L,
            cpuHostPercent = 12.5,
            ramHostMb = 256L,
            gpuPercent = null,
        )

        val metrics = VmMetricsApiMapper.toMap(sample)

        assertEquals(42L, metrics["vm_timestamp_ms"])
        assertEquals(12.5, metrics["vm_cpu_host_percent"])
        assertEquals(256L, metrics["vm_ram_host_mb"])
        assertNull(metrics["vm_gpu_percent"])
    }

    @Test
    fun missingVmSampleDoesNotBecomeAFalseZero() {
        val metrics = VmMetricsApiMapper.toMap(null)

        assertNull(metrics["vm_cpu_guest_percent"])
        assertNull(metrics["vm_ram_guest_mb"])
        assertNull(metrics["vm_gpu_percent"])
    }
}
