package com.shivaminfo.dualcallredial

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat

class RedialForegroundService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START_REDIAL"
        const val ACTION_STOP = "ACTION_STOP_REDIAL"
        const val BROADCAST_STATUS = "com.shivaminfo.dualcallredial.STATUS"
        private const val CHANNEL_ID = "dual_call_redial_channel"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var numbers: List<String> = emptyList()
    private var waitSeconds: Int = 10
    private var autoRedial: Boolean = true
    private var currentIndex = 0
    private var cycleCount = 0
    private var telephonyManager: TelephonyManager? = null

    @Suppress("DEPRECATION")
    private val phoneListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            if (!isRunning || !autoRedial) return
            if (state == TelephonyManager.CALL_STATE_IDLE) {
                handler.postDelayed({
                    if (isRunning) dialNextNumber()
                }, 1500L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                numbers = intent.getStringArrayListExtra("numbers") ?: emptyList()
                waitSeconds = intent.getIntExtra("waitSeconds", 10).coerceIn(1, 1000)
                autoRedial = intent.getBooleanExtra("autoRedial", true)
                if (numbers.isNotEmpty()) {
                    isRunning = true
                    currentIndex = 0
                    cycleCount = 1
                    startForeground(1, createNotification("Running DualCall Auto Redial"))
                    registerPhoneListener()
                    runSequentialPair()
                }
            }
            ACTION_STOP -> {
                stopCycle()
            }
        }
        return START_NOT_STICKY
    }

    private fun runSequentialPair() {
        if (!isRunning || numbers.isEmpty()) return
        dialCurrentNumber()
        handler.postDelayed({
            if (isRunning && numbers.size > 1) {
                dialNextNumber()
            }
        }, waitSeconds * 1000L)
    }

    private fun dialNextNumber() {
        if (!isRunning || numbers.isEmpty()) return
        currentIndex = (currentIndex + 1) % numbers.size
        if (currentIndex == 0) cycleCount++
        dialCurrentNumber()
    }

    private fun dialCurrentNumber() {
        val number = numbers[currentIndex]
        broadcastStatus("Dialing Slot #${currentIndex + 1}: $number (Wait: ${waitSeconds}s)")
        val callIntent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse("tel:${Uri.encode(number)}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(callIntent)
        } catch (e: Exception) {
            broadcastStatus("Call failed: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun registerPhoneListener() {
        telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE)
    }

    @Suppress("DEPRECATION")
    private fun stopCycle() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        telephonyManager?.listen(phoneListener, PhoneStateListener.LISTEN_NONE)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun broadcastStatus(msg: String) {
        sendBroadcast(Intent(BROADCAST_STATUS).apply {
            putExtra("status", msg)
            putExtra("cycle", cycleCount)
        })
    }

    private fun createNotification(text: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Auto Redial Service", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("DualCall Auto Redial")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacksAndMessages(null)
    }
}
