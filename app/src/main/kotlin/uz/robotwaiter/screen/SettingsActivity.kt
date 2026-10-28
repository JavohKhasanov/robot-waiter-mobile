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

/** Set up by a technician: the server address, the home role, and what the device is. */
class SettingsActivity : Activity() {
    private lateinit var shell: Shell
    private lateinit var addressField: EditText
    private lateinit var probeText: TextView
    private lateinit var diagnostics: LinearLayout

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shell = Shell(this)
        setContentView(R.layout.activity_settings)
        addressField = findViewById(R.id.address)
        probeText = findViewById(R.id.probe)
        diagnostics = findViewById(R.id.diagnostics)

        if (savedInstanceState == null) addressField.setText(shell.address?.toString().orEmpty())
        addressField.setOnEditorActionListener { _, action, _ ->
            (action == EditorInfo.IME_ACTION_GO).also { if (it) save() }
        }
        findViewById<Button>(R.id.check).setOnClickListener { check() }
        findViewById<Button>(R.id.save).setOnClickListener { save() }
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<CompoundButton>(R.id.home).apply {
            isChecked = shell.isHome
            setOnCheckedChangeListener { _, on -> shell.isHome = on }
        }
    }

    override fun onResume() {
        super.onResume()
        showDiagnostics()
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
