@file:Suppress("DEPRECATION")
package com.foldledger.app.core.update

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.foldledger.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

internal interface BetaVault {
    fun read(): String?
    fun save(value: String?)
}

internal class AndroidBetaVault(context: Context) : BetaVault {
    private val prefs by lazy {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(context, "billio_beta", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }
    override fun read() = prefs.getString("credential", null)
    override fun save(value: String?) {
        val edit = prefs.edit()
        if (value == null) edit.remove("credential") else edit.putString("credential", value)
        if (!edit.commit()) throw IOException()
    }
}

internal class UpdateRepository(
    private val vault: BetaVault,
    private val github: UpdateSource = PublicGatewayUpdateSource(
        BuildConfig.PUBLIC_UPDATE_GATEWAY_URL,
        GitHubReleaseUpdateSource(BuildConfig.GITHUB_UPDATE_REPO)
    ),
    private val proxy: (String) -> UpdateSource = { PgyerProxyUpdateSource(BuildConfig.BETA_UPDATE_PROXY_URL, it) }
) : UpdateSource {
    private val enabled = MutableStateFlow(false)
    val beta = enabled.asStateFlow()
    private var generation = 0
    private var loaded = false
    suspend fun load() {
        if (loaded) return
        val ticket = generation
        val saved = withContext(Dispatchers.IO) { runCatching { vault.read() }.getOrNull() }
        if (generation == ticket) {
            enabled.value = !saved.isNullOrEmpty()
            loaded = true
        }
    }
    suspend fun unlock(password: String, current: Long) {
        require(password.isNotBlank())
        proxy(password).check(current)
        withContext(Dispatchers.IO) { vault.save(password) }
        generation++
        loaded = true
        enabled.value = true
    }
    suspend fun disable() {
        generation++
        withContext(Dispatchers.IO) { vault.save(null) }
        loaded = true
        enabled.value = false
    }
    override suspend fun check(currentVersionCode: Long): UpdateRelease? {
        load()
        if (!enabled.value) return github.check(currentVersionCode)
        val ticket = generation
        try {
            val credential = withContext(Dispatchers.IO) { vault.read() }
            if (credential.isNullOrEmpty()) throw InvalidBeta()
            return proxy(credential).check(currentVersionCode)
        } catch (e: InvalidBeta) {
            if (ticket == generation) disable()
            throw e
        }
    }
}

internal class LogoTaps {
    private var last = 0L
    private var count = 0
    fun tap(now: Long): Boolean {
        if (now - last > 2000) count = 0
        last = now
        if (++count < 10) return false
        count = 0
        return true
    }
}
