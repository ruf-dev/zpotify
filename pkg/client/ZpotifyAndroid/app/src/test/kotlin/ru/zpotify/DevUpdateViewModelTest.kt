package ru.zpotify

import android.app.Application
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import ru.zpotify.core.testing.MainDispatcherRule
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class DevUpdateViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Application get() = RuntimeEnvironment.getApplication()

    private class FakeClient(
        var release: ApkRelease =
            ApkRelease(
                versionCode = 42,
                versionName = "0.1.0-dev",
                apkUrl = "https://zpotify.ru/apk/dev/fake.apk",
                sha256 = "a".repeat(64),
                sizeBytes = 100L,
            ),
        var failure: Throwable? = null,
        var cached: Boolean = false,
        var hangDownload: Boolean = false,
    ) : DevUpdateClient {
        var fetchCalls = 0
        var downloadCalls = 0

        override suspend fun fetchRelease(): ApkRelease {
            fetchCalls++
            failure?.let { throw it }
            return release
        }

        override suspend fun downloadApk(
            release: ApkRelease,
            targetDir: File,
            onProgress: (Int, Long, Long) -> Unit,
        ): File {
            downloadCalls++
            if (hangDownload) {
                onProgress(25, 25L, 100L)
                awaitCancellation()
            }
            onProgress(50, 50L, 100L)
            onProgress(100, 100L, 100L)
            targetDir.mkdirs()
            return File(targetDir, "test-fake-${release.versionCode}.apk").apply {
                writeBytes(ByteArray(128))
            }
        }

        override fun findCachedApk(
            release: ApkRelease,
            targetDir: File,
        ): File? {
            if (!cached) return null
            targetDir.mkdirs()
            return File(targetDir, "cached-${release.versionCode}.apk").apply {
                if (!exists()) writeBytes(ByteArray(128))
            }
        }
    }

    private class FakeInstaller(
        var allowed: Boolean = true,
        var openResult: Boolean = true,
        var installedVersion: Long = 40L,
    ) : DevUpdateInstaller {
        var openCalls = 0
        var settingsCalls = 0

        override fun installedVersionCode(): Long = installedVersion

        override fun canInstallPackages(): Boolean = allowed

        override fun openInstaller(apkFile: File): Boolean {
            openCalls++
            return openResult
        }

        override fun openInstallSettings() {
            settingsCalls++
        }
    }

    @Test
    fun manifestParserValidatesFields() {
        val sha = "ab".repeat(32).uppercase()
        val parsed =
            parseApkReleaseJson(
                """{"versionCode":12,"versionName":"1.2","apkUrl":"https://zpotify.ru/a.apk","sha256":"$sha"}""",
            )
        assertEquals(12, parsed.versionCode)
        assertEquals("1.2", parsed.versionName)
        assertEquals(sha.lowercase(), parsed.sha256)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            parseApkReleaseJson("""{"versionCode":0,"apkUrl":"https://zpotify.ru/a.apk"}""")
        }
    }

    @Test
    fun menuClickDownloadsAndLaunchesInstaller() =
        runTest {
            val client = FakeClient()
            val installer = FakeInstaller()
            val vm = DevUpdateViewModel(context, client, installer)

            vm.onMenuClicked()
            advanceUntilIdle()

            val phase = vm.state.value.phase as DevUpdatePhase.ReadyToInstall
            assertTrue(vm.state.value.dialogVisible)
            assertEquals("0.1.0-dev", phase.versionName)
            assertTrue(phase.apkFile.exists())
            assertEquals(1, client.downloadCalls)
            assertEquals(1, installer.openCalls)

            vm.onDismissDialog()
            assertFalse(vm.state.value.dialogVisible)
            assertTrue(vm.state.value.phase is DevUpdatePhase.ReadyToInstall)

            vm.onMenuClicked()
            advanceUntilIdle()
            assertEquals(2, installer.openCalls)
            assertEquals(1, client.downloadCalls)
            vm.onDismissDialog()
            phase.apkFile.delete()
        }

    @Test
    fun cachedApkSkipsDownload() =
        runTest {
            val client = FakeClient(cached = true)
            val installer = FakeInstaller()
            val vm = DevUpdateViewModel(context, client, installer)

            vm.onMenuClicked()
            advanceUntilIdle()

            assertTrue(vm.state.value.phase is DevUpdatePhase.ReadyToInstall)
            assertEquals(0, client.downloadCalls)
            assertEquals(1, installer.openCalls)
            (vm.state.value.phase as DevUpdatePhase.ReadyToInstall).apkFile.delete()
        }

    @Test
    fun permissionFlowOnlyAutoInstallsAfterReturningFromSettings() =
        runTest {
            val client = FakeClient()
            val installer = FakeInstaller(allowed = false)
            val vm = DevUpdateViewModel(context, client, installer)

            vm.onMenuClicked()
            advanceUntilIdle()

            assertTrue(vm.state.value.phase is DevUpdatePhase.NeedsPermission)
            assertEquals(0, installer.openCalls)

            installer.allowed = true
            vm.onHostResumed()
            assertTrue(vm.state.value.phase is DevUpdatePhase.NeedsPermission)

            installer.allowed = false
            vm.onOpenInstallSettings()
            assertEquals(1, installer.settingsCalls)
            vm.onHostResumed()
            assertTrue(vm.state.value.phase is DevUpdatePhase.NeedsPermission)

            installer.allowed = true
            vm.onHostResumed()
            assertTrue(vm.state.value.phase is DevUpdatePhase.ReadyToInstall)
            assertEquals(1, installer.openCalls)
            (vm.state.value.phase as DevUpdatePhase.ReadyToInstall).apkFile.delete()
        }

    @Test
    fun failureShowsErrorAndRetryRecovers() =
        runTest {
            val client = FakeClient(failure = IOException("offline"))
            val installer = FakeInstaller()
            val vm = DevUpdateViewModel(context, client, installer)

            vm.onMenuClicked()
            advanceUntilIdle()
            assertTrue(vm.state.value.phase is DevUpdatePhase.Error)

            client.failure = null
            vm.startDownload()
            advanceUntilIdle()
            assertTrue(vm.state.value.phase is DevUpdatePhase.ReadyToInstall)
            (vm.state.value.phase as DevUpdatePhase.ReadyToInstall).apkFile.delete()
        }

    @Test
    fun cancelDownloadResetsToIdleAndClosesDialog() =
        runTest {
            val client = FakeClient(hangDownload = true)
            val installer = FakeInstaller()
            val vm = DevUpdateViewModel(context, client, installer)

            vm.onMenuClicked()
            val phase = vm.state.value.phase
            assertTrue(phase is DevUpdatePhase.Downloading)
            assertEquals(25, (phase as DevUpdatePhase.Downloading).percent)

            vm.onCancelDownload()
            assertEquals(DevUpdatePhase.Idle, vm.state.value.phase)
            assertFalse(vm.state.value.dialogVisible)
            assertEquals(0, installer.openCalls)
        }
}

@RunWith(RobolectricTestRunner::class)
class DevUpdateAvailabilityTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun hasNewerVersionOnlyWhenManifestVersionCodeIsHigher() =
        runTest {
            val context = RuntimeEnvironment.getApplication()
            val release = ApkRelease(42, "0.1.0", "https://zpotify.ru/a.apk", "", 100L)
            val client =
                object : DevUpdateClient {
                    override suspend fun fetchRelease(): ApkRelease = release

                    override suspend fun downloadApk(
                        release: ApkRelease,
                        targetDir: File,
                        onProgress: (Int, Long, Long) -> Unit,
                    ): File = File(targetDir, "unused.apk")

                    override fun findCachedApk(
                        release: ApkRelease,
                        targetDir: File,
                    ): File? = null
                }
            val installer =
                object : DevUpdateInstaller {
                    var installed = 42L

                    override fun installedVersionCode(): Long = installed

                    override fun canInstallPackages(): Boolean = true

                    override fun openInstaller(apkFile: File): Boolean = true

                    override fun openInstallSettings() = Unit
                }

            val vm = DevUpdateViewModel(context, client, installer)
            advanceUntilIdle()
            assertFalse(vm.state.value.hasNewerVersion)

            installer.installed = 41L
            vm.refreshAvailability(force = true)
            advanceUntilIdle()
            assertTrue(vm.state.value.hasNewerVersion)

            installer.installed = 43L
            vm.refreshAvailability(force = true)
            advanceUntilIdle()
            assertFalse(vm.state.value.hasNewerVersion)
        }
}
