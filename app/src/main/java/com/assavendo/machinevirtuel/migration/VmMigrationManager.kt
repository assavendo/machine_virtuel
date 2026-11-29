package com.assavendo.machinevirtuel.migration

import android.content.Context
import com.assavendo.machinevirtuel.vm.*
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object VmMigrationManager {
    private const val PREFS_NAME = "phoenixvm_vms"
    private const val VMS_KEY = "vms"
    private const val SCHEMA_KEY = "schemaVersion"

    fun migrate(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getInt(SCHEMA_KEY, 1)
        require(version in 1..VmMigrationPolicy.CURRENT_SCHEMA) {
            "Version de schéma VM future ou inconnue : $version"
        }
        if (version == VmMigrationPolicy.CURRENT_SCHEMA) return version

        val source = prefs.getString(VMS_KEY, "[]") ?: "[]"
        val normalized = VmMigrationPolicy.normalize(source, version)
        val backup = backup(context)
        val committed = prefs.edit()
            .putString(VMS_KEY, normalized)
            .putInt(SCHEMA_KEY, VmMigrationPolicy.CURRENT_SCHEMA)
            .commit()
        if (!committed) {
            restore(context, backup)
            error("Impossible d'enregistrer la migration du schéma VM.")
        }
        return VmMigrationPolicy.CURRENT_SCHEMA
    }

    fun backup(context: Context): File {
        val source = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val output = File(
            context.filesDir,
            "backups/vm-config-backup-" + System.currentTimeMillis() + ".json",
        )
        val payload = JSONObject()
            .put("schema", source.getInt(SCHEMA_KEY, VmMigrationPolicy.CURRENT_SCHEMA))
            .put("vms", source.getString(VMS_KEY, "[]"))
            .toString(2)
        writeAtomically(output, payload)
        return output
    }

    fun restore(context: Context, backup: File) {
        require(backup.isFile && backup.canRead()) { "Sauvegarde de configuration introuvable." }
        val payload = JSONObject(backup.readText())
        val schema = payload.getInt("schema")
        require(schema in 1..VmMigrationPolicy.CURRENT_SCHEMA) { "Version de sauvegarde invalide." }
        val vms = payload.getString("vms")
        VmMigrationPolicy.normalize(vms, schema)
        val committed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(VMS_KEY, vms)
            .putInt(SCHEMA_KEY, schema)
            .commit()
        check(committed) { "Impossible de restaurer la configuration VM." }
    }

    private fun writeAtomically(output: File, content: String) {
        output.parentFile?.mkdirs()
        val temporary = File(output.parentFile, output.name + ".tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            check(temporary.renameTo(output) || runCatching {
                output.delete()
                temporary.renameTo(output)
            }.getOrDefault(false)) { "Impossible d'enregistrer la sauvegarde VM." }
        } finally {
            temporary.delete()
        }
    }
}
