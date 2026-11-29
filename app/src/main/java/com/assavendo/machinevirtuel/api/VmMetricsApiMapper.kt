package com.assavendo.machinevirtuel.api

import com.assavendo.machinevirtuel.performance.VmMetricsSample

object VmMetricsApiMapper {
    fun toMap(sample: VmMetricsSample?): Map<String, Number?> = mapOf(
        "vm_timestamp_ms" to sample?.timestampMs,
        "vm_fps" to sample?.fps,
        "vm_cpu_guest_percent" to sample?.cpuGuestPercent,
        "vm_guest_cpu_iowait_percent" to sample?.guestCpuIoWaitPercent,
        "vm_guest_cpu_interrupt_percent" to sample?.guestCpuInterruptPercent,
        "vm_guest_cpu_time_delta_ms" to sample?.guestCpuTimeDeltaMs,
        "vm_guest_cpu_interval_ms" to sample?.guestCpuIntervalMs,
        "vm_guest_cpu_core_count" to sample?.guestCpuCoreCount,
        "vm_cpu_host_percent" to sample?.cpuHostPercent,
        "vm_vcpu_utilization" to sample?.vCpuUtilization,
        "vm_vcpu_count_runtime" to sample?.vCpuCountRuntime,
        "vm_ram_guest_mb" to sample?.ramGuestMb,
        "vm_ram_host_mb" to sample?.ramHostMb,
        "vm_gpu_percent" to sample?.gpuPercent,
        "vm_gpu_memory_mb" to sample?.gpuMemoryMb,
        "vm_temperature_c" to sample?.temperatureC,
        "vm_cpu_frequency_khz" to sample?.cpuFrequencyKHz,
        "vm_io_read_bytes_per_sec" to sample?.ioReadBytesPerSec,
        "vm_io_write_bytes_per_sec" to sample?.ioWriteBytesPerSec,
        "vm_process_io_read_bytes_per_sec" to sample?.processIoReadBytesPerSec,
        "vm_process_io_write_bytes_per_sec" to sample?.processIoWriteBytesPerSec,
        "vm_system_cpu_iowait_percent" to sample?.systemCpuIoWaitPercent,
        "vm_sample_interval_ms" to sample?.sampleIntervalMs,
        "vm_network_rx_bytes_per_sec" to sample?.networkRxBytesPerSec,
        "vm_network_tx_bytes_per_sec" to sample?.networkTxBytesPerSec,
        "vm_audio_underruns" to sample?.audioUnderruns,
        "vm_audio_latency_configured_ms" to sample?.audioLatencyConfiguredMs,
        "vm_translation_cache_hit_rate" to sample?.cacheHitRate,
        "vm_translation_ms" to sample?.translationMs,
    )
}
