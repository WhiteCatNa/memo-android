package com.example.memoapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiAction
import com.example.memoapp.ai.AiClient
import com.example.memoapp.ai.AiException
import com.example.memoapp.ai.AiResult
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSettingsStore
import com.example.memoapp.ai.MAX_AI_INPUT_CHARS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun AiAssistantSheet(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    onApply: (AiResult, (String?) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { AiSettingsStore(context.applicationContext) }
    val client = remember { AiClient() }
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<AiSettings?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var result by remember { mutableStateOf<AiResult?>(null) }
    val resultRequester = remember { BringIntoViewRequester() }
    var sourceTitle by remember { mutableStateOf("") }
    var sourceBody by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(result) {
        if (result != null) resultRequester.bringIntoView()
    }

    LaunchedEffect(store) {
        val loaded = withContext(Dispatchers.IO) { store.load() }
        settings = loaded
        showSettings = loaded.apiKey.isBlank()
    }

    ModalBottomSheet(
        onDismissRequest = {
            job?.cancel()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 10.dp).size(22.dp),
                )
                Text("AI 助手", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(
                    enabled = !running && !saving && settings != null,
                    onClick = {
                        showSettings = !showSettings
                        error = null
                    },
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = "AI 设置")
                }
                IconButton(onClick = {
                    job?.cancel()
                    onDismiss()
                }) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭 AI 助手")
                }
            }
            val config = settings
            when {
                config == null -> Box(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                showSettings -> AiSettingsForm(
                    initial = config,
                    busy = saving,
                    onSave = { updated ->
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.save(updated) }
                                settings = updated
                                result = null
                                showSettings = false
                            } catch (exception: CancellationException) {
                                throw exception
                            } catch (exception: Exception) {
                                error = if (exception is AiException) exception.message else "无法安全保存配置，请重试。"
                            } finally {
                                saving = false
                            }
                        }
                    },
                    onClear = {
                        saving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { store.clear() }
                                settings = AiSettings()
                                result = null
                                error = null
                            } catch (exception: CancellationException) {
                                throw exception
                            } catch (_: Exception) {
                                error = "无法清除配置，请重试。"
                            } finally {
                                saving = false
                            }
                        }
                    },
                )
                else -> {
                    Text(
                        "点击下方功能后，本篇标题和正文会发送至 ${runCatching { config.endpoint().host }.getOrDefault("配置的 AI 服务")}。图片不会发送；结果由你确认后应用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (title.isBlank() && body.isBlank()) {
                        Text("先写一点内容，再让 AI 帮忙。", style = MaterialTheme.typography.bodyMedium)
                    } else if (title.length + body.length > MAX_AI_INPUT_CHARS) {
                        Text("笔记超过 20,000 字，请拆分后使用 AI。", color = MaterialTheme.colorScheme.error)
                    }
                    if (running) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("正在生成…", modifier = Modifier.weight(1f))
                                TextButton(onClick = { job?.cancel() }) { Text("取消") }
                            }
                        }
                    } else {
                        AiAction.entries.forEach { action ->
                            Card(
                                onClick = {
                                    error = null
                                    result = null
                                    sourceTitle = title
                                    sourceBody = body
                                    running = true
                                    job = scope.launch {
                                        try {
                                            result = client.generate(config, sourceTitle, sourceBody, action)
                                        } catch (exception: CancellationException) {
                                            throw exception
                                        } catch (exception: Exception) {
                                            error = if (exception is AiException) exception.message else "生成失败，请稍后重试。"
                                        } finally {
                                            running = false
                                        }
                                    }
                                },
                                enabled = (title.isNotBlank() || body.isNotBlank()) &&
                                    title.length + body.length <= MAX_AI_INPUT_CHARS,
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(action.label, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            action.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        Icons.Outlined.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    result?.let { preview ->
                        Box(Modifier.bringIntoViewRequester(resultRequester)) {
                            AiResultPreview(
                                result = preview,
                                sourceChanged = sourceTitle != title || sourceBody != body,
                                onApply = onApply,
                            )
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun AiSettingsForm(
    initial: AiSettings,
    busy: Boolean,
    onSave: (AiSettings) -> Unit,
    onClear: () -> Unit,
) {
    var baseUrl by remember(initial) { mutableStateOf(initial.baseUrl) }
    var model by remember(initial) { mutableStateOf(initial.model) }
    var apiKey by remember(initial) { mutableStateOf(initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    Text(
        "连接支持 Chat Completions 的服务。密钥通过 Android Keystore 加密保存在本机，不随备份迁移。使用服务可能产生费用。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = baseUrl,
        onValueChange = { baseUrl = it },
        label = { Text("服务基础地址") },
        placeholder = { Text("https://api.openai.com/v1") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        shape = MaterialTheme.shapes.medium,
    )
    OutlinedTextField(
        value = model,
        onValueChange = { model = it },
        label = { Text("模型名称") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        shape = MaterialTheme.shapes.medium,
    )
    OutlinedTextField(
        value = apiKey,
        onValueChange = { apiKey = it },
        label = { Text("API 密钥") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !busy,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { showKey = !showKey }, enabled = !busy) {
                Icon(
                    if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (showKey) "隐藏密钥" else "显示密钥",
                )
            }
        },
        shape = MaterialTheme.shapes.medium,
    )
    Button(
        enabled = !busy && baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank(),
        onClick = { onSave(AiSettings(baseUrl = baseUrl, model = model, apiKey = apiKey)) },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(14.dp),
    ) {
        Text(if (busy) "正在保存…" else "保存配置")
    }
    if (initial.apiKey.isNotBlank()) {
        TextButton(onClick = onClear, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("清除本机 AI 配置")
        }
    }
}

@Composable
private fun AiResultPreview(
    result: AiResult,
    sourceChanged: Boolean,
    onApply: (AiResult, (String?) -> Unit) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var selectedItems by remember(result) { mutableStateOf(result.items.toSet()) }
    var applying by remember(result) { mutableStateOf(false) }
    var applied by remember(result) { mutableStateOf(false) }
    var copied by remember(result) { mutableStateOf(false) }
    var error by remember(result) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("结果预览", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "AI 可能出错，请核对后使用。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (result.title.isNotBlank()) Text(result.title, style = MaterialTheme.typography.titleMedium)
        if (result.text.isNotBlank()) Text(result.text, style = MaterialTheme.typography.bodyLarge)
        result.items.forEach { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = item in selectedItems,
                        enabled = !applying && !applied,
                        role = Role.Checkbox,
                        onValueChange = { checked ->
                            selectedItems = if (checked) selectedItems + item else selectedItems - item
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = item in selectedItems, onCheckedChange = null)
                Text(item, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (result.items.isEmpty() && result.action in listOf(AiAction.TODOS, AiAction.TAGS)) {
            Text("没有提取到可添加的条目。", style = MaterialTheme.typography.bodyMedium)
        }
        if (sourceChanged) {
            Text("原笔记已变化，请重新生成后应用。", color = MaterialTheme.colorScheme.error)
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !applying && !applied && !sourceChanged &&
                (result.action in listOf(AiAction.SUMMARY, AiAction.POLISH) || selectedItems.isNotEmpty()),
            onClick = {
                applying = true
                error = null
                onApply(result.copy(items = result.items.filter { it in selectedItems })) { message ->
                    applying = false
                    error = message
                    applied = message == null
                }
            },
        ) {
            Text(when {
                applying -> "正在应用…"
                applied -> "已应用"
                result.action == AiAction.SUMMARY -> "追加摘要到正文"
                result.action == AiAction.POLISH -> "替换标题与正文"
                result.action == AiAction.TODOS -> "添加选中的待办"
                else -> "添加选中的标签"
            })
        }
        OutlinedButton(
            enabled = result.items.isNotEmpty() || result.text.isNotBlank() || result.title.isNotBlank(),
            onClick = {
                clipboard.setText(AnnotatedString(
                    if (result.items.isNotEmpty()) result.items.joinToString("\n")
                    else listOf(result.title, result.text).filter { it.isNotBlank() }.joinToString("\n\n"),
                ))
                copied = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (copied) "已复制" else "复制结果")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}
