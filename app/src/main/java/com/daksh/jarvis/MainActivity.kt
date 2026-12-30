package com.daksh.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.IOException

class MainActivity : AppCompatActivity(), RecognitionListener {

    private lateinit var visualizerView: JarvisVisualizerView
    private lateinit var statusText: TextView
    private lateinit var heardText: TextView
    private lateinit var listenButton: Button
    private lateinit var actions: JarvisActions
    private lateinit var audioManager: AudioManager

    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var isListening = false
    private var isHandlingCommand = false

    private val uiHandler = Handler(Looper.getMainLooper())
    private val requiredPermissions = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_CONTACTS
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        actions = JarvisActions(this)
        buildSimpleHud()

        if (hasAllPermissions()) {
            initOfflineModel()
        } else {
            statusText.text = "Tap Allow on permissions to start"
            ActivityCompat.requestPermissions(this, requiredPermissions, 1001)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (model != null && !isListening && !isHandlingCommand) {
            startListening()
        }
    }

    private fun buildSimpleHud() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B0F19"))
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 32f
            setTextColor(Color.parseColor("#38BDF8"))
            gravity = Gravity.CENTER
        }

        visualizerView = JarvisVisualizerView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                680
            ).apply {
                topMargin = 24
                bottomMargin = 16
            }
        }

        statusText = TextView(this).apply {
            text = "Loading offline voice model..."
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        }

        heardText = TextView(this).apply {
            text = "Say: \"Call Mom\", \"Pause\", \"Next\", \"Open Spotify\""
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        listenButton = Button(this).apply {
            text = "Speak"
            isEnabled = false
            setBackgroundColor(Color.parseColor("#0284C7"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (isListening) stopListening() else startListening()
            }
        }

        root.addView(title)
        root.addView(visualizerView)
        root.addView(statusText)
        root.addView(heardText)
        root.addView(listenButton)
        setContentView(root)
    }

    private fun hasAllPermissions(): Boolean {
        return requiredPermissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        ) {
            initOfflineModel()
        } else {
            statusText.text = "Microphone, Phone & Contacts permissions are required."
        }
    }

    private fun initOfflineModel() {
        statusText.text = "Preparing offline model..."
        StorageService.unpack(
            this, "model", "model",
            { loadedModel: Model ->
                model = loadedModel
                listenButton.isEnabled = true
                statusText.text = "Ready (Offline)"
                startListening()
            },
            { exception: IOException ->
                statusText.text = "Model load failed: ${exception.message}"
                visualizerView.setState(speaking = false, listening = false)
            }
        )
    }

    private fun requestMicAudioFocus() {
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
            )
        }
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    private fun abandonMicAudioFocus() {
        if (!hasAudioFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
        hasAudioFocus = false
    }

    private fun startListening() {
        val activeModel = model ?: return
        if (isHandlingCommand) return
        try {
            requestMicAudioFocus()
            val recognizer = Recognizer(activeModel, 16000.0f)
            speechService = SpeechService(recognizer, 16000.0f)
            speechService?.startListening(this)
            isListening = true
            listenButton.text = "Stop"
            statusText.text = "Listening..."
            visualizerView.setState(speaking = false, listening = true)
        } catch (e: IOException) {
            abandonMicAudioFocus()
            statusText.text = "Mic error: ${e.message}"
            visualizerView.setState(speaking = false, listening = false)
        }
    }

    private fun stopListening() {
        speechService?.stop()
        speechService?.shutdown()
        speechService = null
        isListening = false
        abandonMicAudioFocus()
        listenButton.text = "Speak"
        statusText.text = "Standing by"
        visualizerView.setState(speaking = false, listening = false)
    }

    private fun handleRecognizedCommand(command: String) {
        if (isHandlingCommand) return
        isHandlingCommand = true
        heardText.text = "Heard: $command"

        // Stop mic first so Jarvis doesn't hear its own voice
        stopListening()
        pulseSpeakingBriefly()

        // Slight delay so the mic fully releases before TTS speaks
        uiHandler.postDelayed({
            actions.handleCommand(command)
        }, 180)
    }

    private fun pulseSpeakingBriefly() {
        visualizerView.setState(speaking = true, listening = false)
        uiHandler.removeCallbacksAndMessages(null)
        uiHandler.postDelayed({
            visualizerView.setState(speaking = false, listening = isListening)
            isHandlingCommand = false
        }, 2500)
    }

    override fun onPartialResult(hypothesis: String?) {
        if (isHandlingCommand) return
        val text = extractText(hypothesis)
        if (text.isNotEmpty()) {
            heardText.text = text
        }
    }

    override fun onResult(hypothesis: String?) {
        val command = extractText(hypothesis)
        if (command.isNotEmpty()) {
            handleRecognizedCommand(command)
        }
    }

    override fun onFinalResult(hypothesis: String?) {
        val command = extractText(hypothesis)
        if (command.isNotEmpty()) {
            handleRecognizedCommand(command)
        } else {
            stopListening()
        }
    }

    override fun onError(exception: Exception?) {
        statusText.text = "Error: ${exception?.message}"
        stopListening()
    }

    override fun onTimeout() {
        stopListening()
    }

    private fun extractText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            val obj = JSONObject(json)
            (obj.optString("text").ifEmpty { obj.optString("partial") }).trim()
        } catch (_: Exception) {
            ""
        }
    }

    override fun onPause() {
        super.onPause()
        if (isListening) stopListening()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        stopListening()
        model?.close()
        model = null
        actions.shutdown()
    }
}
