package com.example.memoapp

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.theme.MemoAppTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MemoViewModel by viewModels {
        MemoViewModelFactory(application as MemoApplication)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}

            MemoAppTheme {
                MemoApp(
                    viewModel = viewModel,
                    initialNoteId = intent.getLongExtra(EXTRA_NOTE_ID, 0L).takeIf { it > 0L },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(Locale.SIMPLIFIED_CHINESE))
        }
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }
}
