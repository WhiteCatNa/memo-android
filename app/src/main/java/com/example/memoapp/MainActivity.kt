package com.example.memoapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.theme.MemoAppTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MemoViewModel by viewModels {
        MemoViewModelFactory(application as MemoApplication)
    }

    // 外部 Intent 传入的目标笔记与递增请求号，保证应用已存活时点击通知也能响应跳转
    private var incomingNoteId by mutableStateOf<Long?>(null)
    private var incomingRequestSeq by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatchIntentNoteId(intent)

        setContent {
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}

            MemoAppTheme {
                MemoApp(
                    viewModel = viewModel,
                    initialNoteId = incomingNoteId,
                    openNoteRequestSeq = incomingRequestSeq,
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
        dispatchIntentNoteId(intent)
    }

    private fun dispatchIntentNoteId(intent: Intent?) {
        val noteId = intent?.getLongExtra(EXTRA_NOTE_ID, 0L)?.takeIf { it > 0L } ?: return
        incomingNoteId = noteId
        incomingRequestSeq += 1L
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
