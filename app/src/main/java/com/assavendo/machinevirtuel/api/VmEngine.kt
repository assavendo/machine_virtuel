package com.assavendo.machinevirtuel.api

import android.content.Context
import com.assavendo.machinevirtuel.performance.HostMetricsCollector
import com.assavendo.machinevirtuel.performance.VmMetricsRegistry
import com.assavendo.machinevirtuel.vm.VmManager
import com.assavendo.machinevirtuel.runtime.VmRuntimeService
import com.assavendo.machinevirtuel.vm.VmEventBus
import com.assavendo.machinevirtuel.vm.VmEventListener
import java.io.File

class VmEngine(private val context: Context) : VmEngineApi {
    private val manager = VmManager(context)
    private val metricsCollector = HostMetricsCollector(context)

    override fun create(config: com.assavendo.machinevirtuel.vm.VmConfig) = manager.create(config)
    override fun start(id: String) {
        // VmRuntimeService owns the complete, atomic OFF -> STARTING admission.
        // The API must not publish a transient state before runtime validation.
        VmRuntimeService.start(context, id)
    }
    override fun stop(id: String) = VmRuntimeService.stop(context, id)
    override fun pause(id: String) = VmRuntimeService.pause(context, id)
    override fun resume(id: String) = VmRuntimeService.resume(context, id)
    override fun snapshot(id: String, label: String) = manager.snapshot(id, label).absolutePath
    override fun restore(id: String, snapshot: String) = manager.restoreSnapshot(id, File(snapshot))
    override fun delete(id: String) = manager.delete(id)
    override fun clone(id: String, newName: String) = manager.clone(id, newName)
    override fun export(id: String, output: File) = manager.exportVm(id, output)
    override fun importPackage(packageFile: File) = manager.importVm(packageFile)
    override fun metrics(id: String): Map<String, Number?> {
        require(manager.list().any { it.id == id }) { "VM introuvable." }
        val vmSample = VmMetricsRegistry.last(id).lastOrNull()
        val sample = metricsCollector.sample()
        return VmMetricsApiMapper.toMap(vmSample) + mapOf(
            "host_cpu_percent" to sample.processCpuPercent,
            "available_memory_mb" to sample.availableMemoryMb,
            "thermal_status" to sample.thermalStatus,
            "temperature_c" to sample.skinTemperatureC,
        )
    }
    override fun capabilities() = manager.capabilities()
    override fun selectBackend(id: String) = manager.selectBackend(id)
    override fun optimize(id: String) = manager.optimize(id)
    override fun registerEventListener(listener: VmEventListener) = VmEventBus.register(listener)
    override fun unregisterEventListener(listener: VmEventListener) = VmEventBus.unregister(listener)
}
