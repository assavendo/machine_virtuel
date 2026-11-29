package com.assavendo.machinevirtuel.runtime

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

data class ImageCatalogEntry(
    val id: String,
    val name: String,
    val metadata: ImageMetadata,
    val downloadUrl: String,
)

data class SignedImageCatalog(
    val catalogId: String,
    val catalogVersion: String,
    val entries: List<ImageCatalogEntry>,
    val signingKeyFingerprint: String,
    val signatureBase64: String,
) {
    fun payload(): JSONObject {
        val entriesJson = JSONArray()
        entries.sortedBy { it.id }.forEach { entry ->
            entriesJson.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("name", entry.name)
                    .put("download_url", entry.downloadUrl)
                    .put("source", entry.metadata.source)
                    .put("version", entry.metadata.version)
                    .put("architecture", entry.metadata.architecture)
                    .put("sha256", entry.metadata.sha256)
                    .put("size_bytes", entry.metadata.sizeBytes)
                    .put("license", entry.metadata.license),
            )
        }
        return JSONObject()
            .put("catalog_id", catalogId)
            .put("catalog_version", catalogVersion)
            .put("entries", entriesJson)
    }

    fun encode(): String = JSONObject()
        .put("payload", payload())
        .put("signing_key_fingerprint", signingKeyFingerprint)
        .put("signature", signatureBase64)
        .toString()

    companion object {
        fun decode(encoded: String): SignedImageCatalog {
            val root = JSONObject(encoded)
            val payload = root.getJSONObject("payload")
            val array = payload.getJSONArray("entries")
            val entries = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                ImageCatalogEntry(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    downloadUrl = item.getString("download_url"),
                    metadata = ImageMetadata(
                        source = item.getString("source"),
                        version = item.getString("version"),
                        architecture = item.getString("architecture"),
                        sha256 = item.getString("sha256"),
                        sizeBytes = item.getLong("size_bytes"),
                        // The catalog signature verifies the declared digest and provenance
                        // record; the downloaded file still requires ImageVerifier.verify.
                        verified = true,
                        license = item.getString("license"),
                    ),
                )
            }
            return SignedImageCatalog(
                catalogId = payload.getString("catalog_id"),
                catalogVersion = payload.getString("catalog_version"),
                entries = entries,
                signingKeyFingerprint = root.getString("signing_key_fingerprint"),
                signatureBase64 = root.getString("signature"),
            )
        }
    }
}

object ImageCatalogPolicy {
    fun verify(catalog: SignedImageCatalog, key: PublicKey, trustedFingerprint: String): List<ImageCatalogEntry> {
        require(catalog.signingKeyFingerprint.equals(trustedFingerprint, ignoreCase = true)) {
            "Image catalog signing key is not trusted."
        }
        val actualFingerprint = MessageDigest.getInstance("SHA-256")
            .digest(key.encoded).joinToString("") { "%02x".format(it.toInt() and 255) }
        require(actualFingerprint.equals(catalog.signingKeyFingerprint, ignoreCase = true)) {
            "Image catalog signing key fingerprint mismatch."
        }
        val verifier = Signature.getInstance("Ed25519")
        verifier.initVerify(key)
        verifier.update(catalog.payload().toString().toByteArray(StandardCharsets.UTF_8))
        require(verifier.verify(Base64.getDecoder().decode(catalog.signatureBase64))) {
            "Image catalog signature is invalid."
        }
        catalog.entries.forEach { entry ->
            require(entry.id.matches(Regex("[A-Za-z0-9._-]{1,64}"))) { "Invalid image catalog id." }
            require(entry.downloadUrl.startsWith("https://")) { "Image catalog URL must use HTTPS." }
            ImageMetadataPolicy.validate(entry.metadata)
        }
        return catalog.entries
    }
}
