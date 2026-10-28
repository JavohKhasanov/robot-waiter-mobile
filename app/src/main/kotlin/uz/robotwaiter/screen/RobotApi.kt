package uz.robotwaiter.screen

/**
 * The robot's own API (docs/03, section 6) as the link may use it: only the
 * calls the server's LAN driver makes. Whatever the server asks, the app
 * never installs packages, changes settings or drives by hand.
 */
object RobotApi {
    const val DEFAULT_ADDRESS = "http://127.0.0.1:8090"

    private val calls = listOf(
        "GET" to Regex("""/device/info/brief"""),
        "GET" to Regex("""/chassis/current-map"""),
        "GET" to Regex("""/maps/\d+"""),
        "GET" to Regex("""/chassis/moves"""),
        "GET" to Regex("""/chassis/moves/\d+"""),
        "POST" to Regex("""/chassis/moves"""),
        "PATCH" to Regex("""/chassis/moves/current"""),
    )
    private val topic = Regex("""/[a-z0-9_]+(/[a-z0-9_]+)*""")

    fun allows(method: String, path: String): Boolean = calls.any { (m, p) -> m == method && p.matches(path) }

    /** Topics are read-only telemetry; any well-formed name may be read. */
    fun allowsTopic(name: String): Boolean = topic.matches(name)

    /** "127.0.0.1:8090" or a full URL, without a trailing slash; null if unusable. */
    fun normalize(input: String?): String? {
        var s = input?.trim().orEmpty().trimEnd('/')
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "http://$s"
        val u = runCatching { java.net.URI(s) }.getOrNull() ?: return null
        if (u.scheme != "http" || u.host.isNullOrEmpty() || !u.rawPath.isNullOrEmpty()) return null
        return "http://${u.rawAuthority}"
    }
}
