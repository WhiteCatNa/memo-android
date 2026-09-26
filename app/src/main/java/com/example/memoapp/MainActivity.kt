package com.example.memoapp

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.content.Intent
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.OpenNoteRequest
import com.example.memoapp.ui.theme.MemoAppTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MemoViewModel by viewModels {
        MemoViewModelFactory(application as MemoApplication)
    }
    private var openNoteRequest by mutableStateOf<OpenNoteRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            openNoteRequest = intent.toOpenNoteRequest()
        }

        setContent {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}
            val request = openNoteRequest

            MemoAppTheme {
                MemoApp(
                    viewModel = viewModel,
                    openNoteRequest = request,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openNoteRequest = intent.toOpenNoteRequest()
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
    }

    private fun Intent.toOpenNoteRequest(): OpenNoteRequest? {
        val noteId = getLongExtra(EXTRA_NOTE_ID, 0L)
        if (noteId <= 0L) return null
        return OpenNoteRequest(noteId = noteId, token = System.nanoTime())
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(Locale.SIMPLIFIED_CHINESE))
        }
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }
}
