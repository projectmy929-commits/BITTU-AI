
package com.bittu.ai

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast

class FloatingBubbleService : Service() {

    companion object {
        const val ACTION_TALK_START = "com.bittu.ai.TALK_START"
        const val ACTION_TALK_END = "com.bittu.ai.TALK_END"
    }

    private lateinit var windowManager: WindowManager
    private lateinit var ghost: GhostView
    private lateinit var params: WindowManager.LayoutParams

    private var receiverRegistered = false

    private val handler = Handler(Looper.getMainLooper())
    private var initialX = 0
    private var initialY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var moved = false

    private val talkReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_TALK_START -> ghost.setTalking(true)
                ACTION_TALK_END -> ghost.setTalking(false)
            }
        }
    }

    private val blinkTask = object : Runnable {
        override fun run() {
            if (::ghost.isInitialized) ghost.blinkOnce()
            handler.postDelayed(this, 2800)
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "BITTU ko Display over other apps permission dein.",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
            return
        }

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ghost = GhostView(this)

        val filter = IntentFilter().apply {
            addAction(ACTION_TALK_START)
            addAction(ACTION_TALK_END)
        }

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                talkReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(talkReceiver, filter)
        }
        receiverRegistered = true

        val windowType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

        params = WindowManager.LayoutParams(
            100,
            100,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 250
        }

        ghost.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY

                    if (kotlin.math.abs(dx) > 8 ||
                        kotlin.math.abs(dy) > 8) {
                        moved = true
                    }

                    if (moved) {
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        windowManager.updateViewLayout(ghost, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) openBittu()
                    true
                }

                else -> true
            }
        }

        windowManager.addView(ghost, params)
        handler.post(blinkTask)
    }

    private fun openBittu() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            try {
                val voiceIntent = Intent(this, VoiceAssistantService::class.java).apply {
                    action = VoiceAssistantService.ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(voiceIntent)
                } else {
                    startService(voiceIntent)
                }
                Toast.makeText(this, "BITTU listening. Stop notification se band karein.", Toast.LENGTH_SHORT).show()
                return
            } catch (_: Exception) {
                Toast.makeText(this, "Voice session start nahi hua. BITTU app khol raha hoon.", Toast.LENGTH_SHORT).show()
            }
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(MainActivity.EXTRA_START_LISTENING, true)
        }
        startActivity(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(blinkTask)

        if (receiverRegistered) {
            unregisterReceiver(talkReceiver)
            receiverRegistered = false
        }

        if (::ghost.isInitialized) {
            ghost.setTalking(false)
            if (ghost.parent != null) {
                windowManager.removeView(ghost)
            }
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
