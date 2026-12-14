package com.example.memoapp

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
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
    private var sharedImageBannerSeq by mutableLongStateOf(0L)
    private var sharedImageBannerMessage by mutableStateOf<String?>(null)
    private var quickActionType by mutableStateOf<String?>(null)
    private var quickActionSeq by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState != null) {
            incomingRequestSeq = savedInstanceState.getLong(KEY_INCOMING_REQUEST_SEQ, 0L)
            sharedNoteBannerSeq = savedInstanceState.getLong(KEY_SHARED_NOTE_BANNER_SEQ, 0L)
            sharedImageBannerSeq = savedInstanceState.getLong(KEY_SHARED_IMAGE_BANNER_SEQ, 0L)
            sharedImageBannerMessage = savedInstanceState.getString(KEY_SHARED_IMAGE_BANNER_MESSAGE)
            quickActionSeq = savedInstanceState.getLong(KEY_QUICK_ACTION_SEQ, 0L)
        } else {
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
                    sharedImageBannerSeq = sharedImageBannerSeq,
                    sharedImageBannerMessage = sharedImageBannerMessage,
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_INCOMING_REQUEST_SEQ, incomingRequestSeq)
        outState.putLong(KEY_SHARED_NOTE_BANNER_SEQ, sharedNoteBannerSeq)
        outState.putLong(KEY_SHARED_IMAGE_BANNER_SEQ, sharedImageBannerSeq)
        outState.putString(KEY_SHARED_IMAGE_BANNER_MESSAGE, sharedImageBannerMessage)
        outState.putLong(KEY_QUICK_ACTION_SEQ, quickActionSeq)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchIncomingIntent(intent)
    }

    private fun dispatchIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (shouldIgnoreIncomingIntentFlags(intent.flags)) {
            setIntent(Intent(this, MainActivity::class.java))
            return
        }
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val sharedText = intent.safeGetStringExtra(Intent.EXTRA_TEXT)?.take(MAX_SHARED_TEXT_LENGTH).orEmpty()
            val sharedTitle = intent.safeGetStringExtra(Intent.EXTRA_SUBJECT)?.take(MAX_SHARED_TITLE_LENGTH).orEmpty()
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

        if ((intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) &&
            intent.type?.startsWith("image/") == true
        ) {
            val imageUris = extractSharedImageUris(intent)
            if (imageUris.isNotEmpty()) {
                val canPersist = (intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
                if (canPersist) {
                    imageUris.forEach { uri ->
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                    }
                }
                val sharedTitle = intent.safeGetStringExtra(Intent.EXTRA_SUBJECT)?.take(MAX_SHARED_TITLE_LENGTH).orEmpty()
                val sharedText = intent.safeGetStringExtra(Intent.EXTRA_TEXT)?.take(MAX_SHARED_TEXT_LENGTH).orEmpty()
                viewModel.createNoteWithImages(
                    title = sharedTitle,
                    body = sharedText,
                    imageUris = imageUris.map { it.toString() },
                ) { noteId, importedCount, failedCount ->
                    if (noteId == null) {
                        sharedImageBannerMessage = "无法读取分享的图片，请确认相册权限或重试"
                        sharedImageBannerSeq += 1L
                    } else {
                        incomingNoteId = noteId
                        incomingRequestSeq += 1L
                        sharedImageBannerMessage = if (failedCount > 0) {
                            "已创建备忘录，成功导入 ${importedCount} 张图片（${failedCount} 张未能读取）"
                        } else {
                            "已从分享图片创建备忘录"
                        }
                        sharedImageBannerSeq += 1L
                    }
                }
            } else {
                sharedImageBannerMessage = "无法读取分享的图片，请确认相册权限或重试"
                sharedImageBannerSeq += 1L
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

        val noteId = intent.safeGetLongExtra(EXTRA_NOTE_ID, 0L).takeIf { it > 0L } ?: return
        incomingNoteId = noteId
        incomingRequestSeq += 1L
        setIntent(Intent(this, MainActivity::class.java))
    }

    private fun extractSharedImageUris(intent: Intent): List<Uri> {
        val primaryCandidates: Sequence<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                }.getOrNull()
                if (streamUri != null) sequenceOf(streamUri) else emptySequence()
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris: List<Uri?>? = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    }
                }.getOrNull()
                streamUris?.asSequence()?.filterNotNull() ?: emptySequence()
            }
            else -> emptySequence()
        }

        val streamResult = collectAllowedSharedImages(
            candidates = primaryCandidates,
            maxCount = MAX_SHARED_IMAGES,
            maxInspect = MAX_INSPECTED_SHARED_ITEMS,
            isAllowed = ::isAllowedSharedImageUri,
        )
        if (streamResult.isNotEmpty()) return streamResult

        val clipData = intent.clipData ?: return emptyList()
        val clipCandidates = (0 until clipData.itemCount)
            .asSequence()
            .mapNotNull { index -> runCatching { clipData.getItemAt(index).uri }.getOrNull() }
        return collectAllowedSharedImages(
            candidates = clipCandidates,
            maxCount = MAX_SHARED_IMAGES,
            maxInspect = MAX_INSPECTED_SHARED_ITEMS,
            isAllowed = ::isAllowedSharedImageUri,
        )
    }

    private fun isAllowedSharedImageUri(uri: Uri): Boolean =
        isAllowedSharedImageUriParts(
            scheme = uri.scheme,
            rawAuthority = uri.authority,
            selfPackageName = packageName,
            resolveProviderPackage = { authority ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.resolveContentProvider(
                            authority,
                            PackageManager.ComponentInfoFlags.of(0L),
                        )?.packageName
                    } else {
                        @Suppress("DEPRECATION")
                        packageManager.resolveContentProvider(authority, 0)?.packageName
                    }
                }.getOrNull()
            },
        )

    private fun Intent.safeGetStringExtra(name: String): String? =
        runCatching { getStringExtra(name) }.getOrNull()

    private fun Intent.safeGetLongExtra(name: String, defaultValue: Long): Long =
        runCatching { getLongExtra(name, defaultValue) }.getOrDefault(defaultValue)

    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        private const val KEY_INCOMING_REQUEST_SEQ = "state_incoming_request_seq"
        private const val KEY_SHARED_NOTE_BANNER_SEQ = "state_shared_note_banner_seq"
        private const val KEY_SHARED_IMAGE_BANNER_SEQ = "state_shared_image_banner_seq"
        private const val KEY_SHARED_IMAGE_BANNER_MESSAGE = "state_shared_image_banner_message"
        private const val KEY_QUICK_ACTION_SEQ = "state_quick_action_seq"
        private const val MAX_SHARED_TEXT_LENGTH = 200_000
        private const val MAX_SHARED_TITLE_LENGTH = 500
        internal const val MAX_SHARED_IMAGES = 9
        internal const val MAX_INSPECTED_SHARED_ITEMS = 64

        internal fun shouldIgnoreIncomingIntentFlags(flags: Int): Boolean =
            (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

        /**
         * 校验外部分享图片 URI：
         * - 仅允许 `content://` 协议，拒绝 `file://`、资源 URI 等本地路径读取（防止混淆代理漏洞与特殊设备文件阻塞）；
         * - 拒绝空白 authority、本应用 FileProvider（含 `userId@authority` 前缀与端口变体）以及归属本包名的任意 ContentProvider。
         */
        internal fun isAllowedSharedImageUriParts(
            scheme: String?,
            rawAuthority: String?,
            selfPackageName: String,
            resolveProviderPackage: (String) -> String?,
        ): Boolean {
            if (scheme != ContentResolver.SCHEME_CONTENT) return false
            val trimmedAuthority = rawAuthority?.trim().orEmpty()
            if (trimmedAuthority.isEmpty()) return false
            if (trimmedAuthority.any { it.isWhitespace() || it == '/' || it == '\\' || it == '?' || it == '#' }) {
                return false
            }
            val normalizedAuthority = trimmedAuthority
                .substringAfterLast('@')
                .substringBefore(':')
                .trim()
            if (normalizedAuthority.isEmpty()) return false
            if (normalizedAuthority.equals("$selfPackageName.fileprovider", ignoreCase = true)) {
                return false
            }
            val providerPackage = resolveProviderPackage(normalizedAuthority)
            if (providerPackage != null && providerPackage.equals(selfPackageName, ignoreCase = true)) {
                return false
            }
            return true
        }

        internal fun <T> collectAllowedSharedImages(
            candidates: Sequence<T>,
            maxCount: Int = MAX_SHARED_IMAGES,
            maxInspect: Int = MAX_INSPECTED_SHARED_ITEMS,
            isAllowed: (T) -> Boolean,
        ): List<T> {
            if (maxCount <= 0 || maxInspect <= 0) return emptyList()
            val result = LinkedHashSet<T>()
            var inspected = 0
            for (candidate in candidates) {
                inspected += 1
                if (isAllowed(candidate)) {
                    result += candidate
                }
                if (result.size >= maxCount || inspected >= maxInspect) break
            }
            return result.toList()
        }
    }

    override fun attachBaseContext(newBase: Context) {
        val configuration = Configuration(newBase.resources.configuration).apply {
            setLocales(LocaleList(Locale.SIMPLIFIED_CHINESE))
        }
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }
}
