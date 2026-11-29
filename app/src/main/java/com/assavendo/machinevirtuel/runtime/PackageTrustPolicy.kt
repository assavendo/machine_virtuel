package com.assavendo.machinevirtuel.runtime

object PackageTrustPolicy {
    private val fingerprintRegex = Regex("[A-Fa-f0-9]{64}")

    fun normalize(fingerprint: String): String {
        require(fingerprintRegex.matches(fingerprint)) { "Empreinte Ed25519 invalide." }
        return fingerprint.lowercase()
    }

    /**
     * Adds the replacement key without revoking the previous key. Existing packages
     * remain importable until an operator explicitly revokes the previous fingerprint.
     */
    fun rotate(trusted: Set<String>, previous: String, replacement: String): Set<String> {
        val oldKey = normalize(previous)
        val newKey = normalize(replacement)
        require(oldKey in trusted.map { normalize(it) }) {
            "La clé précédente n'est pas approuvée sur cet appareil."
        }
        require(oldKey != newKey) { "La nouvelle clé doit être différente de l'ancienne." }
        return trusted.map { normalize(it) }.toMutableSet().apply { add(newKey) }.toSet()
    }
}
