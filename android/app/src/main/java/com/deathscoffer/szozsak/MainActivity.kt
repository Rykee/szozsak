package com.deathscoffer.szozsak

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.deathscoffer.szozsak.data.Diagnostics
import com.deathscoffer.szozsak.data.Sound
import com.deathscoffer.szozsak.data.Store
import com.deathscoffer.szozsak.ui.App
import com.deathscoffer.szozsak.ui.AppModel

/** The one activity. Links to the site (match invites, provider logins coming back) arrive here too. */
class MainActivity : ComponentActivity() {
    private lateinit var app: AppModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(this)
        Diagnostics.install(applicationContext) { store.session }
        app = AppModel(this, store, Sound(store), lifecycleScope)
        setContent { App(app) }
        app.start(intent?.data)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        app.openLink(intent.data)
    }
}
