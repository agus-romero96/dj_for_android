package com.djaccesible.app

import android.app.Application
import com.djaccesible.app.data.ContentTrackSourceOpener
import com.djaccesible.app.data.FolderRepository
import com.djaccesible.app.data.TrackRepository
import com.djaccesible.app.feedback.AndroidFeedbackPhrases
import com.djaccesible.core.domain.DjActionDispatcher
import com.djaccesible.core.feedback.HapticFeedbackManager
import com.djaccesible.core.feedback.TtsSpeechOutput
import com.djaccesible.core.feedback.VoiceFeedbackManager

/** Inyección de dependencias manual. Una sola instancia de cada pieza para toda la app. */
class AppContainer(app: Application) {
    val dispatcher = DjActionDispatcher()
    val trackRepository = TrackRepository(app)
    val folderRepository = FolderRepository(app)
    val trackSourceOpener = ContentTrackSourceOpener(app)
    val phrases = AndroidFeedbackPhrases(app)
    val haptics = HapticFeedbackManager(app)
    val voice = VoiceFeedbackManager(TtsSpeechOutput(app), phrases)

    /** Ajustes de vibración y voz, guardados entre sesiones. */
    private val feedbackPrefs = app.getSharedPreferences("feedback", android.content.Context.MODE_PRIVATE)
    var vibrationEnabled: Boolean
        get() = feedbackPrefs.getBoolean("vibration", true)
        set(value) {
            feedbackPrefs.edit().putBoolean("vibration", value).apply()
            haptics.enabled = value
        }
    var voiceEnabled: Boolean
        get() = feedbackPrefs.getBoolean("voice", true)
        set(value) {
            feedbackPrefs.edit().putBoolean("voice", value).apply()
            voice.enabled = value
            if (!value) voice.stop()
        }

    init {
        haptics.enabled = vibrationEnabled
        voice.enabled = voiceEnabled
    }
}

class DjApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
