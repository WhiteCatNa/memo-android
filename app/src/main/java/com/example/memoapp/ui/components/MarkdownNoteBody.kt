package com.example.memoapp.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.InlineToken
import com.example.memoapp.data.MarkdownBlock
import com.example.memoapp.data.MarkdownParser
import kotlinx.coroutines.delay

/**
 * 轻量 Markdown 渲染器：同时服务浏览模式正文（常规字号）与 AI 对话回答卡片（紧凑字号），
 * 清晰呈现标题层级（1~4 级）、引用、任务勾选、列表、带语言与复制栏的代码块、分割线与安全外链。
 */
@Composable
fun MarkdownNoteBody(
    markdown: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onToggleTask: ((lineIndex: Int) -> Unit)? = null,
    onHeadingPositioned: ((headingIndex: Int, yInBodyPx: Float) -> Unit)? = null,
) {
    val blocks = remember(markdown) { MarkdownParser.parseBlocks(markdown) }
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceContainerLow
    val inlineCodeFg = MaterialTheme.colorScheme.primary
    val linkColor = MaterialTheme.colorScheme.primary
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val safeLinkInteractionListener = remember(uriHandler, context) {
        LinkInteractionListener { link ->
            val targetUrl = (link as? LinkAnnotation.Url)?.url?.trim().orEmpty()
            if (targetUrl.isNotEmpty()) {
                try {
                    uriHandler.openUri(targetUrl)
                } catch (_: Exception) {
                    runCatching {
                        Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    // bodyLarge 在标准字号下为 16.sp。
    val fontScale = MaterialTheme.typography.bodyLarge.fontSize.value / 16f
    val baseBodyStyle = if (compact) {
        MaterialTheme.typography.bodyMedium.copy(
            color = MaterialTheme.colorScheme.onSurface,
        )
    } else {
        MaterialTheme.typography.bodyLarge.copy(
            fontSize = 17.sp * fontScale,
            lineHeight = 29.sp * fontScale,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    val taskIconSize = if (compact) 16.dp else 18.dp
    val taskIconInset = with(LocalDensity.current) {
        ((baseBodyStyle.lineHeight.toDp() - taskIconSize) / 2).coerceAtLeast(0.dp)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp),
    ) {
        var outlineHeadingCounter = 0
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val outlineIndex = if (block.level in 1..4 && block.text.isNotBlank()) outlineHeadingCounter++ else -1
                    val headingStyle = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(
                            fontSize = (if (compact) 18.sp else 22.sp) * fontScale,
                            lineHeight = (if (compact) 25.sp else 30.sp) * fontScale,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        2 -> MaterialTheme.typography.titleMedium.copy(
                            fontSize = (if (compact) 16.sp else 19.sp) * fontScale,
                            lineHeight = (if (compact) 23.sp else 27.sp) * fontScale,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        3 -> MaterialTheme.typography.titleSmall.copy(
                            fontSize = (if (compact) 15.sp else 17.sp) * fontScale,
                            lineHeight = (if (compact) 21.sp else 25.sp) * fontScale,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        else -> MaterialTheme.typography.titleSmall.copy(
                            fontSize = (if (compact) 14.sp else 16.sp) * fontScale,
                            lineHeight = (if (compact) 20.sp else 24.sp) * fontScale,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    InlineMarkdownText(
                        text = block.text,
                        style = headingStyle,
                        modifier = Modifier
                            .padding(top = if (index == 0) 0.dp else if (compact) 4.dp else 8.dp)
                            .then(
                                if (onHeadingPositioned != null && outlineIndex >= 0) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onHeadingPositioned(outlineIndex, coords.positionInParent().y)
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        inlineCodeBg = inlineCodeBg,
                        inlineCodeFg = inlineCodeFg,
                        linkColor = linkColor,
                        linkInteractionListener = safeLinkInteractionListener,
                    )
                }

                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(6.dp),
                            ),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(
                                    color = MaterialTheme.colorScheme.secondary,
                                    shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp),
                                ),
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = baseBodyStyle.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeFg = inlineCodeFg,
                            linkColor = linkColor,
                            linkInteractionListener = safeLinkInteractionListener,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = if (compact) 10.dp else 16.dp, vertical = if (compact) 6.dp else 10.dp),
                        )
                    }
                }

                is MarkdownBlock.TaskItem -> {
                    val canToggle = onToggleTask != null && block.lineIndex >= 0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = (taskIconInset - 4.dp).coerceAtLeast(0.dp))
                                .clip(RoundedCornerShape(6.dp))
                                .then(
                                    if (canToggle) {
                                        Modifier.clickable(role = Role.Checkbox) {
                                            onToggleTask(block.lineIndex)
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (block.checked) {
                                    Icons.Outlined.CheckBox
                                } else {
                                    Icons.Outlined.CheckBoxOutlineBlank
                                },
                                contentDescription = if (block.checked) "已完成" else "未完成",
                                tint = if (block.checked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(taskIconSize),
                            )
                        }
                        InlineMarkdownText(
                            text = block.text,
                            style = if (block.checked) {
                                baseBodyStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textDecoration = TextDecoration.LineThrough,
                                )
                            } else {
                                baseBodyStyle
                            },
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeFg = inlineCodeFg,
                            linkColor = linkColor,
                            linkInteractionListener = safeLinkInteractionListener,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "•",
                            style = baseBodyStyle.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = baseBodyStyle,
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeFg = inlineCodeFg,
                            linkColor = linkColor,
                            linkInteractionListener = safeLinkInteractionListener,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.OrderedItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = block.number,
                            style = baseBodyStyle.copy(
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            ),
                            modifier = Modifier.padding(start = 2.dp),
                        )
                        InlineMarkdownText(
                            text = block.text,
                            style = baseBodyStyle,
                            inlineCodeBg = inlineCodeBg,
                            inlineCodeFg = inlineCodeFg,
                            linkColor = linkColor,
                            linkInteractionListener = safeLinkInteractionListener,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    MarkdownCodeBlockCard(code = block.code, language = block.language)
                }

                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    InlineMarkdownText(
                        text = block.text,
                        style = baseBodyStyle,
                        inlineCodeBg = inlineCodeBg,
                        inlineCodeFg = inlineCodeFg,
                        linkColor = linkColor,
                        linkInteractionListener = safeLinkInteractionListener,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlockCard(
    code: String,
    language: String,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCompactInputShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = language.ifBlank { "CODE" }.uppercase(),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (copied) "已复制" else "复制",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (copied) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clickable {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = code,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun InlineMarkdownText(
    text: String,
    style: TextStyle,
    inlineCodeBg: Color,
    inlineCodeFg: Color,
    linkColor: Color,
    linkInteractionListener: LinkInteractionListener,
    modifier: Modifier = Modifier,
) {
    val annotated = remember(text, inlineCodeBg, inlineCodeFg, linkColor, linkInteractionListener) {
        buildInlineMarkdownString(text, inlineCodeBg, inlineCodeFg, linkColor, linkInteractionListener)
    }
    Text(
        text = annotated,
        style = style,
        modifier = modifier.fillMaxWidth(),
    )
}

private fun buildInlineMarkdownString(
    text: String,
    inlineCodeBg: Color,
    inlineCodeFg: Color,
    linkColor: Color,
    linkInteractionListener: LinkInteractionListener,
): AnnotatedString {
    val tokens = MarkdownParser.parseInline(text)
    if (tokens.size == 1 && tokens.first() is InlineToken.Plain) {
        return AnnotatedString(text)
    }
    return buildAnnotatedString {
        tokens.forEach { token ->
            when (token) {
                is InlineToken.Plain -> append(token.text)
                is InlineToken.Bold -> {
                    val start = length
                    append(token.text)
                    addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                }
                is InlineToken.Italic -> {
                    val start = length
                    append(token.text)
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                }
                is InlineToken.Code -> {
                    val start = length
                    append(" ${token.text} ")
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg,
                            color = inlineCodeFg,
                        ),
                        start,
                        length,
                    )
                }
                is InlineToken.Strike -> {
                    val start = length
                    append(token.text)
                    addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                }
                is InlineToken.Link -> {
                    withLink(
                        LinkAnnotation.Url(
                            url = token.url,
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                            linkInteractionListener = linkInteractionListener,
                        ),
                    ) {
                        append(token.label)
                    }
                }
            }
        }
    }
}
