package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.migration.VmMigrationPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.json.JSONArray

class VmMigrationPolicyTest {
    @Test
    fun migrationAddsAllDefaultsToLegacyVmEntries() {
        val result = JSONArray(VmMigrationPolicy.normalize("[{\"name\":\"legacy\"}]", 1))
            .getJSONObject(0)

        assertEquals("AUTO", result.getString("mode"))
        assertEquals("BALANCED", result.getString("performancePreset"))
        assertEquals("AUTO", result.getString("profile"))
        assertEquals("AUTO", result.getString("gpuBackend"))
        assertEquals("NAT", result.getString("networkMode"))
    }

    @Test
    fun migrationPreservesExistingValues() {
        val result = JSONArray(
            VmMigrationPolicy.normalize(
                "[{\"mode\":\"EXPERT\",\"networkMode\":\"DISABLED\"}]",
                2,
            ),
        ).getJSONObject(0)

        assertEquals("EXPERT", result.getString("mode"))
        assertEquals("DISABLED", result.getString("networkMode"))
        assertEquals("BALANCED", result.getString("performancePreset"))
    }

    @Test
    fun currentSchemaIsValidatedWithoutChangingJson() {
        val source = "[{\"name\":\"current\"}]"

        assertEquals(source, VmMigrationPolicy.normalize(source, VmMigrationPolicy.CURRENT_SCHEMA))
    }

    @Test
    fun unsupportedSchemaAndMalformedJsonAreRejectedBeforePersistence() {
        assertFailsWith<IllegalArgumentException> {
            VmMigrationPolicy.normalize("[]", VmMigrationPolicy.CURRENT_SCHEMA + 1)
        }
        assertFailsWith<Exception> {
            VmMigrationPolicy.normalize("not-json", 1)
        }
    }
}
