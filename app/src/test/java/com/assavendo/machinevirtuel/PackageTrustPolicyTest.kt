package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.PackageTrustPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PackageTrustPolicyTest {
    private val oldKey = "a".repeat(64)
    private val newKey = "b".repeat(64)

    @Test
    fun rotationAddsReplacementAndKeepsPreviousKey() {
        val result = PackageTrustPolicy.rotate(setOf(oldKey), oldKey, newKey)

        assertEquals(setOf(oldKey, newKey), result)
    }

    @Test
    fun rotationRequiresAnAlreadyTrustedPreviousKey() {
        assertFailsWith<IllegalArgumentException> {
            PackageTrustPolicy.rotate(emptySet(), oldKey, newKey)
        }
    }

    @Test
    fun rotationRejectsTheSameKey() {
        assertFailsWith<IllegalArgumentException> {
            PackageTrustPolicy.rotate(setOf(oldKey), oldKey, oldKey)
        }
    }
}
