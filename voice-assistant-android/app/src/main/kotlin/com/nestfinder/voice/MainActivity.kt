package com.nestfinder.voice

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nestfinder.voice.ui.AppRoot
import com.nestfinder.voice.ui.theme.VoiceTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as VoiceApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VoiceTheme { AppRoot(app) } }
    }

    override fun onStart() {
        super.onStart()
        app.engine.uiVisible = true // lets the engine show permission prompts and start activities directly
    }

    override fun onResume() {
        super.onResume()
        if (app.talkRequested) {
            app.talkRequested = false
            app.engine.startListening()
        }
    }

    override fun onStop() {
        app.engine.uiVisible = false
        super.onStop()
    }
}
