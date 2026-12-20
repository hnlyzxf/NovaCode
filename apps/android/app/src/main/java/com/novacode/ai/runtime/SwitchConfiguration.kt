package com.novacode.ai.runtime

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.novacode.ai.agent.NativeCliClient
import com.novacode.ai.session.CliCatalog
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal interface SwitchConfigurationAccess {
    suspend fun call(path: String, body: JSONObject? = null): JSONObject
}

private const val REQUIRED_CARRIER_REVISION = 124
private val CarrierRevisionRegex = Regex("cli-bridge-v([0-9]+)")

internal object SwitchConfigurationCache {
    private data class CachedConnection(
        val url: String,
        val token: String,
        val client: NativeCliClient,
    )

    private val connectionMutexes = ConcurrentHashMap<String, Mutex>()
    private val connections = ConcurrentHashMap<String, CachedConnection>()
    private val snapshots = ConcurrentHashMap<Pair<String, String>, JSONObject>()
    private val prefetchMutex = Mutex()
    @Volatile private var lastPrefetchMs = 0L
    var snapshotVersion by mutableIntStateOf(0)
        private set

    fun peek(environment: String, path: String): JSONObject? = snapshots[environment to path]

    fun put(environment: String, path: String, value: JSONObject) {
        snapshots[environment to path] = value
        snapshotVersion++
    }

    /** Local private fallback store for provider API keys and model lists (used for Android OkHttp model discovery & instant ModelMenu sync). */
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("novacode_switch_local", Context.MODE_PRIVATE)

    fun saveProviderKey(context: Context, providerId: String, apiKey: String) {
        if (providerId.isBlank() || apiKey.isBlank()) return
        prefs(context).edit().putString("key:$providerId", apiKey).apply()
    }

    fun getProviderKey(context: Context, providerId: String): String? {
        if (providerId.isBlank()) return null
        return prefs(context).getString("key:$providerId", null)?.takeIf { it.isNotBlank() }
    }

    fun saveProviderModels(context: Context, providerId: String, models: List<String>) {
        if (providerId.isBlank()) return
        val cleaned = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        prefs(context).edit().putString("models:$providerId", org.json.JSONArray(cleaned).toString()).apply()
        snapshotVersion++
    }

    fun getProviderModels(context: Context, providerId: String): List<String> {
        if (providerId.isBlank()) return emptyList()
        val raw = prefs(context).getString("models:$providerId", null) ?: return emptyList()
        val arr = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
    }

    fun removeProvider(context: Context, providerId: String) {
        if (providerId.isBlank()) return
        prefs(context).edit()
            .remove("key:$providerId")
            .remove("models:$providerId")
            .apply()
        snapshotVersion++
    }

    /** Only the active provider is written to CLI configuration. */
    fun configuredModelsForCli(environment: String, cliDisplayName: String, context: Context? = null): List<String> {
        val state = peek(environment, "/switch/state") ?: return emptyList()
        val switchId = CliCatalog.switchIdForCatalog(cliDisplayName)
        val activeId = state.optJSONObject("active")?.optString(switchId).orEmpty()
        val providers = state.optJSONArray("providers") ?: return emptyList()
        val activeModels = LinkedHashSet<String>()
        for (i in 0 until providers.length()) {
            val p = providers.optJSONObject(i) ?: continue
            if (p.optString("cli") != switchId) continue
            if (p.optString("authMode") == "official") continue
            val pid = p.optString("id")
            if (activeId.isBlank() || pid != activeId) continue
            val primary = p.optString("model").trim()
            if (primary.isNotEmpty()) activeModels.add(primary)
            val arr = p.optJSONArray("models")
            if (arr != null) {
                for (j in 0 until arr.length()) {
                    arr.optString(j).trim().takeIf { it.isNotEmpty() }?.let(activeModels::add)
                }
            } else if (context != null) {
                getProviderModels(context, pid).forEach(activeModels::add)
            }
        }
        return activeModels.map { if (switchId == "opencode") "novacode/$it" else it }
    }

    fun clearConnection(environment: String) {
        connections.remove(environment)?.client?.close()
    }

    internal suspend fun getOrConnect(runtime: AgentRuntime, environment: String): NativeCliClient {
        connections[environment]?.let { return it.client }
        val mutex = connectionMutexes.computeIfAbsent(environment) { Mutex() }
        return mutex.withLock {
            connections[environment]?.let { return@withLock it.client }
            val endpoint = runtime.connectNativeCli("pi", environment)
            val token = checkNotNull(endpoint.authToken)
            val client = NativeCliClient(endpoint.url, token)
            try {
                val health = client.call("/health")
                val revision = CarrierRevisionRegex.matchEntire(health.optString("carrierRevision"))
                    ?.groupValues?.get(1)?.toIntOrNull() ?: 0
                if (revision < REQUIRED_CARRIER_REVISION) {
                    throw NativeCliRuntimePolicy.CarrierUpdateRequired()
                }
                connections[environment] = CachedConnection(endpoint.url, token, client)
                client
            } catch (failure: Throwable) {
                client.close()
                throw failure
            }
        }
    }

    suspend fun prefetch(context: Context, environment: String) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastPrefetchMs < 15_000L &&
            peek(environment, "/switch/accounts") != null &&
            peek(environment, "/switch/clis") != null &&
            peek(environment, "/switch/state") != null
        ) {
            return
        }
        if (!prefetchMutex.tryLock()) return
        try {
            lastPrefetchMs = now
            val appContext = context.applicationContext
            val access = AndroidSwitchConfigurationAccess(appContext, environment)
            withContext(Dispatchers.IO) {
                try {
                    getOrConnect(AgentRuntime(appContext), environment)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    return@withContext
                }
                coroutineScope {
                    launch { runCatching { access.call("/switch/accounts") } }
                    launch { runCatching { access.call("/switch/clis") } }
                    launch { runCatching { access.call("/switch/state") } }
                }
            }
        } finally {
            prefetchMutex.unlock()
        }
    }
}

internal class AndroidSwitchConfigurationAccess(
    context: Context,
    private val environment: String,
) : SwitchConfigurationAccess {
    private val runtime = AgentRuntime(context.applicationContext)

    override suspend fun call(path: String, body: JSONObject?): JSONObject {
        require(path.startsWith("/switch/"))
        val client = SwitchConfigurationCache.getOrConnect(runtime, environment)
        val result = try {
            client.call(path, body)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (io: IOException) {
            // Reconnect once if the cached endpoint restarted or dropped the socket.
            SwitchConfigurationCache.clearConnection(environment)
            val refreshed = SwitchConfigurationCache.getOrConnect(runtime, environment)
            refreshed.call(path, body)
        }
        if (path == "/switch/accounts" || path == "/switch/clis" || path == "/switch/state") {
            SwitchConfigurationCache.put(environment, path, result)
        } else if (path == "/switch/clis/action") {
            SwitchConfigurationCache.put(environment, "/switch/clis", result)
        } else if (path.startsWith("/switch/accounts/")) {
            SwitchConfigurationCache.put(environment, "/switch/accounts", result)
        } else if (path.startsWith("/switch/providers/") || path.startsWith("/switch/resources/") || path.startsWith("/switch/skills/")) {
            SwitchConfigurationCache.put(environment, "/switch/state", result)
        }
        return result
    }
}
