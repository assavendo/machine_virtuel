package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.RuntimePaths
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimePathsTest {
    @Test
    fun virtiofsdIsUnavailableWithoutItsIsolatedLibraryDirectory() {
        val root = createTempDir(prefix = "runtime-paths-")
        try {
            val paths = RuntimePaths(root)
            paths.virtiofsd.parentFile.mkdirs()
            paths.virtiofsd.writeText("binary")
            paths.virtiofsd.setExecutable(true, false)

            assertFalse(paths.hasVirtiofsd())

            paths.virtiofsdLibDir.mkdirs()
            assertTrue(paths.hasVirtiofsd())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun swtpmIsUnavailableWithoutItsIsolatedLibraryDirectory() {
        val root = createTempDir(prefix = "runtime-paths-")
        try {
            val paths = RuntimePaths(root)
            paths.swtpm.parentFile.mkdirs()
            paths.swtpm.writeText("binary")
            paths.swtpm.setExecutable(true, false)

            assertFalse(paths.hasSwtpm())

            paths.swtpmLibDir.mkdirs()
            assertTrue(paths.hasSwtpm())
        } finally {
            root.deleteRecursively()
        }
    }
}
