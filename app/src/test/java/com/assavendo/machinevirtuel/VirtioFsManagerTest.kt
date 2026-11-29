package com.assavendo.machinevirtuel

import com.assavendo.machinevirtuel.runtime.RuntimePaths
import com.assavendo.machinevirtuel.runtime.VirtioFsManager
import com.assavendo.machinevirtuel.vm.VmConfig
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull

class VirtioFsManagerTest {
    @Test
    fun missingRuntimeFallsBackWithoutStartingAProcess() {
        val root = createTempDir(prefix = "virtiofs-")
        try {
            val paths = RuntimePaths(root)
            val runtimeDir = File(root, "vm").apply { mkdirs() }
            val vm = VmConfig(name = "missing-runtime", sharedDirPath = root.absolutePath)

            assertNull(VirtioFsManager.start(paths, vm, runtimeDir, File(root, "log")))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun invalidSharedDirectoryFallsBackWithoutStartingAProcess() {
        val fixture = fixture()
        try {
            val vm = VmConfig(
                name = "invalid-share",
                sharedDirPath = File(fixture.root, "does-not-exist").absolutePath,
            )

            assertNull(VirtioFsManager.start(fixture.paths, vm, fixture.runtimeDir, fixture.log))
        } finally {
            fixture.root.deleteRecursively()
        }
    }

    @Test
    fun readOnlyShareIsRejectedUntilAReadOnlyVirtioFsPolicyExists() {
        val fixture = fixture()
        try {
            val shared = File(fixture.root, "shared").apply { mkdirs() }
            val vm = VmConfig(
                name = "readonly-share",
                sharedDirPath = shared.absolutePath,
                sharedDirReadOnly = true,
            )

            assertNull(VirtioFsManager.start(fixture.paths, vm, fixture.runtimeDir, fixture.log))
        } finally {
            fixture.root.deleteRecursively()
        }
    }

    @Test
    fun failedDaemonStartupCleansSocketAndReturnsFallback() {
        val fixture = fixture()
        try {
            val shared = File(fixture.root, "shared").apply { mkdirs() }
            val vm = VmConfig(name = "daemon-failure", sharedDirPath = shared.absolutePath)
            val expectedSocket = File(fixture.runtimeDir, "virtiofs-${vm.id}.sock")
            expectedSocket.writeText("stale")

            assertNull(VirtioFsManager.start(fixture.paths, vm, fixture.runtimeDir, fixture.log))
            assertFalse(expectedSocket.exists())
        } finally {
            fixture.root.deleteRecursively()
        }
    }

    private data class Fixture(
        val root: File,
        val paths: RuntimePaths,
        val runtimeDir: File,
        val log: File,
    )

    private fun fixture(): Fixture {
        val root = createTempDir(prefix = "virtiofs-")
        val paths = RuntimePaths(root)
        paths.virtiofsd.parentFile.mkdirs()
        paths.virtiofsdLibDir.mkdirs()
        paths.virtiofsd.writeText("#!/bin/sh\nexit 0\n")
        check(paths.virtiofsd.setExecutable(true, false))
        val runtimeDir = File(root, "vm").apply { mkdirs() }
        return Fixture(root, paths, runtimeDir, File(root, "virtiofs.log"))
    }
}
