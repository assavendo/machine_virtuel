package com.assavendo.machinevirtuel.runtime

object ImageMetadataPolicy {
    private val sha256Pattern = Regex("[A-Fa-f0-9]{64}")
    private val sourcePattern = Regex("(?i)(https?|content|file|local)://.+")
    private val architecturePattern = Regex("(?i)(arm64|aarch64|x86_64|amd64|x86|i386|i686)")

    fun validate(metadata: ImageMetadata) {
        require(sourcePattern.matches(metadata.source.trim())) { "Image source must be an explicit URL or URI." }
        require(metadata.version.trim().length in 1..128) { "Image version is missing or too long." }
        require(architecturePattern.matches(metadata.architecture.trim())) { "Unsupported image architecture metadata." }
        require(sha256Pattern.matches(metadata.sha256.trim())) { "Image SHA-256 is missing or invalid." }
        require(metadata.sizeBytes > 0L) { "Image size must be positive." }
        require(metadata.downloadedAt > 0L) { "Image download date is missing." }
        require(metadata.license.trim().isNotEmpty() && !metadata.license.equals("unknown", ignoreCase = true)) {
            "Image license must be explicitly declared."
        }
        require(metadata.verified) { "Unverified image metadata cannot be registered." }
    }
}
