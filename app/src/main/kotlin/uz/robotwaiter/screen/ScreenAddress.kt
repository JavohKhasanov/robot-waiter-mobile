package uz.robotwaiter.screen

import java.net.URI

/**
 * The page the screen opens and the part of the server it may navigate in.
 * Guests must not wander off to the kitchen board or the admin panel, so
 * every navigation outside [page]'s path on the same origin is refused.
 */
class ScreenAddress private constructor(val page: URI) {
    val origin: String = "${page.scheme}://${page.rawAuthority}"
    val health: String = "$origin/api/health"

    /** Where the robot's app trades a pairing code for its key. */
    val pair: String = "$origin/api/v1/robot-link/pair"

    /** The robot link's WebSocket. */
    val link: String = "${if (page.scheme.equals("https", ignoreCase = true)) "wss" else "ws"}://${page.rawAuthority}/api/v1/robot-link"
    private val root = page.rawPath

    fun allows(url: String): Boolean {
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        if (!u.scheme.equals(page.scheme, ignoreCase = true)) return false
        if (!u.host.equals(page.host, ignoreCase = true) || port(u) != port(page)) return false
        val path = u.rawPath.orEmpty()
        return path == root || path.startsWith("$root/")
    }

    override fun toString() = page.toString()
    override fun equals(other: Any?) = other is ScreenAddress && other.page == page
    override fun hashCode() = page.hashCode()

    companion object {
        const val DEFAULT_PATH = "/guest"

        /**
         * Accepts what a technician types: "192.168.1.20:8080" as well as a
         * full URL. A bare address opens the guest app. Without a scheme, an
         * IP, localhost or *.local is a LAN server on plain HTTP, and a
         * domain name sits behind TLS.
         */
        fun parse(input: String?): ScreenAddress? {
            var s = input?.trim().orEmpty()
            if (s.isEmpty()) return null
            if (!s.contains("://")) s = (if (onLan(s)) "http://" else "https://") + s
            val u = runCatching { URI(s) }.getOrNull() ?: return null
            val scheme = u.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            if (u.host.isNullOrEmpty()) return null
            val path = u.rawPath.orEmpty().trimEnd('/').ifEmpty { DEFAULT_PATH }
            val query = u.rawQuery?.let { "?$it" }.orEmpty()
            return runCatching { ScreenAddress(URI("$scheme://${u.rawAuthority}$path$query")) }.getOrNull()
        }

        private fun onLan(bare: String): Boolean {
            val hostPort = bare.substringBefore('/').substringBefore('?')
            if (hostPort.startsWith("[")) return true // IPv6 literal
            val host = hostPort.substringBefore(':').lowercase()
            return host == "localhost" || host.endsWith(".local") || Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(host)
        }

        private fun port(u: URI) = when {
            u.port != -1 -> u.port
            u.scheme.equals("https", ignoreCase = true) -> 443
            else -> 80
        }
    }
}
