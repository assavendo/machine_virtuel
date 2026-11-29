package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.VmLogPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VmLogPolicyTest {
    @Test
    fun redactsSensitiveAssignmentsAndPemKeys() {
        val message = "token=abc123 password:secret -----BEGIN PRIVATE KEY-----abc-----END PRIVATE KEY-----"

        val sanitized = VmLogPolicy.sanitize(message)

        assertFalse(sanitized.contains("abc123"))
        assertFalse(sanitized.contains("password:secret"))
        assertFalse(sanitized.contains("BEGIN PRIVATE KEY"))
        assertTrue(sanitized.contains("<redacted>"))
        assertTrue(sanitized.contains("<redacted-key>"))
    }

    @Test
    fun keepsOperationalTextAndDeclaresBoundedRetention() {
        val sanitized = VmLogPolicy.sanitize("backend=qemu state=RUNNING")

        assertEquals("backend=qemu state=RUNNING", sanitized)
        assertTrue(VmLogPolicy.MAX_LOG_BYTES > 0)
        assertTrue(VmLogPolicy.MAX_ROTATED_FILES >= 1)
    }
}
