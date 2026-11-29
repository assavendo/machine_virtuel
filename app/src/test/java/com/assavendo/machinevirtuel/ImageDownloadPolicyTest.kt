package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.ImageDownloadPolicy
import com.assavendo.machinevirtuel.runtime.ImageDownloadSpec
import kotlin.test.Test
import kotlin.test.assertFailsWith

class ImageDownloadPolicyTest {
    private val valid = ImageDownloadSpec(
        source = "https://images.example.invalid/linux.img",
        version = "2026.11",
        architecture = "arm64",
        expectedSha256 = "a".repeat(64),
        expectedSizeBytes = 1024,
        license = "GPL-2.0-only",
    )

    @Test
    fun acceptsCompleteHttpsContract() {
        ImageDownloadPolicy.validate(valid)
    }

    @Test
    fun rejectsHttpAndMissingIntegrity() {
        assertFailsWith<IllegalArgumentException> {
            ImageDownloadPolicy.validate(valid.copy(source = "http://images.example.invalid/linux.img"))
        }
        assertFailsWith<IllegalArgumentException> {
            ImageDownloadPolicy.validate(valid.copy(expectedSha256 = "bad"))
        }
        assertFailsWith<IllegalArgumentException> {
            ImageDownloadPolicy.validate(valid.copy(expectedSizeBytes = 0))
        }
    }

    @Test
    fun rejectsUnknownLicenseAndUnsupportedArchitecture() {
        assertFailsWith<IllegalArgumentException> {
            ImageDownloadPolicy.validate(valid.copy(license = "unknown"))
        }
        assertFailsWith<IllegalArgumentException> {
            ImageDownloadPolicy.validate(valid.copy(architecture = "mips"))
        }
    }
}
