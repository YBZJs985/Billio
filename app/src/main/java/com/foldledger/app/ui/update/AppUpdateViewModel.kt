package com.foldledger.app.ui.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.*
import androidx.lifecycle.viewModelScope
import com.foldledger.app.BuildConfig
import com.foldledger.app.core.update.CachedUpdate
import com.foldledger.app.core.update.*
import com.foldledger.app.core.update.UpdateFiles
import com.foldledger.app.core.update.UpdateRelease
import com.foldledger.app.core.update.UpdateSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data class Status(val message: String) : UpdateState
    data class Offer(val release: UpdateRelease, val failed: Boolean = false) : UpdateState
    data class Downloading(val release: UpdateRelease, val progress: Int? = null, val bytes:Long=0, val total:Long?=release.sizeBytes, val speed:Long=0, val route: DownloadRoute = DownloadRoute.AUTO) : UpdateState
    data class Ready(val apk: CachedUpdate) : UpdateState
    data class Permission(val apk: CachedUpdate) : UpdateState
    data class External(val apk: CachedUpdate, val installing: Boolean) : UpdateState
    data class InstallRetry(val apk: CachedUpdate, val message: String) : UpdateState
}

internal class ForegroundGate {
    private var last:Long?=null
    var external=false
    fun enter(now:Long, idle:Boolean):Boolean {
        if(external) { external=false; return false }
        if(!idle || last?.let { now-it<6000 }==true) return false
        last=now
        return true
    }
}

internal data class ExternalDownloadRequest(
    val url: String,
    val clipboardCode: String? = null,
    val isBackup: Boolean = false
)

internal class AppUpdateViewModel @JvmOverloads constructor(
    private val app: Application,
    injected: UpdateSource? = null,
    private val publicClaimer: suspend (UpdateRelease, Long) -> PublicClaimResult = ::claimPublicDownload
) : AndroidViewModel(app), DefaultLifecycleObserver {
    private val gate=ForegroundGate()
    private val lifecycle get()=ProcessLifecycleOwner.get().lifecycle
    private var automaticJob: Job?=null
    fun leftForExternal() {
        gate.external=true
        if(mutableState.value==UpdateState.Checking(false)) {
            automaticJob?.cancel()
            mutableState.value=UpdateState.Idle
        }
    }
    // A short round trip may never stop the process. Only clear its marker
    // once the process has already resumed, after any ON_START dispatch.
    fun resumed() {
        if(lifecycle.currentState==Lifecycle.State.RESUMED) gate.external=false
    }
    override fun onResume(owner: LifecycleOwner) { gate.external=false }
    override fun onStart(owner:LifecycleOwner) = foreground(android.os.SystemClock.elapsedRealtime())
    fun foreground(now:Long) {
        if(gate.enter(now,mutableState.value==UpdateState.Idle || mutableState.value is UpdateState.Status)) check(false)
    }
    override fun onCleared() { if(started) lifecycle.removeObserver(this) }
    fun skip() {
        val release=(mutableState.value as? UpdateState.Offer)?.release ?: return
        if(release.required) return
        pending.edit().putBoolean(skipKey(release), true).apply()
        dismiss()
    }
    fun clearStatus(status:UpdateState.Status) { mutableState.compareAndSet(status,UpdateState.Idle) }

    private val currentVersion = BuildConfig.VERSION_CODE.toLong()
    private val repository = UpdateRepository(AndroidBetaVault(app))
    val beta = repository.beta
    private val source = injected ?: repository
    private val verifying = MutableStateFlow(false)
    val busy = verifying.asStateFlow()
    private val validation = MutableStateFlow<String?>(null)
    val validationError = validation.asStateFlow()
    fun resetError() { validation.value = null }
    fun switchChannel(password: String?) {
        if (verifying.value || (password == null) != beta.value) return
        if (mutableState.value !is UpdateState.Checking && mutableState.value !is UpdateState.Status &&
            mutableState.value != UpdateState.Idle) return
        automaticJob?.cancel()
        mutableState.value = UpdateState.Idle
        verifying.value = true
        resetError()
        viewModelScope.launch {
            try {
                if (password == null) repository.disable() else repository.unlock(password, currentVersion)
                mutableState.value = UpdateState.Status(if (password == null)
                    "已关闭内测更新，恢复公开版本通道" else "内测更新已开启")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (password == null) mutableState.value = UpdateState.Status("清除凭证失败，请重试")
                else validation.value = when (e) {
                    is InvalidBeta -> "口令不正确"
                    is MissingSource -> "内测服务未配置"
                    else -> "暂时无法验证，请重试"
                }
            } finally { verifying.value = false }
        }
    }

    private fun skipKey(release: UpdateRelease) = "skip_${release.channel}_${release.versionCode}_${release.versionName}"
    private val files = UpdateFiles(app)
    private val pending = app.getSharedPreferences("billio_pending_update", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()
    private val pendingExternal = MutableStateFlow<ExternalDownloadRequest?>(null)
    val externalDownload = pendingExternal.asStateFlow()
    fun consumeExternalDownload() { pendingExternal.value = null }
    var resumeInstall=false
        private set
    private var started = false
    private var downloadJob: Job? = null
    private var claimingGateway = false
    private var cachedDirectClaim: Pair<Long, UpdateRelease>? = null
    private var cachedDirectAtMs = 0L

    fun start() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) { files.cleanObsolete(currentVersion) }
        if (pending.getLong("version", 0) > currentVersion) permissionReturned()
        else clearPending()
        lifecycle.addObserver(this)
    }

    fun check(manual: Boolean = true) {
        when (val visible = mutableState.value) {
            is UpdateState.Checking -> {
                if (manual && !visible.manual) mutableState.value = UpdateState.Checking(true)
                return
            }
            UpdateState.Idle, is UpdateState.Status -> Unit
            else -> return
        }
        if (verifying.value) return
        mutableState.value = UpdateState.Checking(manual)
        automaticJob=viewModelScope.launch {
            try {
                val release = source.check(currentVersion)
                if(!isActive) return@launch
                val showResult = (mutableState.value as? UpdateState.Checking)?.manual == true
                mutableState.value = when {
                    release != null && (showResult || release.required || !pending.getBoolean(skipKey(release), false)) -> UpdateState.Offer(release)
                    showResult -> UpdateState.Status("当前已是最新版本 v${BuildConfig.VERSION_NAME}")
                    else -> UpdateState.Idle
                }
            } catch (error: CancellationException) {
                throw error
            } catch (e: Exception) {
                if(!isActive) return@launch
                val showResult = (mutableState.value as? UpdateState.Checking)?.manual == true
                mutableState.value = when {
                    e is InvalidBeta -> UpdateState.Status("内测口令已失效，请重新验证")
                    !showResult -> UpdateState.Idle
                    e is MissingSource -> UpdateState.Status("更新服务未配置")
                    e is MissingApk -> UpdateState.Status("暂无可下载的正式版")
                    else -> UpdateState.Status("暂时无法检查更新，请重试")
                }
            }
        }
    }

    fun download(release: UpdateRelease, route: DownloadRoute = DownloadRoute.AUTO) {
        val offer = mutableState.value as? UpdateState.Offer ?: return
        if (offer.release != release) return
        if (release.claimUrl != null) {
            downloadFromGateway(release)
            return
        }
        mutableState.value = UpdateState.Downloading(release, route = route)
        downloadJob = viewModelScope.launch {
            try {
                // Signed download links expire. Refresh before each attempt, including retries.
                val latest = if (!offer.failed && release.mirrorUrl() != null) release else source.check(currentVersion)
                if(!isActive) return@launch
                if (latest == null) {
                    mutableState.value = UpdateState.Status("当前已是最新版本 v${BuildConfig.VERSION_NAME}")
                    return@launch
                }
                if (skipKey(latest) != skipKey(release)) {
                    mutableState.value = UpdateState.Offer(latest)
                    return@launch
                }
                val apk = files.download(latest, route, { active ->
                    mutableState.update { previous ->
                        if (isActive && previous is UpdateState.Downloading && previous.release == release)
                            UpdateState.Downloading(release, route = active) else previous
                    }
                }) { percent,bytes,total,speed ->
                    mutableState.update { previous ->
                        if (isActive && previous is UpdateState.Downloading && previous.release == release) {
                            previous.copy(progress = percent,bytes=bytes,total=total,speed=speed)
                        } else previous
                    }
                }
                mutableState.value = if(app.packageManager.canRequestPackageInstalls()) UpdateState.Ready(apk) else UpdateState.Permission(apk)
            } catch (error: CancellationException) {
                throw error
            } catch (_: InvalidBeta) {
                if (isActive) mutableState.value = UpdateState.Status("内测口令已失效，请重新验证")
            } catch (_: Exception) {
                if(isActive) mutableState.value = UpdateState.Offer(release, failed = true)
            }
        }
    }

    private fun downloadFromGateway(release: UpdateRelease) {
        if (claimingGateway) return
        val externalOnly = release.deliveryMode != UpdateDeliveryMode.IN_APP_DIRECT
        claimingGateway = true
        if (!externalOnly) {
            mutableState.value = UpdateState.Downloading(release, route = DownloadRoute.AUTO)
        }
        downloadJob = viewModelScope.launch {
            try {
                // Retry within 2 minutes reuses the already-claimed signed URL once without consuming another API quota slot.
                val now = android.os.SystemClock.elapsedRealtime()
                val reused = cachedDirectClaim?.takeIf { (ver, _) ->
                    ver == release.versionCode && now - cachedDirectAtMs in 0L..120_000L
                }?.second
                if (reused != null && !externalOnly) {
                    cachedDirectClaim = null
                    runGatewayDirectDownload(release, reused)
                    return@launch
                }

                val claimed = try {
                    publicClaimer(release, currentVersion)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                if (!isActive) return@launch
                if (claimed == null) {
                    val fallbackExternal = when (release.deliveryMode) {
                        UpdateDeliveryMode.PGYER_WEB -> release.webDownloadUrl?.let { ExternalDownloadRequest(it) }
                        UpdateDeliveryMode.LANZOU_BACKUP -> release.backupUrl?.let {
                            ExternalDownloadRequest(it, release.backupCode, isBackup = true)
                        }
                        UpdateDeliveryMode.IN_APP_DIRECT -> null
                    }
                    if (fallbackExternal != null) {
                        mutableState.value = UpdateState.Offer(release)
                        pendingExternal.value = fallbackExternal
                    } else {
                        mutableState.value = UpdateState.Offer(release, failed = true)
                    }
                    return@launch
                }
                when (claimed) {
                    PublicClaimResult.NoUpdate -> {
                        mutableState.value = UpdateState.Status("当前已是最新版本 v${BuildConfig.VERSION_NAME}")
                    }
                    is PublicClaimResult.ExternalWeb -> {
                        val updatedMode = if (claimed.isBackup) UpdateDeliveryMode.LANZOU_BACKUP else UpdateDeliveryMode.PGYER_WEB
                        mutableState.value = UpdateState.Offer(release.copy(deliveryMode = updatedMode))
                        pendingExternal.value = ExternalDownloadRequest(claimed.url, claimed.clipboardCode, claimed.isBackup)
                    }
                    is PublicClaimResult.InAppDirect -> {
                        val target = claimed.release
                        if (skipKey(target) != skipKey(release)) {
                            mutableState.value = UpdateState.Offer(target)
                            return@launch
                        }
                        if (externalOnly) {
                            mutableState.value = UpdateState.Downloading(release, route = DownloadRoute.DIRECT)
                        }
                        cachedDirectClaim = release.versionCode to target
                        cachedDirectAtMs = android.os.SystemClock.elapsedRealtime()
                        runGatewayDirectDownload(release, target)
                    }
                }
            } finally {
                claimingGateway = false
            }
        }
    }

    private suspend fun runGatewayDirectDownload(release: UpdateRelease, target: UpdateRelease) {
        try {
            val apk = files.download(target, DownloadRoute.DIRECT, { active ->
                mutableState.update { previous ->
                    if (previous is UpdateState.Downloading && previous.release == release)
                        UpdateState.Downloading(release, route = active) else previous
                }
            }) { percent, bytes, total, speed ->
                mutableState.update { previous ->
                    if (previous is UpdateState.Downloading && previous.release == release) {
                        previous.copy(progress = percent, bytes = bytes, total = total, speed = speed)
                    } else previous
                }
            }
            cachedDirectClaim = null
            mutableState.value = if (app.packageManager.canRequestPackageInstalls()) UpdateState.Ready(apk) else UpdateState.Permission(apk)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            mutableState.value = UpdateState.Offer(release, failed = true)
        }
    }

    fun cancelDownload() {
        val downloading = mutableState.value as? UpdateState.Downloading ?: return
        downloadJob?.cancel()
        mutableState.value = UpdateState.Offer(downloading.release)
    }

    fun dismiss() {
        val active = mutableState.value
        if (when(active) {
            is UpdateState.Offer -> active.release.required
            is UpdateState.Ready -> active.apk.required
            is UpdateState.InstallRetry -> active.apk.required
            is UpdateState.Permission -> active.apk.required
            else -> true
        }) return
        clearPending()
        mutableState.value = UpdateState.Idle
    }

    fun prepareInstaller(apk: CachedUpdate, launch: (Intent) -> Unit) {
        if (mutableState.value != UpdateState.Ready(apk)) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            mutableState.value = UpdateState.Permission(apk)
            return
        }
        resumeInstall=false
        mutableState.value = UpdateState.External(apk, installing = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { files.verify(apk.file, apk.versionCode) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                withContext(Dispatchers.IO) { apk.file.delete() }
                clearPending()
                mutableState.value = UpdateState.Status("安装包校验失败，正在重新检查")
                check()
                return@launch
            }
            try {
                launch(files.installIntent(apk))
                clearPending()
            } catch (_: Exception) {
                mutableState.value = UpdateState.InstallRetry(apk, "无法打开系统安装器")
            }
        }
    }

    fun openPermission(apk: CachedUpdate, launch: (Intent) -> Unit) {
        if (mutableState.value != UpdateState.Permission(apk)) return
        mutableState.value = UpdateState.External(apk, installing = false)
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                pending.edit().putLong("version", apk.versionCode).putString("name", apk.versionName)
                    .putBoolean("required", apk.required).commit()
            }
            if (!saved) {
                mutableState.value = UpdateState.InstallRetry(apk, "无法保存安装进度，请重试")
                return@launch
            }
            try {
                launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", app.packageName, null)))
            } catch (_: Exception) {
                clearPending()
                mutableState.value = UpdateState.InstallRetry(apk, "无法打开安装授权设置")
            }
        }
    }

    fun permissionReturned() {
        val version = pending.getLong("version", 0)
        if (version <= currentVersion) return
        val name = pending.getString("name", null).orEmpty()
        val required = pending.getBoolean("required", false)
        val apk = CachedUpdate(version, name, files.apkFor(version), required)
        mutableState.value = when {
            !apk.file.isFile -> {
                clearPending()
                UpdateState.Status("安装包已被系统清理，请重新检查更新")
            }
            app.packageManager.canRequestPackageInstalls() -> UpdateState.Ready(apk).also { resumeInstall=true }
            else -> UpdateState.Permission(apk)
        }
    }

    fun retryInstall(apk: CachedUpdate) {
        if ((mutableState.value as? UpdateState.InstallRetry)?.apk == apk) mutableState.value = UpdateState.Ready(apk).also { resumeInstall=true }
    }

    fun installerReturned() {
        val active = mutableState.value as? UpdateState.External ?: return
        if (active.installing) mutableState.value = UpdateState.InstallRetry(active.apk, "安装未完成")
    }

    private fun clearPending() {
        if (pending.contains("version")) pending.edit().remove("version").remove("name").remove("required").apply()
    }
}
