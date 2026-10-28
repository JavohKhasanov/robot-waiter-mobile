package uz.robotwaiter.screen

import android.os.Build
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The robot link (backend: internal/robotlink). This app dials out to the
 * server and runs, against the robot's own API, the calls the server's LAN
 * driver would make, so the server needs no way into the restaurant.
 *
 * Frames are JSON: the app says hello, the server sends {id, op: "http" |
 * "topics", …}, the app answers {id, status, body} or {id, topics} or
 * {id, error}. Anything outside [RobotApi]'s list is refused.
 */
class LinkClient(
    private val linkUrl: String,
    private val key: String,
    private val robotApi: String,
    private val appVersion: String,
    /** The connection ended; refused means the key no longer works. */
    private val onClosed: (refused: Boolean) -> Unit,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    private val work: ExecutorService = Executors.newFixedThreadPool(4)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false

    fun start() {
        LinkState.set(LinkState.Phase.CONNECTING, linkUrl)
        val req = Request.Builder().url(linkUrl).header("X-Device-Key", key).build()
        socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                ws.send(
                    JSONObject()
                        .put("op", "hello")
                        .put("app", appVersion)
                        .put("device", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
                        .put("api", robotApi)
                        .toString(),
                )
                LinkState.set(LinkState.Phase.CONNECTED, linkUrl)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                val req = runCatching { JSONObject(text) }.getOrNull() ?: return
                work.execute { reply(ws, req) }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
                finish(false, reason)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                val refused = response?.code == 401
                finish(refused, response?.let { "HTTP ${it.code}" } ?: (t.message ?: t.javaClass.simpleName))
            }
        })
    }

    fun stop() {
        closed = true
        socket?.close(1000, "app stopped")
        work.shutdownNow()
        http.dispatcher.executorService.shutdown()
    }

    private fun finish(refused: Boolean, detail: String) {
        if (closed) return
        closed = true
        work.shutdownNow()
        Log.i(TAG, "link closed: $detail")
        LinkState.set(if (refused) LinkState.Phase.REFUSED else LinkState.Phase.CONNECTING, detail)
        onClosed(refused)
    }

    private fun reply(ws: WebSocket, req: JSONObject) {
        val out = JSONObject().put("id", req.optLong("id"))
        try {
            when (req.optString("op")) {
                "http" -> callRobot(req, out)
                "topics" -> readTopics(req, out)
                else -> out.put("error", "unknown op")
            }
        } catch (e: Exception) {
            out.put("error", e.message ?: e.javaClass.simpleName)
        }
        LinkState.countCall()
        if (!ws.send(out.toString())) Log.w(TAG, "reply too large or link closing")
    }

    private fun callRobot(req: JSONObject, out: JSONObject) {
        val method = req.optString("method")
        val path = req.optString("path")
        if (!RobotApi.allows(method, path)) {
            Log.w(TAG, "refused $method $path")
            out.put("status", 403).put("body", "refused by the robot's app")
            return
        }
        val body = req.opt("body")?.takeIf { it != JSONObject.NULL }?.toString()?.toRequestBody(JSON)
        val call = Request.Builder().url(robotApi + path).method(method, body).build()
        http.newCall(call).execute().use { r ->
            out.put("status", r.code).put("body", r.body?.string().orEmpty())
        }
    }

    /** Subscribes on the robot's topic socket and collects one message of each topic. */
    private fun readTopics(req: JSONObject, out: JSONObject) {
        val names = req.optJSONArray("topics") ?: return
        val wanted = (0 until names.length()).map { names.getString(it) }.filter(RobotApi::allowsTopic).toSet()
        val wait = req.optLong("wait_ms", 3_000).coerceIn(100, 15_000)
        val got = JSONObject()
        val done = CountDownLatch(1)
        var error: String? = null
        val local = http.newWebSocket(
            Request.Builder().url("ws" + robotApi.removePrefix("http") + "/ws/v2/topics").build(),
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    ws.send(JSONObject().put("enable_topic", org.json.JSONArray(wanted.toList())).toString())
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    val m = runCatching { JSONObject(text) }.getOrNull() ?: return
                    val t = m.optString("topic")
                    synchronized(got) {
                        if (t in wanted && !got.has(t)) got.put(t, m)
                        if (got.length() == wanted.size) done.countDown()
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    error = t.message ?: t.javaClass.simpleName
                    done.countDown()
                }
            },
        )
        done.await(wait, TimeUnit.MILLISECONDS)
        local.cancel()
        synchronized(got) {
            if (got.length() == 0 && error != null) out.put("error", error) else out.put("topics", got)
        }
    }

    private companion object {
        const val TAG = "RobotLink"
        val JSON = "application/json".toMediaType()
    }
}
