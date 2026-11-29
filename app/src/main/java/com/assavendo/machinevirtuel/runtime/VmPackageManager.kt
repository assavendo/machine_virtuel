package com.assavendo.machinevirtuel.runtime

import android.content.Context
import android.os.StatFs
import com.assavendo.machinevirtuel.security.PackageSignatureManager
import com.assavendo.machinevirtuel.security.PackageSignatureVerifier
import com.assavendo.machinevirtuel.host.HostCapabilityScanner
import com.assavendo.machinevirtuel.performance.ResourceAdmissionController
import com.assavendo.machinevirtuel.security.SecurityGuards
import com.assavendo.machinevirtuel.vm.*
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.json.JSONArray

object VmPackageManager {
    private const val FORMAT_VERSION = 2
    private const val MAX_ENTRIES = 50_000
    private const val MAX_MANIFEST_BYTES = 1_048_576L
    private const val MAX_SNAPSHOT_MANIFEST_BYTES = 1_048_576L
    private const val MAX_TOTAL_BYTES = 4_398_046_511_104L // 4 TiB; also bounded by available device storage.

    fun export(context: Context, vm: VmConfig, output: File, includeSnapshots: Boolean = false): File {
        require(vm.state == VmState.OFF) {
            "L'export sécurisé exige l'état OFF confirmé ; ERROR peut encore correspondre à un processus vivant."
        }
        val disk = File(vm.diskPath).canonicalFile
        require(disk.isFile && disk.canRead()) { "Disque VM introuvable ou illisible." }
        val firmware = File(vm.firmwarePath).takeIf { it.isFile && it.canRead() }
        val parent = output.absoluteFile.parentFile
            ?: error("Le dossier de destination du package est invalide.")
        check(parent.mkdirs() || parent.isDirectory) { "Impossible de créer le dossier d'export." }
        require(output.canonicalFile != disk) { "Le package de sortie ne peut pas remplacer le disque VM." }

        val portableConfig = vm.copy(
            id = "portable-template",
            diskPath = "",
            firmwarePath = "",
            isoPath = "",
            kernelPath = "",
            initrdPath = "",
            dtbPath = "",
            androidSystemPath = "",
            androidVendorPath = "",
            androidUserdataPath = "",
            tpmEnabled = false,
            tpmStatePath = "",
            sharedDirPath = "",
            sharedDirs = emptyList(),
            tapName = "",
            state = VmState.OFF,
            lastStartedAt = null,
        )
        val signingPublicKeyFingerprint = PackageSignatureManager.publicKeyFingerprint(context)
        PackageTrustStore.trust(context, signingPublicKeyFingerprint)
        val bootArtifacts = JSONArray()
        val artifactFields = listOf(
            "kernelPath" to vm.kernelPath,
            "initrdPath" to vm.initrdPath,
            "dtbPath" to vm.dtbPath,
            "androidSystemPath" to vm.androidSystemPath,
            "androidVendorPath" to vm.androidVendorPath,
            "androidUserdataPath" to vm.androidUserdataPath,
        )
        artifactFields.forEach { (field, path) ->
            if (path.isBlank()) return@forEach
            val file = File(path).canonicalFile
            require(file.isFile && file.canRead()) { "Boot artifact introuvable: " + field }
            bootArtifacts.put(JSONObject().put("field", field).put("package_path", "boot/" + field.removeSuffix("Path") + "-" + file.name).put("size_bytes", file.length()).put("sha256", ImageVerifier.sha256(file)))
        }

        val manifest = JSONObject()
            .put("format_version", FORMAT_VERSION)
            .put("vm_id", vm.id)
            .put("name", vm.name)
            .put("architecture", vm.arch.name)
            .put("disk_format", vm.diskFormat.name)
            .put("disk_size_gib", vm.diskSizeGiB)
            .put("disk_size_bytes", disk.length())
            .put("disk_file_name", "disk." + DiskManager.extension(vm.diskFormat))
            .put("sha256_disk", ImageVerifier.sha256(disk))
            .put("nvram_present", firmware != null)
            .put("nvram_size_bytes", firmware?.length() ?: 0L)
            .put("sha256_nvram", firmware?.let { ImageVerifier.sha256(it) } ?: JSONObject.NULL)
            .put("boot_artifacts", bootArtifacts)
            .put("signing_public_key_sha256", signingPublicKeyFingerprint)
            .put("vm_config", VmStore(context).encodeConfigForPackage(portableConfig))

        val temp = File(parent, output.name + ".pending-" + UUID.randomUUID())
        val pendingSignature = File(temp.absolutePath + ".sig")
        val pendingPublicKey = File(temp.absolutePath + ".pub")
        val backup = File(parent, output.name + ".backup-" + UUID.randomUUID())
        val backupSignature = File(backup.absolutePath + ".sig")
        val backupPublicKey = File(backup.absolutePath + ".pub")
        val outputSignature = File(output.absolutePath + ".sig")
        val outputPublicKey = File(output.absolutePath + ".pub")
        var oldPackageMoved = false
        var oldSignatureMoved = false
        var oldPublicKeyMoved = false
        var newPackagePublished = false
        var newSignaturePublished = false
        var newPublicKeyPublished = false

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(temp), 256 * 1024)).use { zip ->
                putJson(zip, "manifest.json", manifest)
                putFile(zip, "disk/" + manifest.getString("disk_file_name"), disk)
                if (firmware != null) putFile(zip, "firmware/nvram.fd", firmware)
                for (i in 0 until bootArtifacts.length()) {
                    val a = bootArtifacts.getJSONObject(i)
                    val source = artifactFields.first { it.first == a.getString("field") }.second
                    putFile(zip, a.getString("package_path"), File(source))
                }
                if (includeSnapshots) {
                    SnapshotManager.list(context.filesDir, vm.id).forEach { snapshot ->
                        require(snapshot.directory.name.matches(Regex("[A-Za-z0-9._-]{1,160}"))) {
                            "Nom de snapshot non sûr."
                        }
                        snapshot.directory.walkTopDown().filter { it.isFile }.forEach { file ->
                            val safe = SecurityGuards.canonicalChild(snapshot.directory, file)
                            val relative = snapshot.directory.toPath().relativize(safe.toPath()).toString()
                            putFile(zip, "snapshots/" + snapshot.directory.name + "/" + relative, safe)
                        }
                    }
                }
            }

            PackageSignatureManager.signFile(context, temp, pendingSignature, pendingPublicKey)

            if (output.exists()) {
                check(output.renameTo(backup)) { "Impossible de sauvegarder l'ancien package." }
                oldPackageMoved = true
                if (outputSignature.exists()) {
                    check(outputSignature.renameTo(backupSignature)) {
                        "Impossible de sauvegarder l'ancienne signature du package."
                    }
                    oldSignatureMoved = true
                }
                if (outputPublicKey.exists()) {
                    check(outputPublicKey.renameTo(backupPublicKey)) {
                        "Impossible de sauvegarder l'ancienne clé publique du package."
                    }
                    oldPublicKeyMoved = true
                }
            }

            check(temp.renameTo(output)) { "Impossible de publier le package VM." }
            newPackagePublished = true

            check(pendingSignature.renameTo(outputSignature)) {
                "Impossible de publier la signature du package VM."
            }
            newSignaturePublished = true

            check(pendingPublicKey.renameTo(outputPublicKey)) {
                "Impossible de publier la clé publique du package VM."
            }
            newPublicKeyPublished = true

            backup.delete()
            backupSignature.delete()
            backupPublicKey.delete()
            return output
        } catch (t: Throwable) {
            temp.delete()
            pendingSignature.delete()
            pendingPublicKey.delete()

            if (newPublicKeyPublished) outputPublicKey.delete()
            if (newSignaturePublished) outputSignature.delete()
            if (newPackagePublished) output.delete()

            if (oldPackageMoved && backup.exists()) {
                check(backup.renameTo(output)) {
                    "Export échoué et restauration du package précédent impossible."
                }
            }
            if (oldSignatureMoved && backupSignature.exists()) {
                check(backupSignature.renameTo(outputSignature)) {
                    "Export échoué et restauration de l'ancienne signature impossible."
                }
            }
            if (oldPublicKeyMoved && backupPublicKey.exists()) {
                check(backupPublicKey.renameTo(outputPublicKey)) {
                    "Export échoué et restauration de l'ancienne clé publique impossible."
                }
            }
            throw t
        } finally {
            temp.delete()
            pendingSignature.delete()
            pendingPublicKey.delete()
            if (backup.exists() && output.exists()) backup.delete()
            if (backupSignature.exists() && outputSignature.exists()) backupSignature.delete()
            if (backupPublicKey.exists() && outputPublicKey.exists()) backupPublicKey.delete()
        }
    }

    fun packageKeyFingerprint(packageFile: File): String {
        require(packageFile.isFile && packageFile.canRead()) { "Package VM introuvable ou illisible." }
        val publicKey = File(packageFile.absolutePath + ".pub")
        require(publicKey.isFile && publicKey.length() in 1..4096) {
            "Clé publique du package absente ou invalide."
        }
        return ImageVerifier.sha256(publicKey)
    }

    fun importPackage(context: Context, packageFile: File): VmConfig {
        require(packageFile.isFile && packageFile.canRead()) { "Package VM introuvable ou illisible." }
        val signature = File(packageFile.absolutePath + ".sig")
        val publicKey = File(packageFile.absolutePath + ".pub")
        require(signature.isFile == publicKey.isFile) { "La paire de signature du package est incomplète." }

        val id = UUID.randomUUID().toString()
        val staging = File(context.cacheDir, "vm-import-" + id).apply {
            check(mkdirs()) { "Impossible de créer le staging d'import." }
        }
        val vmRoot = File(context.filesDir, "vms")
        val tempVmDir = File(vmRoot, ".import-" + id)
        val finalVmDir = File(vmRoot, id)
        val snapshotsRoot = File(context.filesDir, "snapshots")
        val tempSnapshotsDir = File(snapshotsRoot, ".import-" + id)
        val finalSnapshotsDir = File(snapshotsRoot, id)
        var vmPublished = false
        var snapshotsPublished = false

        try {
            unzipSafe(packageFile, staging)
            val manifestFile = SecurityGuards.canonicalChild(staging, File(staging, "manifest.json"))
            require(manifestFile.isFile && manifestFile.length() in 1..MAX_MANIFEST_BYTES) {
                "Manifeste de package absent ou trop volumineux."
            }
            val manifest = JSONObject(manifestFile.readText())
            val version = manifest.optInt("format_version", -1)
            require(version in 1..FORMAT_VERSION) { "Version de package VM non supportée." }

            if (version >= 2) {
                require(signature.isFile && publicKey.isFile) {
                    "Un package VM v2 doit avoir sa signature et sa clé publique."
                }
                require(signature.length() in 1..4096 && publicKey.length() in 1..4096) {
                    "Fichiers de signature anormalement volumineux."
                }
                val fingerprint = manifest.optString("signing_public_key_sha256")
                require(fingerprint.matches(Regex("[A-Fa-f0-9]{64}"))) {
                    "Empreinte de clé de signature absente ou invalide."
                }
                val actualFingerprint = ImageVerifier.sha256(publicKey)
                require(fingerprint.equals(actualFingerprint, ignoreCase = true)) {
                    "La clé publique externe ne correspond pas à l'identité signée du manifeste."
                }
                require(PackageTrustStore.isTrusted(context, fingerprint)) {
                    "La clé de signature du package n'est pas approuvée sur cet appareil. " +
                        "Empreinte : " + fingerprint
                }
                require(PackageSignatureVerifier.verifyFile(packageFile, signature, publicKey)) {
                    "Signature Ed25519 du package invalide."
                }
            } else if (signature.isFile && publicKey.isFile) {
                require(PackageSignatureVerifier.verifyFile(packageFile, signature, publicKey)) {
                    "Signature Ed25519 du package invalide."
                }
            }

            val originalVmId = manifest.optString("vm_id")
            require(originalVmId.matches(Regex("[A-Za-z0-9-]{1,64}"))) {
                "Identifiant VM source invalide."
            }
            val diskDir = File(staging, "disk")
            val diskEntries = diskDir.listFiles()?.filter { it.isFile }.orEmpty()
            require(diskEntries.size == 1) { "Package VM: exactement un disque est attendu." }
            val importedDisk = diskEntries.single()
            val expectedDiskSize = manifest.getLong("disk_size_bytes")
            require(expectedDiskSize > 0 && importedDisk.length() == expectedDiskSize) {
                "Taille du disque importé incohérente avec le manifeste."
            }
            val expectedDiskHash = manifest.getString("sha256_disk")
            require(expectedDiskHash.matches(Regex("[A-Fa-f0-9]{64}"))) { "SHA-256 disque invalide dans le manifeste." }
            check(ImageVerifier.verify(importedDisk, expectedDiskHash)) {
                "SHA-256 du disque importé invalide."
            }

            val firmware = File(staging, "firmware/nvram.fd").takeIf { it.isFile }
            if (manifest.optBoolean("nvram_present", firmware != null)) {
                require(firmware != null) { "La NVRAM référencée par le manifeste est absente." }
                require(firmware.length() == manifest.optLong("nvram_size_bytes", firmware.length())) {
                    "Taille NVRAM incohérente."
                }
                val nvramHash = manifest.optString("sha256_nvram")
                if (nvramHash.isNotBlank() && nvramHash != "null") {
                    require(nvramHash.matches(Regex("[A-Fa-f0-9]{64}"))) { "SHA-256 NVRAM invalide." }
                    check(ImageVerifier.verify(firmware, nvramHash)) { "SHA-256 NVRAM invalide." }
                }
            }

            val store = VmStore(context)
            val configJson = manifest.optJSONObject("vm_config")
            val decodedVm = if (configJson != null) {
                store.decodeConfigFromPackage(configJson)
            } else {
                VmConfig(
                    name = manifest.optString("name", "Imported VM"),
                    guestOs = "Imported",
                    arch = GuestArch.valueOf(manifest.optString("architecture", GuestArch.ARM64.name)),
                    diskFormat = DiskFormat.valueOf(manifest.optString("disk_format", DiskFormat.RAW.name)),
                )
            }
            val vm = decodedVm.copy(id = id)
            vm.name = manifest.optString("name", vm.name).take(80).ifBlank { "Imported VM" }
            vm.state = VmState.OFF
            vm.lastStartedAt = null
            vm.diskFormat = DiskFormat.valueOf(manifest.optString("disk_format", vm.diskFormat.name))
            vm.arch = GuestArch.valueOf(manifest.optString("architecture", vm.arch.name))
            vm.diskSizeGiB = manifest.optLong("disk_size_gib", vm.diskSizeGiB).coerceIn(1L, 4096L)
            vm.backend = BackendKind.QEMU_TCG
            vm.isoPath = ""
            vm.sharedDirPath = ""
            vm.tapName = ""
            vm.tpmEnabled = false
            vm.tpmStatePath = ""
            if (vm.networkMode == NetworkMode.TAP) vm.networkMode = NetworkMode.NAT

            val validation = VmSpecValidator.validate(vm).filter { it.fatal }
            require(validation.isEmpty()) {
                validation.joinToString("; ") { it.field + ": " + it.message }
            }

            check(vmRoot.mkdirs() || vmRoot.isDirectory) { "Répertoire VM indisponible." }
            check(tempVmDir.mkdirs()) { "Impossible de créer le répertoire VM temporaire." }
            val diskTarget = File(tempVmDir, "disk." + DiskManager.extension(vm.diskFormat))
            importedDisk.copyTo(diskTarget, overwrite = false)
            val varsTarget = File(tempVmDir, "nvram.fd")
            if (firmware != null) firmware.copyTo(varsTarget, overwrite = false)
            vm.diskPath = File(finalVmDir, diskTarget.name).absolutePath
            vm.firmwarePath = File(finalVmDir, "nvram.fd").absolutePath
            vm.kernelPath = ""
            vm.initrdPath = ""
            vm.dtbPath = ""
            vm.androidSystemPath = ""
            vm.androidVendorPath = ""
            vm.androidUserdataPath = ""
            val artifactValue = manifest.opt("boot_artifacts")
            require(artifactValue == null || artifactValue is JSONArray) {
                "La liste boot_artifacts doit être un tableau JSON."
            }
            val artifactManifest = (artifactValue as? JSONArray) ?: JSONArray()
            for (i in 0 until artifactManifest.length()) {
                val a = artifactManifest.getJSONObject(i)
                val field = a.getString("field")
                require(field in setOf("kernelPath", "initrdPath", "dtbPath", "androidSystemPath", "androidVendorPath", "androidUserdataPath"))
                val staged = SecurityGuards.canonicalChild(staging, File(staging, a.getString("package_path")))
                require(staged.isFile && staged.length() == a.getLong("size_bytes")) { "Boot artifact invalide: " + field }
                require(ImageVerifier.verify(staged, a.getString("sha256"))) { "SHA-256 boot artifact invalide: " + field }
                val target = File(tempVmDir, "boot/" + field.removeSuffix("Path") + "-" + staged.name)
                target.parentFile?.mkdirs()
                staged.copyTo(target, overwrite = false)
                when (field) {
                    "kernelPath" -> vm.kernelPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                    "initrdPath" -> vm.initrdPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                    "dtbPath" -> vm.dtbPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                    "androidSystemPath" -> vm.androidSystemPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                    "androidVendorPath" -> vm.androidVendorPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                    "androidUserdataPath" -> vm.androidUserdataPath = File(finalVmDir, target.relativeTo(tempVmDir).path).absolutePath
                }
            }

            val stagedSnapshots = File(staging, "snapshots")
            if (stagedSnapshots.isDirectory) {
                check(snapshotsRoot.mkdirs() || snapshotsRoot.isDirectory) {
                    "Répertoire des snapshots indisponible."
                }
                check(tempSnapshotsDir.mkdirs()) { "Impossible de créer le staging des snapshots." }
                stagedSnapshots.listFiles()?.filter { it.isDirectory }?.forEach { sourceDir ->
                    require(sourceDir.name.matches(Regex("[A-Za-z0-9._-]{1,160}"))) {
                        "Nom de snapshot importé non sûr."
                    }
                    val sourceManifest = File(sourceDir, "manifest.json")
                    require(sourceManifest.isFile) { "Manifeste snapshot manquant." }
                    require(sourceManifest.length() in 1..MAX_SNAPSHOT_MANIFEST_BYTES) {
                        "Manifeste snapshot absent ou trop volumineux."
                    }
                    val metadata = JSONObject(sourceManifest.readText())
                    require(metadata.length() > 0) { "Manifeste snapshot vide." }
                    require(metadata.optString("vmId") == originalVmId) {
                        "Un snapshot du package appartient à une autre VM."
                    }
                    val snapshotDiskName = metadata.optString("diskFileName").takeIf { it.isNotBlank() }
                        ?: sourceDir.listFiles()?.firstOrNull { it.name.endsWith(".snapshot") }?.name
                        ?: error("Disque snapshot absent du package.")
                    require(File(snapshotDiskName).name == snapshotDiskName) { "Nom de disque snapshot invalide." }
                    val snapshotDisk = File(sourceDir, snapshotDiskName)
                    require(snapshotDisk.isFile) { "Disque snapshot manquant." }
                    val snapshotHash = metadata.getString("diskSha256")
                    require(snapshotHash.matches(Regex("[A-Fa-f0-9]{64}")) &&
                        ImageVerifier.verify(snapshotDisk, snapshotHash)
                    ) { "Empreinte d'un snapshot importé invalide." }

                    val destination = File(tempSnapshotsDir, sourceDir.name)
                    check(sourceDir.copyRecursively(destination, overwrite = false)) {
                        "Impossible de copier un snapshot importé."
                    }
                    metadata.put("vmId", id)
                    File(destination, "manifest.json").writeText(metadata.toString(2))
                }
            }

            check(tempVmDir.renameTo(finalVmDir)) { "Impossible de publier les fichiers de VM importés." }
            vmPublished = true
            if (tempSnapshotsDir.exists()) {
                check(tempSnapshotsDir.renameTo(finalSnapshotsDir)) {
                    "Impossible de publier les snapshots importés."
                }
                snapshotsPublished = true
            }
            val host = HostCapabilityScanner(context).scan()
            store.insertUnique(vm) { latest ->
                val admission = ResourceAdmissionController.check(vm, latest, host)
                require(admission.allowed) {
                    "Import refusé par le contrôle de ressources : " + admission.reason
                }
            }
            return vm
        } catch (t: Throwable) {
            if (snapshotsPublished) finalSnapshotsDir.deleteRecursively()
            if (vmPublished) finalVmDir.deleteRecursively()
            throw t
        } finally {
            staging.deleteRecursively()
            tempVmDir.deleteRecursively()
            tempSnapshotsDir.deleteRecursively()
        }
    }

    private fun unzipSafe(zipFile: File, target: File) {
        val available = StatFs(target.absolutePath).availableBytes
        val totalLimit = minOf(MAX_TOTAL_BYTES, (available * 4L) / 10L)
        require(totalLimit > 0L) { "Espace de stockage insuffisant pour importer ce package." }
        val seen = mutableSetOf<String>()
        var entries = 0
        var totalWritten = 0L
        ZipInputStream(zipFile.inputStream().buffered(128 * 1024)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                check(entries <= MAX_ENTRIES) { "Le package contient trop d'entrées." }
                require(!entry.name.startsWith("/") && !entry.name.contains('\\') &&
                    !entry.name.contains('\u0000') && !entry.name.matches(Regex("^[A-Za-z]:.*"))
                ) { "Chemin ZIP absolu ou invalide." }
                val normalized = entry.name.trimEnd('/')
                require(normalized.isNotBlank() && normalized.split('/').none { it.isBlank() || it == ".." || it == "." }) {
                    "Chemin ZIP avec traversée de répertoires."
                }
                require(seen.add(normalized)) { "Entrée ZIP dupliquée: " + normalized }
                val output = SecurityGuards.canonicalChild(target, File(target, normalized))
                if (entry.isDirectory) {
                    check(output.mkdirs() || output.isDirectory) { "Impossible de créer un dossier importé." }
                } else {
                    check(!output.exists()) { "Fichier importé déjà présent: " + normalized }
                    output.parentFile?.mkdirs()
                    var entryBytes = 0L
                    FileOutputStream(output).buffered(128 * 1024).use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            entryBytes += count
                            totalWritten += count
                            check(totalWritten <= totalLimit) {
                                "Le package décompressé dépasse l'espace de sécurité disponible."
                            }
                            if (normalized == "manifest.json") {
                                check(entryBytes <= MAX_MANIFEST_BYTES) { "Manifeste ZIP trop volumineux." }
                            }
                            out.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun putJson(zip: ZipOutputStream, path: String, json: JSONObject) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(json.toString(2).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun putFile(zip: ZipOutputStream, path: String, file: File) {
        zip.putNextEntry(ZipEntry(path))
        file.inputStream().buffered(256 * 1024).use { it.copyTo(zip, 256 * 1024) }
        zip.closeEntry()
    }
}
