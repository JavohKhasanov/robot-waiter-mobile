package uz.robotwaiter.screen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a reboot the link comes back even before anyone opens the screen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) LinkService.start(context)
    }
}
