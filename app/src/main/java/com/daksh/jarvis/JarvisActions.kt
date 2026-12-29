package com.daksh.jarvis

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.util.Locale

class JarvisActions(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.UK)
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setPitch(0.88f)
                    tts?.setSpeechRate(1.02f)
                    ttsReady = true
                }
            }
        }
    }

    fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utt")
        }
    }

    fun handleCommand(rawText: String) {
        val cmd = rawText.lowercase().trim()

        when {
            cmd.startsWith("call ") -> {
                val name = cmd.removePrefix("call ").trim()
                if (name.isNotEmpty()) callContactDirectly(name)
            }
            cmd.contains("pause") || cmd.contains("stop music") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                speak("Pausing playback, sir.")
            }
            cmd.contains("play") || cmd.contains("resume") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                speak("Resuming music.")
            }
            cmd.contains("next") || cmd.contains("skip") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                speak("Skipping track.")
            }
            cmd.contains("previous") || cmd.contains("back") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                speak("Going back to the previous track.")
            }
            cmd.startsWith("open ") -> {
                val appName = cmd.removePrefix("open ").trim()
                if (appName.isNotEmpty()) openAppByName(appName)
            }
            else -> speak("Standing by. I didn't catch a known command.")
        }
    }

    private fun callContactDirectly(targetName: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
        ) {
            speak("Please allow phone and contacts permissions first.")
            return
        }

        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                if (name.lowercase().contains(targetName)) {
                    speak("Calling $name now.")
                    val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(callIntent)
                    return
                }
            }
        }
        speak("I couldn't find $targetName in your contacts.")
    }

    private fun sendMediaKey(keyCode: Int) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun openAppByName(targetApp: String) {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        for (app in apps) {
            val label = pm.getApplicationLabel(app).toString().lowercase()
            if (label.contains(targetApp)) {
                val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
                if (launchIntent != null) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    speak("Opening $targetApp.")
                    context.startActivity(launchIntent)
                    return
                }
            }
        }
        speak("I couldn't locate $targetApp on your device.")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        ttsReady = false
    }
}
