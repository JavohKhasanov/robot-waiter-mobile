package uz.robotwaiter.screen

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import android.os.SystemClock
import android.webkit.WebSettings
import android.webkit.WebView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL

/** Facts about the device that decide whether the web app can run on it. */
object Diagnostics {
    /**
     * The oldest Chromium the web app renders correctly on: Tailwind 4
     * needs 111 (color-mix, @property, cascade layers).
     */
    const val MIN_CHROME = 111

    class Item(val label: String, val value: String, val warn: Boolean = false)

    fun collect(context: Context, address: ScreenAddress?): List<Item> {
        val r = context.resources
        val app = context.packageManager.getPackageInfo(context.packageName, 0)
        val web = webViewPackage(context)
        val engine = runCatching { chromeMajor(WebSettings.getDefaultUserAgent(context)) }.getOrNull()
        val m = r.displayMetrics
        return listOf(
            Item(r.getString(R.string.diag_page), address?.toString() ?: r.getString(R.string.not_set), address == null),
            Item(r.getString(R.string.diag_app), "${app.versionName} (${versionCode(app)})"),
            Item(r.getString(R.string.diag_android), "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
            Item(r.getString(R.string.diag_device), "${Build.MANUFACTURER} ${Build.MODEL}"),
            Item(r.getString(R.string.diag_webview), web?.let { "${it.packageName} ${it.versionName}" } ?: r.getString(R.string.unknown)),
            when {
                engine == null -> Item(r.getString(R.string.diag_engine), r.getString(R.string.unknown), true)
                engine < MIN_CHROME -> Item(r.getString(R.string.diag_engine), r.getString(R.string.engine_old, engine, MIN_CHROME), true)
                else -> Item(r.getString(R.string.diag_engine), r.getString(R.string.engine_ok, engine))
            },
            Item(
                r.getString(R.string.diag_screen),
                "${m.widthPixels}×${m.heightPixels} px · ${(m.widthPixels / m.density).toInt()}×${(m.heightPixels / m.density).toInt()} dp · ${m.densityDpi} dpi",
            ),
            Item(r.getString(R.string.diag_network), ipv4().joinToString().ifEmpty { r.getString(R.string.unknown) }),
        )
    }

    fun chromeMajor(userAgent: String): Int? = Regex("""Chrome/(\d+)""").find(userAgent)?.groupValues?.get(1)?.toIntOrNull()

    private fun webViewPackage(context: Context): PackageInfo? {
        if (Build.VERSION.SDK_INT >= 26) return WebView.getCurrentWebViewPackage()
        for (p in listOf("com.google.android.webview", "com.android.webview", "com.android.chrome")) {
            runCatching { return context.packageManager.getPackageInfo(p, 0) }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun versionCode(p: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    private fun ipv4(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().map { "${it.hostAddress} (${ni.name})" } }
    }.getOrDefault(emptyList())

    sealed interface Probe {
        /** The server answered; [status] and [db] come from /api/health. */
        class Answered(val code: Int, val millis: Long, val status: String, val db: String) : Probe
        class Failed(val reason: String) : Probe
    }

    /** Asks the server's health endpoint. Blocks; call off the main thread. */
    fun probe(address: ScreenAddress): Probe {
        val started = SystemClock.elapsedRealtime()
        var c: HttpURLConnection? = null
        return try {
            c = URL(address.health).openConnection() as HttpURLConnection
            c.connectTimeout = 3_000
            c.readTimeout = 3_000
            c.useCaches = false
            val code = c.responseCode
            val body = (if (code >= 400) c.errorStream else c.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            Probe.Answered(code, SystemClock.elapsedRealtime() - started, json?.optString("status").orEmpty(), json?.optString("db").orEmpty())
        } catch (e: Exception) {
            Probe.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            c?.disconnect()
        }
    }
}
