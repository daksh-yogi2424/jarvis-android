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
                if (result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    pickBestBritishVoice()
                    tts?.setPitch(0.85f)
                    tts?.setSpeechRate(0.94f)
                    ttsReady = true
                }
            }
        }
    }

    private fun pickBestBritishVoice() {
        val voices = tts?.voices ?: return
        val ukMale = voices.firstOrNull { voice ->
            voice.locale.language == "en" &&
                voice.locale.country == "GB" &&
                !voice.isNetworkConnectionRequired &&
                (voice.name.contains("male", ignoreCase = true) ||
                    voice.name.contains("gb-r", ignoreCase = true) ||
                    voice.name.contains("enc", ignoreCase = true) ||
                    voice.name.contains("gbd", ignoreCase = true))
        }
        if (ukMale != null) {
            tts?.voice = ukMale
        }
    }

    fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utt")
        }
    }

    private fun pick(vararg options: String): String = options.random()

    fun handleCommand(rawText: String) {
        val cmd = rawText.lowercase().trim()

        when {
            cmd.startsWith("call ") -> {
                val name = cmd.removePrefix("call ").trim()
                if (name.isNotEmpty()) callContactDirectly(name)
            }
            cmd.contains("go home") || cmd.contains("home screen") -> {
                goHome()
            }
            cmd.contains("pause") || cmd.contains("stop music") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                speak(pick("Pausing playback, sir.", "Music paused.", "Right away, sir."))
            }
            cmd.contains("play") || cmd.contains("resume") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                speak(pick("Resuming music, sir.", "Playing now.", "As you wish, sir."))
            }
            cmd.contains("next") || cmd.contains("skip") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                speak(pick("Skipping track.", "Next track, sir.", "Moving on."))
            }
            cmd.contains("previous") || cmd.contains("last song") || cmd.contains("previous track") -> {
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                speak(pick("Returning to the previous track.", "Previous track, sir."))
            }
            cmd.startsWith("open ") -> {
                val appName = cmd.removePrefix("open ").trim()
                if (appName.isNotEmpty()) openAppByName(appName)
            }
            else -> {
                speak(pick(
                    "Standing by, sir. I didn't catch a command.",
                    "Could you repeat that, sir?",
                    "Command not recognised, sir."
                ))
            }
        }
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        speak(pick("Returning home, sir.", "Home screen."))
        context.startActivity(homeIntent)
    }

    private fun callContactDirectly(targetName: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
        ) {
            speak("Please allow phone and contacts permissions first, sir.")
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
                    speak("Calling $name now, sir.")
                    val callIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(callIntent)
                    return
                }
            }
        }
        speak("I couldn't find $targetName in your contacts, sir.")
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
                    speak("Opening $targetApp, sir.")
                    context.startActivity(launchIntent)
                    return
                }
            }
        }
        speak("I couldn't locate $targetApp on your device, sir.")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        ttsReady = false
    }
}
