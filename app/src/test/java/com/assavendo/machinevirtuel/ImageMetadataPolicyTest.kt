package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.ImageMetadata
import com.assavendo.machinevirtuel.runtime.ImageMetadataPolicy
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ImageMetadataPolicyTest {
    private val hash = "a".repeat(64)

    @Test
    fun acceptsCompleteVerifiedMetadata() {
        ImageMetadataPolicy.validate(
            ImageMetadata(
                source = "https://example.invalid/images/linux.img",
                version = "2026.11",
                architecture = "arm64",
                sha256 = hash,
                sizeBytes = 1024,
                downloadedAt = 1_700_000_000_000,
                verified = true,
                license = "GPL-2.0-only",
            ),
        )
    }

    @Test
    fun rejectsUnknownLicenseAndUnverifiedImages() {
        val base = ImageMetadata(
            source = "https://example.invalid/images/linux.img",
            version = "2026.11",
            architecture = "arm64",
            sha256 = hash,
            sizeBytes = 1024,
            downloadedAt = 1_700_000_000_000,
            verified = true,
            license = "unknown",
        )
        assertFailsWith<IllegalArgumentException> { ImageMetadataPolicy.validate(base) }
        assertFailsWith<IllegalArgumentException> {
            ImageMetadataPolicy.validate(base.copy(license = "GPL-2.0-only", verified = false))
        }
    }

    @Test
    fun rejectsMissingSourceVersionHashAndDate() {
        val base = ImageMetadata(
            source = "local://import",
            version = "1",
            architecture = "arm64",
            sha256 = hash,
            sizeBytes = 1,
            downloadedAt = 1,
            verified = true,
            license = "Apache-2.0",
        )
        assertFailsWith<IllegalArgumentException> { ImageMetadataPolicy.validate(base.copy(source = "")) }
        assertFailsWith<IllegalArgumentException> { ImageMetadataPolicy.validate(base.copy(version = "")) }
        assertFailsWith<IllegalArgumentException> { ImageMetadataPolicy.validate(base.copy(sha256 = "bad")) }
        assertFailsWith<IllegalArgumentException> { ImageMetadataPolicy.validate(base.copy(downloadedAt = 0)) }
    }
}
