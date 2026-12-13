package app.xui.manager

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Server(val id: String = UUID.randomUUID().toString(), val name: String = "", val url: String = "", val token: String = "", val country: String = "")

data class Status(val cpu: Int?, val ram: Int?, val disk: Int?, val xray: String?, val version: String?, val sent: Long?, val recv: Long?, val ip: String?, val up: Long? = null, val down: Long? = null)

fun parseStatus(body: String): Status {
    val root = JSONObject(body)
    require(root.getBoolean("success"))
    val o = root.getJSONObject("obj")
    val na = o.optJSONArray("unavailableMetrics")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
    fun pct(k: String) = o.optJSONObject(k)?.takeIf { k !in na && it.optLong("total") > 0 }
        ?.let { (it.getLong("current") * 100 / it.getLong("total")).toInt() }
    fun text(obj: String, k: String) = o.optJSONObject(obj)?.optString(k)?.takeIf { it.isNotBlank() && it != "N/A" }
    val net = o.optJSONObject("netTraffic")?.takeIf { "netTraffic" !in na }
    return Status(
        if (o.has("cpu") && "cpu" !in na) o.getDouble("cpu").toInt() else null,
        pct("mem"), pct("disk"), text("xray", "state"),
        o.optString("panelVersion").ifBlank { null },
        net?.optLong("sent"), net?.optLong("recv"), text("publicIP", "ipv4"),
        o.optJSONObject("netIO")?.takeIf { "netUp" !in na }?.optLong("up"),
        o.optJSONObject("netIO")?.takeIf { "netDown" !in na }?.optLong("down")
    )
}

private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).followRedirects(false).build()

class AuthException : Exception()

suspend fun fetchStatus(s: Server): Status = withContext(Dispatchers.IO) {
    val req = Request.Builder().url(s.url.trimEnd('/') + "/panel/api/server/status")
        .header("Authorization", "Bearer " + s.token).build()
    http.newCall(req).execute().use {
        if (it.code in listOf(401, 403, 404)) throw AuthException()
        parseStatus(it.body!!.string())
    }
}

private val countries = mutableMapOf<String, String>()
suspend fun countryOf(ip: String): String? = countries[ip] ?: withContext(Dispatchers.IO) {
    runCatching {
        http.newCall(Request.Builder().url("https://api.country.is/$ip").build()).execute().use {
            JSONObject(it.body!!.string()).getString("country")
        }
    }.getOrNull()?.also { countries[ip] = it }
}

// Panel may not report its public IP; fall back to the address of the panel host.
suspend fun countryFor(s: Server, ip: String?): String? {
    val target = ip ?: withContext(Dispatchers.IO) {
        runCatching { java.net.InetAddress.getByName(java.net.URI(s.url).host).hostAddress }.getOrNull()
    }
    return target?.let { countryOf(it) }
}

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("servers", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("xui", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("xui", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun load(): List<Server> = runCatching {
        val (iv, data) = prefs.getString("d", null)!!.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        val a = JSONArray(String(c.doFinal(data)))
        List(a.length()) { i -> a.getJSONObject(i).run { Server(getString("id"), getString("name"), getString("url"), getString("token"), getString("country")) } }
    }.getOrDefault(emptyList())

    fun save(list: List<Server>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("token", it.token).put("country", it.country)) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val enc = c.doFinal(a.toString().toByteArray())
        prefs.edit().putString("d", Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }
}
