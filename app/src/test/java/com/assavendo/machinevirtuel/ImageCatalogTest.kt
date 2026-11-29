package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.ImageCatalogEntry
import com.assavendo.machinevirtuel.runtime.ImageCatalogPolicy
import com.assavendo.machinevirtuel.runtime.ImageMetadata
import com.assavendo.machinevirtuel.runtime.SignedImageCatalog
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ImageCatalogTest {
    @Test
    fun signedCatalogRoundTripsAndValidates() {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(pair.public.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val unsigned = SignedImageCatalog(
            catalogId = "official-test",
            catalogVersion = "1",
            entries = listOf(
                ImageCatalogEntry(
                    id = "linux-arm64",
                    name = "Linux ARM64",
                    downloadUrl = "https://example.invalid/linux.img",
                    metadata = ImageMetadata(
                        source = "https://example.invalid/linux.img",
                        version = "1",
                        architecture = "arm64",
                        sha256 = "a".repeat(64),
                        sizeBytes = 10,
                        verified = true,
                        license = "GPL-2.0-only",
                    ),
                ),
            ),
            signingKeyFingerprint = fingerprint,
            signatureBase64 = "",
        )
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(pair.private)
        signer.update(unsigned.payload().toString().toByteArray(Charsets.UTF_8))
        val signed = unsigned.copy(signatureBase64 = Base64.getEncoder().withoutPadding().encodeToString(signer.sign()))
        val decoded = SignedImageCatalog.decode(signed.encode())
        assertEquals(1, ImageCatalogPolicy.verify(decoded, pair.public, fingerprint).size)
    }

    @Test
    fun rejectsUntrustedSigningKey() {
        val pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val catalog = SignedImageCatalog("id", "1", emptyList(), "0".repeat(64), "bad")
        assertFailsWith<IllegalArgumentException> {
            ImageCatalogPolicy.verify(catalog, pair.public, "0".repeat(64))
        }
    }
}
