package uz.robotwaiter.screen

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** The robot link as the settings screen shows it. Same process, so a plain object. */
object LinkState {
    enum class Phase { OFF, CONNECTING, CONNECTED, REFUSED }

    @Volatile var phase = Phase.OFF
        private set
    @Volatile var detail: String = ""
        private set
    @Volatile var since = 0L
        private set
    @Volatile var calls = 0L
        private set

    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableSetOf<() -> Unit>()

    fun set(p: Phase, d: String = "") {
        if (p != phase) since = SystemClock.elapsedRealtime()
        phase = p
        detail = d
        notifyListeners()
    }

    fun countCall() {
        calls++
        notifyListeners()
    }

    fun listen(l: () -> Unit) = synchronized(listeners) { listeners += l }

    fun unlisten(l: () -> Unit) = synchronized(listeners) { listeners -= l }

    private fun notifyListeners() {
        val ls = synchronized(listeners) { listeners.toList() }
        main.post { ls.forEach { it() } }
    }
}
