package uz.robotwaiter.screen

import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Trades the code from the admin panel for the robot link's key. Blocks. */
object Pairing {
    sealed interface Result {
        class Paired(val key: String) : Result
        /** Wrong, used or expired code. */
        data object Wrong : Result
        /** Too many wrong codes from this address. */
        data object Busy : Result
        class Failed(val reason: String) : Result
    }

    fun pair(address: ScreenAddress, code: String): Result {
        var c: HttpURLConnection? = null
        return try {
            c = URL(address.pair).openConnection() as HttpURLConnection
            c.connectTimeout = 5_000
            c.readTimeout = 10_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("code", code).put("name", "${Build.MANUFACTURER} ${Build.MODEL}")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = c.responseCode
            val text = (if (status >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            when (status) {
                201 -> Result.Paired(JSONObject(text).getString("key"))
                400 -> Result.Wrong
                429 -> Result.Busy
                else -> Result.Failed("HTTP $status")
            }
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            c?.disconnect()
        }
    }

    /** Asks the robot's own API who it is: "model, axbot version". Blocks. */
    fun robotInfo(api: String): kotlin.Result<String> = runCatching {
        val c = URL("$api/device/info/brief").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 3_000
            c.readTimeout = 3_000
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            "${j.optJSONObject("device")?.optString("model").orEmpty()}, axbot ${j.optString("axbot_version")}"
        } finally {
            c.disconnect()
        }
    }
}
