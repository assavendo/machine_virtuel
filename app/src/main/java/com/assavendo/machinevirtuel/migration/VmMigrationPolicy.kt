package com.assavendo.machinevirtuel.migration

import com.assavendo.machinevirtuel.vm.GpuBackend
import com.assavendo.machinevirtuel.vm.NetworkMode
import com.assavendo.machinevirtuel.vm.PerformancePreset
import com.assavendo.machinevirtuel.vm.PerformanceProfile
import com.assavendo.machinevirtuel.vm.VmMode
import org.json.JSONArray

/** Pure schema migration policy; persistence and rollback stay in VmMigrationManager. */
object VmMigrationPolicy {
    const val CURRENT_SCHEMA = 3

    fun normalize(source: String, sourceVersion: Int): String {
        require(sourceVersion in 1..CURRENT_SCHEMA) { "Unsupported VM schema version: $sourceVersion" }
        val array = JSONArray(source)
        if (sourceVersion == CURRENT_SCHEMA) return array.toString()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (!item.has("mode")) item.put("mode", VmMode.AUTO.name)
            if (!item.has("performancePreset")) item.put("performancePreset", PerformancePreset.BALANCED.name)
            if (!item.has("profile")) item.put("profile", PerformanceProfile.AUTO.name)
            if (!item.has("gpuBackend")) item.put("gpuBackend", GpuBackend.AUTO.name)
            if (!item.has("networkMode")) item.put("networkMode", NetworkMode.NAT.name)
        }
        return array.toString()
    }
}
