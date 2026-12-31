package ru.zpotify

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.File
import java.io.IOException
import javax.inject.Inject

private const val UPDATES_DIR = "updates"
private const val AVAILABILITY_THROTTLE_MS = 20_000L

sealed interface DevUpdatePhase {
    data object Idle : DevUpdatePhase

    data object Checking : DevUpdatePhase

    data class Downloading(
        val percent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : DevUpdatePhase

    data class ReadyToInstall(
        val apkFile: File,
        val versionName: String,
        val versionCode: Int,
        val launchFailed: Boolean = false,
    ) : DevUpdatePhase

    data class NeedsPermission(
        val apkFile: File,
        val versionName: String,
        val versionCode: Int,
    ) : DevUpdatePhase

    data class Error(
        val detail: String? = null,
    ) : DevUpdatePhase
}

data class DevUpdateUiState(
    val dialogVisible: Boolean = false,
    val phase: DevUpdatePhase = DevUpdatePhase.Idle,
    val hasNewerVersion: Boolean = false,
)

interface DevUpdateInstaller {
    fun installedVersionCode(): Long

    fun canInstallPackages(): Boolean

    fun openInstaller(apkFile: File): Boolean

    fun openInstallSettings()
}

class AndroidDevUpdateInstaller
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : DevUpdateInstaller {
        override fun installedVersionCode(): Long {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
        }

        override fun canInstallPackages(): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

        override fun openInstaller(apkFile: File): Boolean {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.update.fileprovider", apkFile)
            val intent =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, APK_MIME_TYPE)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            return runCatching { context.startActivity(intent) }.isSuccess
        }

        override fun openInstallSettings() {
            val packageUri = Uri.parse("package:${context.packageName}")
            val intent =
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            runCatching { context.startActivity(intent) }.onFailure {
                val fallback = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(fallback) }
            }
        }

        companion object {
            const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        }
    }

@HiltViewModel
class DevUpdateViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val client: DevUpdateClient,
        private val installer: DevUpdateInstaller,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(DevUpdateUiState())
        val state: StateFlow<DevUpdateUiState> = mutableState.asStateFlow()

        private var downloadJob: Job? = null
        private var settingsFlowPending = false
        private var lastAvailabilityCheckMs = 0L

        init {
            refreshAvailability()
        }

        @Suppress("SwallowedException")
        fun refreshAvailability(force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastAvailabilityCheckMs < AVAILABILITY_THROTTLE_MS) return
            lastAvailabilityCheckMs = now
            viewModelScope.launch {
                try {
                    val release = client.fetchRelease()
                    val newer = release.versionCode > installer.installedVersionCode()
                    mutableState.update { it.copy(hasNewerVersion = newer) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    lastAvailabilityCheckMs = 0L
                } catch (e: JSONException) {
                    lastAvailabilityCheckMs = 0L
                } catch (e: IllegalArgumentException) {
                    lastAvailabilityCheckMs = 0L
                }
            }
        }

        fun onMenuClicked() {
            refreshAvailability()
            mutableState.update { it.copy(dialogVisible = true) }
            when (val phase = mutableState.value.phase) {
                is DevUpdatePhase.Idle,
                is DevUpdatePhase.Error,
                -> {
                    startDownload()
                }

                is DevUpdatePhase.ReadyToInstall -> {
                    if (!phase.apkFile.exists()) {
                        startDownload()
                    } else {
                        attemptInstall(phase.apkFile, phase.versionName, phase.versionCode)
                    }
                }

                is DevUpdatePhase.NeedsPermission -> {
                    if (!phase.apkFile.exists()) startDownload()
                }

                is DevUpdatePhase.Checking,
                is DevUpdatePhase.Downloading,
                -> {
                    return
                }
            }
        }

        fun startDownload() {
            downloadJob?.cancel()
            settingsFlowPending = false
            val targetDir = File(context.cacheDir, UPDATES_DIR)
            mutableState.update { it.copy(dialogVisible = true, phase = DevUpdatePhase.Checking) }
            downloadJob =
                viewModelScope.launch {
                    try {
                        val release = client.fetchRelease()
                        val cached = client.findCachedApk(release, targetDir)
                        val apkFile =
                            cached ?: client.downloadApk(release, targetDir) { percent, downloaded, total ->
                                mutableState.update {
                                    it.copy(
                                        phase = DevUpdatePhase.Downloading(percent, downloaded, total),
                                    )
                                }
                            }
                        onDownloaded(apkFile, release)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        mutableState.update { it.copy(phase = DevUpdatePhase.Error(e.message)) }
                    } catch (e: JSONException) {
                        mutableState.update { it.copy(phase = DevUpdatePhase.Error(e.message)) }
                    } catch (e: IllegalArgumentException) {
                        mutableState.update { it.copy(phase = DevUpdatePhase.Error(e.message)) }
                    }
                }
        }

        fun onCancelDownload() {
            downloadJob?.cancel()
            downloadJob = null
            File(context.cacheDir, UPDATES_DIR).listFiles()?.forEach { file ->
                if (file.name.endsWith(".part")) file.delete()
            }
            mutableState.value = DevUpdateUiState(dialogVisible = false, phase = DevUpdatePhase.Idle)
        }

        fun onDismissDialog() {
            mutableState.update { it.copy(dialogVisible = false) }
        }

        fun onInstallClicked() {
            when (val phase = mutableState.value.phase) {
                is DevUpdatePhase.ReadyToInstall -> {
                    attemptInstall(phase.apkFile, phase.versionName, phase.versionCode)
                }

                is DevUpdatePhase.NeedsPermission -> {
                    attemptInstall(phase.apkFile, phase.versionName, phase.versionCode)
                }

                else -> {
                    return
                }
            }
        }

        fun onOpenInstallSettings() {
            settingsFlowPending = true
            installer.openInstallSettings()
        }

        fun onHostResumed() {
            refreshAvailability()
            val phase = mutableState.value.phase
            if (phase is DevUpdatePhase.NeedsPermission && settingsFlowPending && installer.canInstallPackages()) {
                settingsFlowPending = false
                attemptInstall(phase.apkFile, phase.versionName, phase.versionCode)
            }
        }

        private fun onDownloaded(
            apkFile: File,
            release: ApkRelease,
        ) {
            attemptInstall(apkFile, release.versionName, release.versionCode)
        }

        private fun attemptInstall(
            apkFile: File,
            versionName: String,
            versionCode: Int,
        ) {
            if (!apkFile.exists()) {
                startDownload()
                return
            }
            if (!installer.canInstallPackages()) {
                mutableState.update {
                    it.copy(phase = DevUpdatePhase.NeedsPermission(apkFile, versionName, versionCode))
                }
                return
            }
            val opened = installer.openInstaller(apkFile)
            mutableState.update {
                it.copy(
                    phase = DevUpdatePhase.ReadyToInstall(apkFile, versionName, versionCode, launchFailed = !opened),
                )
            }
        }
    }
