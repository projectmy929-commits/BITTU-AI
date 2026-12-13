
package com.bittu.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var status: TextView
    private lateinit var tts: TextToSpeech
    private var speechRecognizer: SpeechRecognizer? = null

    companion object {
        private const val MIC_REQUEST = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)

        status = TextView(this).apply {
            text = "Namaste! Bittu AI ready hai."
            textSize = 22f
            setPadding(25, 40, 25, 40)
        }

        val listenButton = Button(this).apply {
            text = "Bittu se baat karo"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) {
                    startListening()
                } else {
                    requestPermissions(
                        arrayOf(Manifest.permission.RECORD_AUDIO),
                        MIC_REQUEST
                    )
                }
            }
        }

        val ghostButton = Button(this).apply {
            text = "Ghost Assistant ON"
            setOnClickListener {
                startGhostAssistant()
            }
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(25, 50, 25, 25)
            addView(status)
            addView(listenButton)
            addView(ghostButton)
        }

        setContentView(layout)
    }

    private fun startGhostAssistant() {
        if (android.provider.Settings.canDrawOverlays(this)) {
            startService(
                Intent(this, FloatingBubbleService::class.java)
            )
            Toast.makeText(
                this,
                "BITTU Ghost ON",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            val intent = Intent(
                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun sendGhostSignal(action: String) {
        val intent = Intent(action).setPackage(packageName)
        sendBroadcast(intent)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Speech recognition available nahi hai."
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
        }

        speechRecognizer?.setRecognitionListener(
            object : android.speech.RecognitionListener {

                override fun onReadyForSpeech(params: Bundle?) {
                    status.text = "Bittu sun raha hai..."
                }

                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION
                    )
                    val message =
                        words?.firstOrNull() ?: "Awaaz samajh nahi aayi."

                    status.text = "Aap: $message"
                    speak("Aapne kaha: $message")
                }

                override fun onError(error: Int) {
                    status.text = "Voice error: $error"
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            }
        )

        speechRecognizer?.startListening(intent)
    }

    private fun speak(message: String) {
        tts.speak(
            message,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "bittu_reply"
        )
    }

    override fun onInit(statusCode: Int) {
        if (statusCode == TextToSpeech.SUCCESS) {
            tts.language = Locale("hi", "IN")

            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {

                    override fun onStart(utteranceId: String?) {
                        runOnUiThread {
                            sendGhostSignal(
                                FloatingBubbleService.ACTION_TALK_START
                            )
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread {
                            sendGhostSignal(
                                FloatingBubbleService.ACTION_TALK_END
                            )
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnUiThread {
                            sendGhostSignal(
                                FloatingBubbleService.ACTION_TALK_END
                            )
                        }
                    }

                    override fun onStop(
                        utteranceId: String?,
                        interrupted: Boolean
                    ) {
                        runOnUiThread {
                            sendGhostSignal(
                                FloatingBubbleService.ACTION_TALK_END
                            )
                        }
                    }
                }
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == MIC_REQUEST &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            Toast.makeText(
                this,
                "Microphone permission zaroori hai.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}
