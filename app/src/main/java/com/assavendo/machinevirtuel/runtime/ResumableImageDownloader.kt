package com.assavendo.machinevirtuel.runtime

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

/** Download contract for OS images; callers must provide provenance and an expected digest. */
data class ImageDownloadSpec(
    val source: String,
    val version: String,
    val architecture: String,
    val expectedSha256: String,
    val expectedSizeBytes: Long,
    val license: String,
)

object ImageDownloadPolicy {
    private val sha256 = Regex("[A-Fa-f0-9]{64}")

    fun validate(spec: ImageDownloadSpec) {
        val uri = URI(spec.source.trim())
        require(uri.scheme.equals("https", ignoreCase = true)) { "Image downloads require HTTPS." }
        require(uri.host?.isNotBlank() == true) { "Image source host is missing." }
        require(spec.version.trim().length in 1..128) { "Image version is missing or too long." }
        require(spec.architecture.trim().matches(Regex("(?i)(arm64|aarch64|x86_64|amd64|x86|i386|i686)"))) {
            "Unsupported image architecture."
        }
        require(sha256.matches(spec.expectedSha256.trim())) { "Expected image SHA-256 is invalid." }
        require(spec.expectedSizeBytes > 0L) { "Expected image size must be positive." }
        require(spec.license.trim().isNotEmpty() && !spec.license.equals("unknown", ignoreCase = true)) {
            "Image license must be explicit."
        }
    }
}

class ResumableImageDownloader(private val context: Context) {
    fun download(spec: ImageDownloadSpec, destination: File): File {
        ImageDownloadPolicy.validate(spec)
        val parent = destination.absoluteFile.parentFile ?: error("Image destination has no parent.")
        check(parent.mkdirs() || parent.isDirectory) { "Image destination directory is unavailable." }
        val partial = File(destination.absolutePath + ".part")
        var offset = partial.takeIf { it.isFile }?.length() ?: 0L
        require(offset <= spec.expectedSizeBytes) { "Partial image is larger than the expected image." }
        var connection: HttpURLConnection? = null
        try {
            connection = (URI(spec.source).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
            }
            val status = connection.responseCode
            if (offset > 0L && status == HttpURLConnection.HTTP_OK) {
                partial.delete()
                offset = 0L
            } else {
                require(status == HttpURLConnection.HTTP_OK || status == HttpURLConnection.HTTP_PARTIAL) {
                    "Image download failed with HTTP $status."
                }
            }
            val append = offset > 0L && status == HttpURLConnection.HTTP_PARTIAL
            if (!append) offset = 0L
            connection.inputStream.use { input ->
                FileOutputStream(partial, append).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    var total = offset
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
                        require(total <= spec.expectedSizeBytes) { "Downloaded image exceeds the declared size." }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            require(partial.length() == spec.expectedSizeBytes) { "Downloaded image size differs from the declaration." }
            require(ImageVerifier.verify(partial, spec.expectedSha256)) { "Downloaded image SHA-256 mismatch." }
            check(partial.renameTo(destination) || runCatching {
                destination.delete()
                partial.renameTo(destination)
            }.getOrDefault(false)) { "Could not publish downloaded image." }
            ImageMetadataStore(context).register(
                destination,
                ImageMetadata(
                    source = spec.source,
                    version = spec.version,
                    architecture = spec.architecture,
                    sha256 = spec.expectedSha256,
                    sizeBytes = spec.expectedSizeBytes,
                    verified = true,
                    license = spec.license,
                ),
            )
            return destination
        } finally {
            connection?.disconnect()
        }
    }
}
