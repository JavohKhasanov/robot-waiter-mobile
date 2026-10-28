package uz.robotwaiter.screen

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** What the technician sets on the device: the server address and the home role. */
class Shell(private val context: Context) {
    private val prefs = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    var address: ScreenAddress?
        get() = ScreenAddress.parse(prefs.getString(KEY_ADDRESS, null))
        set(v) {
            prefs.edit().putString(KEY_ADDRESS, v?.toString()).apply()
        }

    /** Whether the screen is the launcher, so it comes back after a reboot. */
    var isHome: Boolean
        get() = context.packageManager.getComponentEnabledSetting(home) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        set(on) {
            val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            context.packageManager.setComponentEnabledSetting(home, state, PackageManager.DONT_KILL_APP)
        }

    // The activity-alias in the manifest.
    private val home get() = ComponentName(context, ScreenActivity::class.java.name.substringBeforeLast('.') + ".HomeScreen")

    private companion object {
        const val KEY_ADDRESS = "address"
    }
}
