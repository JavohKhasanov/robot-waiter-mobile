package uz.robotwaiter.screen

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/** Set up by a technician: the server address, the robot link, the home role, and what the device is. */
class SettingsActivity : Activity() {
    private lateinit var shell: Shell
    private lateinit var addressField: EditText
    private lateinit var probeText: TextView
    private lateinit var diagnostics: LinearLayout
    private lateinit var linkStatus: TextView
    private lateinit var linkCode: EditText
    private lateinit var linkResult: TextView
    private lateinit var robotApiField: EditText
    private lateinit var robotApiResult: TextView
    private val onLink: () -> Unit = { showLinkStatus() }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shell = Shell(this)
        setContentView(R.layout.activity_settings)
        addressField = findViewById(R.id.address)
        probeText = findViewById(R.id.probe)
        diagnostics = findViewById(R.id.diagnostics)
        linkStatus = findViewById(R.id.link_status)
        linkCode = findViewById(R.id.link_code)
        linkResult = findViewById(R.id.link_result)
        robotApiField = findViewById(R.id.robot_api)
        robotApiResult = findViewById(R.id.robot_api_result)

        if (savedInstanceState == null) {
            addressField.setText(shell.address?.toString().orEmpty())
            robotApiField.setText(shell.robotApi.removePrefix("http://"))
        }
        addressField.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_GO).also { if (it) save() }
        }
        findViewById<Button>(R.id.check).setOnClickListener { check() }
        findViewById<Button>(R.id.save).setOnClickListener { save() }
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.link_pair).setOnClickListener { pairLink() }
        findViewById<Button>(R.id.link_unpair).setOnClickListener { unpairLink() }
        findViewById<Button>(R.id.robot_api_check).setOnClickListener { checkRobot() }
        findViewById<CompoundButton>(R.id.home).apply {
            isChecked = shell.isHome
            setOnCheckedChangeListener { _, on -> shell.isHome = on }
        }
    }

    override fun onResume() {
        super.onResume()
        LinkState.listen(onLink)
        showLinkStatus()
        showDiagnostics()
    }

    override fun onPause() {
        LinkState.unlisten(onLink)
        super.onPause()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun parsed(): ScreenAddress? {
        val a = ScreenAddress.parse(addressField.text.toString())
        if (a == null) addressField.error = getString(R.string.address_invalid)
        return a
    }

    private fun save() {
        val a = parsed() ?: return
        shell.address = a
        finish()
    }

    private fun check() {
        val a = parsed() ?: return
        probeText.setText(R.string.checking)
        io.execute {
            val text = when (val p = Diagnostics.probe(a)) {
                is Diagnostics.Probe.Answered ->
                    if (p.code == 200) getString(R.string.probe_ok, p.millis, p.db.ifEmpty { "?" })
                    else getString(R.string.probe_http, p.code, p.millis, p.db.ifEmpty { "?" })
                is Diagnostics.Probe.Failed -> getString(R.string.probe_failed, p.reason)
            }
            main.post { if (!isDestroyed) probeText.text = text }
        }
    }

    private fun pairLink() {
        if (addressField.text.isBlank()) {
            linkResult.setText(R.string.link_needs_address)
            return
        }
        val a = parsed() ?: return
        val code = linkCode.text.toString().trim()
        if (code.isEmpty()) return
        linkResult.setText(R.string.checking)
        io.execute {
            val r = Pairing.pair(a, code)
            main.post {
                if (isDestroyed) return@post
                when (r) {
                    is Pairing.Result.Paired -> {
                        shell.address = a
                        shell.linkKey = r.key
                        LinkService.start(this)
                        linkCode.text.clear()
                        linkResult.setText(R.string.link_paired)
                    }
                    Pairing.Result.Wrong -> linkResult.setText(R.string.link_pair_wrong)
                    Pairing.Result.Busy -> linkResult.setText(R.string.link_pair_busy)
                    is Pairing.Result.Failed -> linkResult.text = getString(R.string.link_pair_failed, r.reason)
                }
                showLinkStatus()
            }
        }
    }

    private fun unpairLink() {
        shell.linkKey = null
        LinkService.stop(this)
        linkResult.text = ""
        showLinkStatus()
    }

    private fun checkRobot() {
        val api = RobotApi.normalize(robotApiField.text.toString())
        if (api == null) {
            robotApiField.error = getString(R.string.robot_api_invalid)
            return
        }
        shell.robotApi = api
        LinkService.start(this) // a running link picks up the new address
        robotApiResult.setText(R.string.checking)
        io.execute {
            val r = Pairing.robotInfo(api)
            main.post {
                if (isDestroyed) return@post
                robotApiResult.text = r.fold(
                    { getString(R.string.robot_api_ok, it) },
                    { getString(R.string.robot_api_failed, it.message ?: it.javaClass.simpleName) },
                )
            }
        }
    }

    private fun showLinkStatus() {
        linkStatus.text = when (LinkState.phase) {
            LinkState.Phase.CONNECTED -> getString(R.string.link_status_connected, LinkState.calls.toInt())
            LinkState.Phase.CONNECTING -> getString(R.string.link_status_connecting)
            LinkState.Phase.REFUSED -> getString(R.string.link_status_refused)
            LinkState.Phase.OFF -> getString(if (shell.linkKey == null) R.string.link_status_off else R.string.link_status_connecting)
        }
        linkStatus.setTextColor(getColor(if (LinkState.phase == LinkState.Phase.REFUSED) R.color.warn else R.color.on_surface))
    }

    private fun showDiagnostics() {
        diagnostics.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (item in Diagnostics.collect(this, shell.address)) {
            val row = inflater.inflate(R.layout.diagnostic_row, diagnostics, false)
            row.findViewById<TextView>(R.id.label).text = item.label
            row.findViewById<TextView>(R.id.value).apply {
                text = item.value
                if (item.warn) setTextColor(getColor(R.color.warn))
            }
            diagnostics.addView(row)
        }
    }
}
