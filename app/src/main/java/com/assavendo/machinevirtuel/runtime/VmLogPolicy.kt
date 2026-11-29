package com.assavendo.machinevirtuel.runtime

object VmLogPolicy {
    const val MAX_LOG_BYTES = 1_048_576
    const val MAX_ROTATED_FILES = 3

    private val sensitiveAssignment = Regex(
        "(?i)(token|access[_-]?token|password|passwd|secret|authorization|private[_-]?key)\\s*[:=]\\s*[^\\s,;]+",
    )
    private val pemBlock = Regex(
        "-----BEGIN [^-]+-----.*?-----END [^-]+-----",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun sanitize(message: String): String {
        val withoutPem = pemBlock.replace(message, "<redacted-key>")
        return sensitiveAssignment.replace(withoutPem) { match ->
            match.value.substringBefore(':', match.value.substringBefore('=')).trim() + "=<redacted>"
        }
    }
}
