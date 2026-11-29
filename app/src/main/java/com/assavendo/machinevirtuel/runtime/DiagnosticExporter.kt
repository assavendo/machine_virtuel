package com.assavendo.machinevirtuel.runtime

import android.content.Context
import com.assavendo.machinevirtuel.host.HostCapabilityScanner
import com.assavendo.machinevirtuel.security.SecurityGuards
import com.assavendo.machinevirtuel.vm.VmEventBus
import com.assavendo.machinevirtuel.vm.VmStore
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DiagnosticExporter {
    private const val MAX_LOG_FILES = 50
    private const val MAX_LOG_BYTES = 8L * 1024L * 1024L

    fun export(context: Context, output: File): File {
        output.parentFile?.mkdirs()
        val tmp = File(output.parentFile, output.name + ".tmp")
        ZipOutputStream(tmp.outputStream().buffered(128 * 1024)).use { zip ->
            putText(zip, "host/capabilities.txt", HostCapabilityScanner(context).scan().toString())
            putText(
                zip,
                "host/build.txt",
                "model=${android.os.Build.MODEL}\n" +
                    "manufacturer=${android.os.Build.MANUFACTURER}\n" +
                    "device=${android.os.Build.DEVICE}\n" +
                    "soc_manufacturer=${if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MANUFACTURER else "unknown"}\n" +
                    "soc_model=${if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else "unknown"}\n" +
                    "android=${android.os.Build.VERSION.SDK_INT}\n" +
                    "kernel=${System.getProperty("os.version").orEmpty()}\n",
            )
            putText(zip, "vms/list.txt", VmStore(context).list().joinToString("\n") { it.toString() })
            putText(
                zip,
                "events/recent.txt",
                VmEventBus.recent().joinToString("\n") {
                    VmLogPolicy.sanitize(
                        "${it.timestampMs} vm=${it.vmId} type=${it.type} message=${it.message}",
                    )
                },
            )
            RuntimeDiagnostics.run(context).forEach { d ->
                putText(zip, "runtime/${d.component.replace(' ', '_')}.txt", "ok=${d.ok}\ndetail=${d.detail}\n")
            }
            val logs = File(context.filesDir, "vms").canonicalFile
            var exportedLogBytes = 0L
            logs.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".log") }
                .take(MAX_LOG_FILES)
                .forEach { candidate ->
                    if (exportedLogBytes >= MAX_LOG_BYTES) return@forEach
                    val log = SecurityGuards.canonicalChild(logs, candidate)
                    val relative = logs.toPath().relativize(log.toPath()).toString()
                        .replace(File.separatorChar, '/')
                    val budget = minOf(MAX_LOG_BYTES - exportedLogBytes, log.length())
                    if (budget > 0) {
                        exportedLogBytes += putRedactedLogLimited(zip, "logs/$relative", log, budget)
                    }
                }
        }
        check(tmp.renameTo(output) || runCatching { output.delete(); tmp.renameTo(output) }.getOrDefault(false)) {
            "Impossible de finaliser le rapport diagnostic."
        }
        return output
    }

    private fun putText(zip: ZipOutputStream, path: String, text: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun putFile(zip: ZipOutputStream, path: String, file: File) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().buffered(128 * 1024).use { it.copyTo(zip, 128 * 1024) }
        zip.closeEntry()
    }

    private fun putFileLimited(zip: ZipOutputStream, path: String, file: File, maxBytes: Long) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            var remaining = maxBytes
            while (remaining > 0) {
                val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (count < 0) break
                zip.write(buffer, 0, count)
                remaining -= count
            }
        }
        zip.closeEntry()
    }

    private fun putRedactedLogLimited(zip: ZipOutputStream, path: String, file: File, maxBytes: Long): Long {
        zip.putNextEntry(ZipEntry(path))
        var written = 0L
        file.bufferedReader(Charsets.UTF_8, 128 * 1024).useLines { lines ->
            lines.forEach { line ->
                if (written >= maxBytes) return@forEach
                val encoded = (VmLogPolicy.sanitize(line) + "\n").toByteArray(Charsets.UTF_8)
                val count = minOf(encoded.size.toLong(), maxBytes - written).toInt()
                if (count > 0) {
                    zip.write(encoded, 0, count)
                    written += count
                }
            }
        }
        zip.closeEntry()
        return written
    }
}
