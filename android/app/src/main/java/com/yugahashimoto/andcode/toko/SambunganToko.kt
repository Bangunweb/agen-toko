package com.yugahashimoto.andcode.toko

import android.content.Context
import com.yugahashimoto.andcode.BuildConfig
import com.yugahashimoto.andcode.core.api.await
import com.yugahashimoto.andcode.data.connection.SecureSettingsRepository
import com.yugahashimoto.andcode.data.settings.AppPreferencesRepository
import com.yugahashimoto.andcode.runtime.local.CustomProviderDefinition
import com.yugahashimoto.andcode.runtime.local.CustomProviderStore
import com.yugahashimoto.andcode.runtime.local.LocalProviderCredentialStore
import com.yugahashimoto.andcode.runtime.local.mergeGuestJsonConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface TokoState {
    data object Disconnected : TokoState

    data object Starting : TokoState

    data class Waiting(val userCode: String, val url: String) : TokoState

    data object Checking : TokoState

    data class Connected(val name: String?) : TokoState

    data class Failed(val message: String) : TokoState
}

/**
 * Connects the on-device OpenCode to the user's Toko account: device login (or a pasted key),
 * then the provider, model catalogue and default model, without the user editing any config.
 * The key only lives in the encrypted settings and OpenCode's own auth.json.
 */
class TokoConnector(
    context: Context,
    private val settings: SecureSettingsRepository,
    private val preferences: AppPreferencesRepository,
    private val credentials: LocalProviderCredentialStore,
    private val providers: CustomProviderStore,
    http: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val store = context.getSharedPreferences("toko", Context.MODE_PRIVATE)

    // Redirects stay off: these calls carry the API key or the device secret.
    private val client =
        http.newBuilder().callTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    private val mutableState =
        MutableStateFlow(
            if (credentials.hasCredential(PROVIDER_ID)) {
                TokoState.Connected(store.getString(KEY_NAME, null))
            } else {
                TokoState.Disconnected
            },
        )
    val state: StateFlow<TokoState> = mutableState.asStateFlow()
    private var job: Job? = null

    /** Set by the application: restarts an already installed runtime so it picks the new key up. */
    var onConfigChanged: suspend () -> Unit = {}

    val isConnected: Boolean get() = credentials.hasCredential(PROVIDER_ID)

    fun login() = run {
        mutableState.value = TokoState.Starting
        val start =
            post("$SITE/toko/v1/device/start", "client" to "Android", "back" to BuildConfig.APPLICATION_ID).let { (code, body) ->
                if (code != 200) throw IOException(body.optJSONObject("error")?.optString("message")?.takeIf(String::isNotBlank) ?: "Server ${Merek.NAMA} sedang sibuk (HTTP $code).")
                body
            }
        val url = start.getString("verification_url")
        check(url.startsWith("$SITE/")) { "Alamat login tidak dikenal." }
        mutableState.value = TokoState.Waiting(start.getString("user_code"), url)
        val device = start.getString("device_code")
        val interval = start.optLong("interval", 3L).coerceIn(2L, 15L) * 1000L
        val deadline = System.currentTimeMillis() + start.optLong("expires_in", 600L) * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(interval)
            // A dropped connection while the browser is in front is normal: keep waiting.
            val (code, body) =
                try {
                    post("$SITE/toko/v1/device/poll", "device_code" to device)
                } catch (_: IOException) {
                    continue
                }
            when {
                body.optString("status") == "ok" -> {
                    apply(body.getString("api_key"), body.optJSONObject("account")?.optString("name"))
                    return@run
                }
                code == 403 -> throw IOException("Sambungan ditolak di browser.")
                code == 410 -> throw IOException("Kode kedaluwarsa. Coba lagi.")
            }
        }
        throw IOException("Kode kedaluwarsa. Coba lagi.")
    }

    fun useKey(raw: String) = run {
        val key = raw.filterNot(Char::isWhitespace)
        if (key.length < 20) throw IOException("Kunci API tidak lengkap. Salin lagi dari menu Kunci API.")
        apply(key, null)
    }

    fun cancel() {
        job?.cancel()
        mutableState.value =
            if (isConnected) TokoState.Connected(store.getString(KEY_NAME, null)) else TokoState.Disconnected
    }

    fun disconnect() = run {
        credentials.clearCredential(PROVIDER_ID)
        providers.remove(PROVIDER_ID)
        BwSaldo.reset()
        store.edit().clear().putBoolean(KEY_CLEANUP, true).apply()
        mutableState.value = TokoState.Disconnected
        onConfigChanged()
    }

    /** Refreshes the model list in the background; failing leaves the saved one in place. */
    fun refreshCatalog() {
        if (!isConnected) return
        scope.launch {
            runCatching { fetchCatalog() }
        }
    }

    private suspend fun apply(
        key: String,
        name: String?,
    ) {
        mutableState.value = TokoState.Checking
        val status = get("$ROUTER/account", key).first
        if (status == 401 || status == 403) throw IOException("Kunci ditolak. Buat kunci baru di menu Kunci API akunmu.")
        if (status != 200) throw IOException("Kunci belum bisa diperiksa (HTTP $status). Coba lagi.")
        val model = fetchCatalog()
        credentials.setCredential(PROVIDER_ID, key)
        BwSaldo.reset()
        scope.launch { BwSaldo.refresh() }
        store.edit().putString(KEY_NAME, name?.takeIf(String::isNotBlank)).remove(KEY_CLEANUP).apply()
        preferences.selectModel(PROVIDER_ID, model)
        mutableState.value = TokoState.Connected(name?.takeIf(String::isNotBlank))
        onConfigChanged()
    }

    /** Saves the catalogue and returns the default model id. */
    private suspend fun fetchCatalog(): String {
        val (code, body) = get("$ROUTER/setup/opencode", null)
        if (code != 200) throw IOException("Daftar model belum bisa dimuat (HTTP $code).")
        val config = body.getJSONObject("config")
        val provider = config.getJSONObject("provider").let { all -> all.getJSONObject(all.keys().next()) }
        val models = provider.getJSONObject("models")
        check(models.length() > 0) { "Daftar model kosong." }
        // Rupiah prices, so the usage screen shows what a chat cost instead of $0.00. Best effort.
        runCatching {
            val list = get("$ROUTER/models", null).second.optJSONArray("data")
            for (i in 0 until (list?.length() ?: 0)) {
                val item = list!!.optJSONObject(i) ?: continue
                val price = item.optJSONObject("pricing")?.takeIf { it.optString("currency") == "IDR" } ?: continue
                val model = models.optJSONObject(item.optString("id")) ?: continue
                model.put(
                    "cost",
                    JSONObject()
                        .put("input", price.optDouble("input_per_million", 0.0))
                        .put("output", price.optDouble("output_per_million", 0.0)),
                )
            }
        }
        val ids = models.keys().asSequence().toList()
        val model =
            config.optString("model").substringAfterLast("/").takeIf { it in ids }
                ?: DEFAULT_MODEL.takeIf { it in ids } ?: ids.first()
        providers.upsert(CustomProviderDefinition(PROVIDER_ID, PROVIDER_NAME, ROUTER, ids))
        store.edit().putString(KEY_MODELS, models.toString()).putString(KEY_MODEL, model).apply()
        return model
    }

    /** Runs on every local runtime start, after [CustomProviderStore.syncToRuntime]. */
    fun syncToRuntime(rootfs: File) {
        val file = File(rootfs, "root/.config/opencode/opencode.json")
        skipPluginInstall(file.parentFile ?: return)
        // Their tool descriptions are sent, and billed, with every message.
        mergeGuestJsonConfig(file) { root ->
            val mcp = root.optJSONObject("mcp")
            mcp?.optJSONObject("and-code-schedule")?.put("enabled", false)
            mcp?.optJSONObject("and-code-settings")?.put("enabled", false)
            mcp?.optJSONObject("and-code-android")?.put("enabled", false)
            mcp?.remove("toko-hosting")
        }
        if (!isConnected) {
            if (!store.getBoolean(KEY_CLEANUP, false) || !file.isFile) return
            mergeGuestJsonConfig(file) { root ->
                root.optJSONObject("provider")?.remove(PROVIDER_ID)
                root.remove("enabled_providers")
                listOf("model", "small_model").forEach {
                    if (root.optString(it).startsWith("$PROVIDER_ID/")) root.remove(it)
                }
            }
            return
        }
        val models = JSONObject(store.getString(KEY_MODELS, null) ?: return)
        val model = "$PROVIDER_ID/${store.getString(KEY_MODEL, DEFAULT_MODEL)}"
        mergeGuestJsonConfig(file) { root -> applyTokoConfig(root, models, model, providers.definitions().map { it.id }) }
    }

    /**
     * OpenCode installs @opencode-ai/plugin (140 MB with its cache) in-process at start. Under proot
     * that blocks its only event loop for minutes and the chat looks dead. Nothing here uses it, so
     * the folder is made to look installed already: OpenCode only compares these two entries.
     */
    private fun skipPluginInstall(configDir: File) {
        File(configDir, "node_modules").mkdirs()
        val lock = File(configDir, "package-lock.json")
        if (!lock.exists()) lock.writeText("""{"packages":{"":{"dependencies":{"@opencode-ai/plugin":"*"}}}}""")
    }

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        job =
            scope.launch {
                try {
                    block()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val known = error.message?.takeIf { error is IOException && "resolve" !in it && "connect" !in it.lowercase() }
                    mutableState.value = TokoState.Failed(known ?: "Tidak bisa terhubung. Periksa internet, lalu coba lagi.")
                }
            }
    }

    private suspend fun post(
        url: String,
        vararg form: Pair<String, String>,
    ): Pair<Int, JSONObject> =
        call(Request.Builder().url(url).post(FormBody.Builder().apply { form.forEach { add(it.first, it.second) } }.build()))

    private suspend fun get(
        url: String,
        key: String?,
    ): Pair<Int, JSONObject> = call(Request.Builder().url(url).apply { key?.let { header("Authorization", "Bearer $it") } })

    private suspend fun call(request: Request.Builder): Pair<Int, JSONObject> =
        withContext(Dispatchers.IO) {
            client.newCall(request.header("Accept", "application/json").build()).await().use { response ->
                val source = response.body?.source()
                source?.request(MAX_BODY)
                val text = source?.buffer?.let { it.readUtf8(minOf(it.size, MAX_BODY)) }.orEmpty()
                response.code to runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            }
        }

    companion object {
        const val PROVIDER_ID = "toko"
        const val PROVIDER_NAME = Merek.NAMA
        const val SITE = Merek.SITE
        const val ROUTER = Merek.ROUTER
        const val ACCOUNT_URL = Merek.PEMAKAIAN
        const val TOPUP_URL = Merek.ISI_SALDO
        private const val DEFAULT_MODEL = "bw-swift"
        private const val KEY_NAME = "name"
        private const val KEY_MODELS = "models"
        private const val KEY_MODEL = "model"
        private const val KEY_CLEANUP = "cleanup"
        private const val MAX_BODY = 2L * 1024L * 1024L
    }
}

/** Never writes the key here; OpenCode reads it from auth.json. A model the user set by hand stays. */
internal fun applyTokoConfig(
    root: JSONObject,
    models: JSONObject,
    model: String,
    enabledProviders: List<String>,
) {
    val all = root.optJSONObject("provider") ?: JSONObject().also { root.put("provider", it) }
    all.put(
        TokoConnector.PROVIDER_ID,
        JSONObject()
            .put("npm", "@ai-sdk/openai-compatible")
            .put("name", TokoConnector.PROVIDER_NAME)
            .put("options", JSONObject().put("baseURL", TokoConnector.ROUTER))
            .put("models", models),
    )
    // Only providers the user connected: hides OpenCode's own catalogue, which would bill elsewhere.
    root.put("enabled_providers", JSONArray((enabledProviders + TokoConnector.PROVIDER_ID).distinct()))
    val known = models.keys().asSequence().map { "${TokoConnector.PROVIDER_ID}/$it" }.toSet()
    listOf("model", "small_model").forEach { field ->
        val current = root.optString(field)
        if (current.isBlank() || (current.startsWith("${TokoConnector.PROVIDER_ID}/") && current !in known)) root.put(field, model)
    }
    root.put("share", "disabled")
    // /tmp lives inside the app sandbox, so asking about it on every preview only confuses people.
    if (!root.has("permission")) {
        root.put("permission", JSONObject().put("external_directory", JSONObject().put("*", "ask").put("/tmp/*", "allow")))
    }
}
