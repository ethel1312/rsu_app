package com.example.rsu_app_movile

import android.content.Context
import android.content.pm.ApplicationInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

fun body(vararg fields: Pair<String, Any>): JSONObject = JSONObject().apply { fields.forEach { put(it.first,it.second) } }
fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
class ApiFailure(val status: Int, message: String) : IOException(message)

class MobileApi(context: Context) {
    val prefs = context.getSharedPreferences("rsu_mobile", Context.MODE_PRIVATE)
    private val debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val defaultServer = "https://rsuproject-production.up.railway.app"

    init {
        if (!prefs.getBoolean("railwayDefaultApplied", false) && prefs.getString("tracking", null).isNullOrEmpty()) {
            val changes = prefs.edit()
            if (prefs.getString("server", null) == "http://10.0.2.2:8000") {
                // A session issued by the emulator server belongs to that server only.
                changes.remove("server").remove("token").remove("identity").remove("name").remove("dni")
            }
            changes.putBoolean("railwayDefaultApplied", true).apply()
        }
    }
    val server get() = prefs.getString("server",defaultServer).orEmpty()

    fun setServer(address: String) {
        val url = URL(address.trim().trimEnd('/'))
        require(url.host.isNotBlank() && url.userInfo == null && url.query == null && url.ref == null && url.path.isNullOrEmpty()) { "Ingresa solo el dominio del servidor." }
        require(url.protocol == "https" || (debug && url.protocol == "http" && url.host in listOf("localhost","127.0.0.1","10.0.2.2"))) { "El servidor debe usar HTTPS." }
        prefs.edit().putString("server",url.toString()).apply()
    }

    // Called on Dispatchers.IO. Each action has an explicit method and no automatic redirect.
    fun call(path: String, data: JSONObject? = null): JSONObject {
        val connection = URL(server + "/api/mobile/" + path).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept","application/json")
            prefs.getString("token",null)?.let { connection.setRequestProperty("Authorization","Bearer " + it) }
            if (data != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use { it.write(data.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (status !in 200..299) {
                val errors = parsed?.optJSONObject("errors")
                val first = errors?.keys()?.asSequence()?.firstOrNull()?.let { errors.optJSONArray(it)?.optString(0) }
                throw ApiFailure(status,first ?: parsed?.optString("message") ?: "El servidor respondió con el código " + status)
            }
            return parsed ?: throw IOException("La dirección configurada no devolvió datos de la API RSU.")
        } finally { connection.disconnect() }
    }
}
