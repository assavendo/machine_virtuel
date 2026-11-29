package com.assavendo.machinevirtuel.runtime

import android.content.Context

object PackageTrustStore {
    private const val PREFS = "phoenixvm_package_trust_v1"
    private const val KEYS = "trusted_sha256_keys"

    fun normalize(fingerprint: String): String {
        return PackageTrustPolicy.normalize(fingerprint)
    }

    fun isTrusted(context: Context, fingerprint: String): Boolean {
        val normalized = normalize(fingerprint)
        return prefs(context).getStringSet(KEYS, emptySet()).orEmpty().contains(normalized)
    }

    fun trust(context: Context, fingerprint: String) {
        val normalized = normalize(fingerprint)
        val current = prefs(context).getStringSet(KEYS, emptySet()).orEmpty().toMutableSet()
        current += normalized
        check(prefs(context).edit().putStringSet(KEYS, current).commit()) {
            "Impossible d'enregistrer la clé de confiance du package."
        }
    }

    /**
     * Atomically adds a replacement key while retaining the previous key. This is
     * deliberately additive: callers revoke the previous key only after all
     * packages signed with it have been migrated and verified.
     */
    fun rotate(context: Context, previous: String, replacement: String) {
        val current = prefs(context).getStringSet(KEYS, emptySet()).orEmpty()
        val rotated = PackageTrustPolicy.rotate(current, previous, replacement)
        check(prefs(context).edit().putStringSet(KEYS, rotated).commit()) {
            "Impossible d'enregistrer la rotation de la clé de confiance du package."
        }
    }

    fun revoke(context: Context, fingerprint: String) {
        val normalized = normalize(fingerprint)
        val current = prefs(context).getStringSet(KEYS, emptySet()).orEmpty().toMutableSet()
        current.remove(normalized)
        check(prefs(context).edit().putStringSet(KEYS, current).commit()) {
            "Impossible de révoquer la clé de confiance du package."
        }
    }

    fun trusted(context: Context): Set<String> =
        prefs(context).getStringSet(KEYS, emptySet()).orEmpty().toSet().sorted().toSet()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
