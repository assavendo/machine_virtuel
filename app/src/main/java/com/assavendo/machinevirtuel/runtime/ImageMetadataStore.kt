package com.assavendo.machinevirtuel.runtime

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class ImageMetadataStore(private val context: Context) {
    private val root: File
        get() = File(context.filesDir, "image-metadata")

    fun register(file: File, metadata: ImageMetadata): File {
        require(file.isFile && file.canRead()) { "Image file is missing or unreadable." }
        val actualHash = ImageVerifier.sha256(file)
        require(actualHash.equals(metadata.sha256.trim(), ignoreCase = true)) {
            "Image metadata SHA-256 does not match the file."
        }
        require(file.length() == metadata.sizeBytes) { "Image metadata size does not match the file." }
        ImageMetadataPolicy.validate(metadata)

        check(root.mkdirs() || root.isDirectory) { "Image metadata directory is unavailable." }
        val target = File(root, metadata.sha256.lowercase() + ".json")
        if (target.isFile) {
            require(read(metadata.sha256) == metadata) { "Conflicting metadata already exists for this image." }
            return target
        }
        val temporary = File(root, target.name + ".tmp")
        val json = JSONObject()
            .put("source", metadata.source.trim())
            .put("version", metadata.version.trim())
            .put("architecture", metadata.architecture.trim())
            .put("sha256", metadata.sha256.lowercase())
            .put("size_bytes", metadata.sizeBytes)
            .put("downloaded_at", metadata.downloadedAt)
            .put("verified", true)
            .put("license", metadata.license.trim())
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(json.toString(2).toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            check(temporary.renameTo(target) || runCatching {
                target.delete()
                temporary.renameTo(target)
            }.getOrDefault(false)) { "Could not publish image metadata." }
        } finally {
            temporary.delete()
        }
        return target
    }

    fun read(sha256: String): ImageMetadata {
        require(Regex("[A-Fa-f0-9]{64}").matches(sha256)) { "Invalid image SHA-256." }
        val json = JSONObject(File(root, sha256.lowercase() + ".json").readText())
        val metadata = ImageMetadata(
            source = json.getString("source"),
            version = json.getString("version"),
            architecture = json.getString("architecture"),
            sha256 = json.getString("sha256"),
            sizeBytes = json.getLong("size_bytes"),
            downloadedAt = json.getLong("downloaded_at"),
            verified = json.getBoolean("verified"),
            license = json.getString("license"),
        )
        require(metadata.sha256.equals(sha256, ignoreCase = true)) {
            "Image metadata filename does not match its SHA-256."
        }
        ImageMetadataPolicy.validate(metadata)
        return metadata
    }
}
