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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.theme.MemoAppTheme
import com.example.memoapp.widget.MemoWidgetRefresher
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: MemoViewModel by viewModels {
        MemoViewModelFactory(application as MemoApplication)
    }

    // 外部 Intent 传入的目标笔记与递增请求号，保证应用已存活时点击通知或桌面组件也能响应跳转
    private var incomingNoteId by mutableStateOf<Long?>(null)
    private var incomingRequestSeq by mutableLongStateOf(0L)
    private var sharedNoteBannerSeq by mutableLongStateOf(0L)
    private var quickActionType by mutableStateOf<String?>(null)
    private var quickActionSeq by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null) {
            dispatchIncomingIntent(intent)
        }

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val fontScaleMode by viewModel.fontScaleMode.collectAsState()
            val backgroundSettings by viewModel.backgroundSettings.collectAsState()
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) {}

            MemoAppTheme(
                themeMode = themeMode,
                fontScaleMode = fontScaleMode,
                backgroundSettings = backgroundSettings,
            ) {
                MemoApp(
                    viewModel = viewModel,
                    initialNoteId = incomingNoteId,
                    openNoteRequestSeq = incomingRequestSeq,
                    sharedNoteBannerSeq = sharedNoteBannerSeq,
                    quickActionType = quickActionType,
                    quickActionSeq = quickActionSeq,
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
        dispatchIncomingIntent(intent)
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(MAX_SHARED_TEXT_LENGTH).orEmpty()
            val sharedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.take(MAX_SHARED_TITLE_LENGTH).orEmpty()
            if (sharedText.isNotBlank() || sharedTitle.isNotBlank()) {
                viewModel.createNoteWithContent(sharedTitle, sharedText) { noteId ->
                    incomingNoteId = noteId
                    incomingRequestSeq += 1L
                    sharedNoteBannerSeq += 1L
                }
            }
            setIntent(Intent(this, MainActivity::class.java))
            return
        }

        when (intent.action) {
            MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE,
            MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO,
            MemoWidgetRefresher.ACTION_QUICK_AI_WORKSPACE,
            MemoWidgetRefresher.ACTION_QUICK_VISION_MEMO -> {
                quickActionType = intent.action
                quickActionSeq += 1L
                setIntent(Intent(this, MainActivity::class.java))
                return
            }
        }

        val noteId = intent.getLongExtra(EXTRA_NOTE_ID, 0L).takeIf { it > 0L } ?: return
        incomingNoteId = noteId
        incomingRequestSeq += 1L
        setIntent(Intent(this, MainActivity::class.java))
    }

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        private const val MAX_SHARED_TEXT_LENGTH = 200_000
        private const val MAX_SHARED_TITLE_LENGTH = 500
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(Locale.SIMPLIFIED_CHINESE))
        }
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }
}
