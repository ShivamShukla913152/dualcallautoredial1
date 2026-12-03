package com.shivaminfo.dualcallredial

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText

class MainActivity : AppCompatActivity() {

    private lateinit var numberFields: List<TextInputEditText>
    private lateinit var etWaitSeconds: TextInputEditText
    private lateinit var seekWaitTime: SeekBar
    private lateinit var switchAutoRedial: SwitchMaterial
    private lateinit var tvStatusLine: TextView
    private lateinit var tvCycleInfo: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra("status") ?: return
            val cycle = intent.getIntExtra("cycle", 0)
            tvStatusLine.text = status
            tvCycleInfo.text = "Auto-redial enabled on disconnect • Cycle #$cycle"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        numberFields = listOf(
            findViewById(R.id.etNumber1),
            findViewById(R.id.etNumber2),
            findViewById(R.id.etNumber3),
            findViewById(R.id.etNumber4),
            findViewById(R.id.etNumber5),
            findViewById(R.id.etNumber6)
        )
        etWaitSeconds = findViewById(R.id.etWaitSeconds)
        seekWaitTime = findViewById(R.id.seekWaitTime)
        switchAutoRedial = findViewById(R.id.switchAutoRedial)
        tvStatusLine = findViewById(R.id.tvStatusLine)
        tvCycleInfo = findViewById(R.id.tvCycleInfo)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)

        setupWaitControls()
        requestNeededPermissions()

        btnStart.setOnClickListener { startRedialCycle() }
        btnStop.setOnClickListener { stopRedialCycle() }
    }

    private fun setupWaitControls() {
        seekWaitTime.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val sec = (progress + 1).coerceIn(1, 1000)
                    etWaitSeconds.setText(sec.toString())
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        etWaitSeconds.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val valInt = s?.toString()?.toIntOrNull() ?: return
                if (valInt in 1..1000) {
                    seekWaitTime.progress = valInt - 1
                }
            }
        })
    }

    private fun startRedialCycle() {
        if (!hasCallPermissions()) {
            requestNeededPermissions()
            Toast.makeText(this, "Please grant Phone permissions first", Toast.LENGTH_SHORT).show()
            return
        }

        val numbers = numberFields.mapNotNull {
            it.text?.toString()?.trim()?.takeIf { num -> num.isNotEmpty() }
        }
        if (numbers.isEmpty()) {
            Toast.makeText(this, "Enter at least 1 phone number", Toast.LENGTH_SHORT).show()
            return
        }

        val waitSec = etWaitSeconds.text?.toString()?.toIntOrNull()?.coerceIn(1, 1000) ?: 10
        etWaitSeconds.setText(waitSec.toString())

        val intent = Intent(this, RedialForegroundService::class.java).apply {
            action = RedialForegroundService.ACTION_START
            putStringArrayListExtra("numbers", ArrayList(numbers))
            putExtra("waitSeconds", waitSec)
            putExtra("autoRedial", switchAutoRedial.isChecked)
        }
        ContextCompat.startForegroundService(this, intent)
        tvStatusLine.text = "Starting sequential GSM dialing (${waitSec}s wait)..."
    }

    private fun stopRedialCycle() {
        val intent = Intent(this, RedialForegroundService::class.java).apply {
            action = RedialForegroundService.ACTION_STOP
        }
        startService(intent)
        tvStatusLine.text = "Status: Stopped by user"
    }

    private fun hasCallPermissions(): Boolean {
        val callGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val stateGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        return callGranted && stateGranted
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_CALL_LOG
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(RedialForegroundService.BROADCAST_STATUS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(statusReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(statusReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(statusReceiver)
    }
}
