package uz.robotwaiter.screen

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Root of the screen. Five quick taps in the top-left corner open the
 * settings; the taps still reach the page underneath, so nothing on the
 * guest's side changes.
 */
class ShellLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    var onSecretTaps: (() -> Unit)? = null

    private val corner = CORNER_DP * resources.displayMetrics.density
    private val taps = ArrayDeque<Long>()

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x < corner && ev.y < corner) {
            taps.addLast(ev.eventTime)
            while (ev.eventTime - taps.first() > WINDOW_MS) taps.removeFirst()
            if (taps.size >= TAPS) {
                taps.clear()
                onSecretTaps?.invoke()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private companion object {
        const val CORNER_DP = 72
        const val TAPS = 5
        const val WINDOW_MS = 3_000L
    }
}
