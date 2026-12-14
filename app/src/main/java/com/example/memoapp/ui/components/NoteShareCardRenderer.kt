package com.example.memoapp.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.widget.Toast
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.example.memoapp.R
import com.example.memoapp.data.InlineToken
import com.example.memoapp.data.MarkdownBlock
import com.example.memoapp.data.MarkdownParser
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NoteShareCardPalette(
    val backgroundColor: Int,
    val cardColor: Int,
    val textColor: Int,
    val secondaryTextColor: Int,
    val accentColor: Int,
    val dividerColor: Int,
    val tagBackgroundColor: Int,
    val tagTextColor: Int,
    val quoteBackgroundColor: Int,
    val codeBackgroundColor: Int,
    val onAccentColor: Int,
)

@Composable
fun rememberShareCardPalette(): NoteShareCardPalette {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme) {
        NoteShareCardPalette(
            backgroundColor = colorScheme.background.toArgb(),
            cardColor = colorScheme.surface.toArgb(),
            textColor = colorScheme.onSurface.toArgb(),
            secondaryTextColor = colorScheme.onSurfaceVariant.toArgb(),
            accentColor = colorScheme.primary.toArgb(),
            dividerColor = colorScheme.outlineVariant.toArgb(),
            tagBackgroundColor = colorScheme.surfaceContainerHigh.toArgb(),
            tagTextColor = colorScheme.onSurfaceVariant.toArgb(),
            quoteBackgroundColor = colorScheme.surfaceContainerLow.toArgb(),
            codeBackgroundColor = colorScheme.surfaceContainerLow.toArgb(),
            onAccentColor = colorScheme.onPrimary.toArgb(),
        )
    }
}

/**
 * 精美手帐长图渲染与分享器：
 * 将标题、时间戳、标签、Markdown 正文与待办清单渲染为高分辨率宣纸/玄墨手帐长图并写入 `cacheDir/share`。
 */
object NoteShareCardRenderer {
    internal const val CARD_WIDTH = 1080
    private const val OUTER_MARGIN = 52f
    private const val CARD_CORNER_RADIUS = 38f
    private const val INNER_PADDING_X = 64f
    private const val INNER_PADDING_TOP = 64f
    private const val INNER_PADDING_BOTTOM = 56f
    internal const val MIN_CARD_HEIGHT = 820
    internal const val MAX_BITMAP_HEIGHT = 10_000
    private const val MIN_REMAINING_BLOCK_HEIGHT = 72f
    private const val SHARE_CACHE_SUBDIR = "share"
    private const val CACHE_TTL_MS = 2 * 60 * 60 * 1000L
    internal const val TRUNCATION_BANNER_TEXT = "……全文详见白猫手帐"

    fun createDefaultPalette(isDark: Boolean = false): NoteShareCardPalette =
        if (isDark) {
            NoteShareCardPalette(
                backgroundColor = 0xFF111110.toInt(),
                cardColor = 0xFF1A1A18.toInt(),
                textColor = 0xFFF0EDE6.toInt(),
                secondaryTextColor = 0xFFB8B2A8.toInt(),
                accentColor = 0xFFEDEAE3.toInt(),
                dividerColor = 0xFF47443E.toInt(),
                tagBackgroundColor = 0xFF2C2A26.toInt(),
                tagTextColor = 0xFFC7C1B8.toInt(),
                quoteBackgroundColor = 0xFF22211E.toInt(),
                codeBackgroundColor = 0xFF23221F.toInt(),
                onAccentColor = 0xFF151513.toInt(),
            )
        } else {
            NoteShareCardPalette(
                backgroundColor = 0xFFF6F4EF.toInt(),
                cardColor = 0xFFFFFFFF.toInt(),
                textColor = 0xFF1A1917.toInt(),
                secondaryTextColor = 0xFF59554F.toInt(),
                accentColor = 0xFF1E1D1B.toInt(),
                dividerColor = 0xFFD7D1C6.toInt(),
                tagBackgroundColor = 0xFFECE9E2.toInt(),
                tagTextColor = 0xFF59554F.toInt(),
                quoteBackgroundColor = 0xFFFAF8F3.toInt(),
                codeBackgroundColor = 0xFFF6F3EC.toInt(),
                onAccentColor = 0xFFFAF8F4.toInt(),
            )
        }

    fun renderToBitmap(
        context: Context,
        title: String,
        body: String,
        updatedAt: Long,
        tags: List<TagEntity> = emptyList(),
        todos: List<TodoItemEntity> = emptyList(),
        palette: NoteShareCardPalette = createDefaultPalette(),
    ): Bitmap {
        val resolvedPalette = polishPaletteContrast(palette)
        val baseTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.lxgw_wenkai_regular)
        }.getOrNull() ?: Typeface.DEFAULT
        val contentWidth = (CARD_WIDTH - OUTER_MARGIN * 2f - INNER_PADDING_X * 2f).toInt()

        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 30f
            color = resolvedPalette.secondaryTextColor
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            isFakeBoldText = true
            textSize = 54f
            color = resolvedPalette.textColor
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 36f
            color = resolvedPalette.textColor
        }
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 34f
            color = resolvedPalette.secondaryTextColor
        }
        val codePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = 30f
            color = resolvedPalette.textColor
        }
        val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 28f
            color = resolvedPalette.tagTextColor
        }
        val sectionHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            isFakeBoldText = true
            textSize = 34f
            color = resolvedPalette.textColor
        }
        val todoDonePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 34f
            color = resolvedPalette.secondaryTextColor
            flags = flags or Paint.STRIKE_THRU_TEXT_FLAG
        }
        val todoPendingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 34f
            color = resolvedPalette.textColor
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = baseTypeface
            textSize = 27f
            color = resolvedPalette.secondaryTextColor
            alpha = 215
        }

        val drawOps = mutableListOf<CardDrawOp>()
        var cursorY = OUTER_MARGIN + INNER_PADDING_TOP
        val startX = OUTER_MARGIN + INNER_PADDING_X

        // 顶部时间戳与装饰点
        val formattedTime = formatShareCardTimestamp(updatedAt)
        val timeLayout = buildStaticLayout(formattedTime, metaPaint, contentWidth, 1.15f)
        drawOps += CardDrawOp.TextLayout(startX + 22f, cursorY, timeLayout)
        drawOps += CardDrawOp.AccentDot(startX + 7f, cursorY + timeLayout.height / 2f, 6f)
        cursorY += timeLayout.height + 24f

        // 标题
        val cleanTitle = title.trim().ifBlank { "无标题备忘录" }
        val titleLayout = buildStaticLayout(cleanTitle, titlePaint, contentWidth, 1.25f)
        drawOps += CardDrawOp.TextLayout(startX, cursorY, titleLayout)
        cursorY += titleLayout.height + 26f

        // 标签胶囊行（长标签自动省略，防止越界）
        if (tags.isNotEmpty()) {
            val pillHeight = 50f
            val pillSpacingX = 14f
            val pillSpacingY = 14f
            var pillX = startX
            var pillY = cursorY
            val maxRight = startX + contentWidth
            val maxLabelWidth = (contentWidth - 36f).coerceAtLeast(80f)
            tags.forEach { tag ->
                val rawLabel = "# ${tag.name}"
                val ellipsized = TextUtils.ellipsize(rawLabel, tagPaint, maxLabelWidth, TextUtils.TruncateAt.END).toString()
                val textW = tagPaint.measureText(ellipsized)
                val pillW = (textW + 34f).coerceAtMost(contentWidth.toFloat())
                if (pillX > startX && pillX + pillW > maxRight) {
                    pillX = startX
                    pillY += pillHeight + pillSpacingY
                }
                drawOps += CardDrawOp.TagPill(
                    rect = RectF(pillX, pillY, pillX + pillW, pillY + pillHeight),
                    label = ellipsized,
                )
                pillX += pillW + pillSpacingX
            }
            cursorY = pillY + pillHeight + 28f
        }

        // 标题下分割线
        drawOps += CardDrawOp.HorizontalLine(startX, cursorY, startX + contentWidth, 1.5f)
        cursorY += 34f

        val maxContentBottom = computeMaxContentBottom()
        var truncated = false

        // Markdown 正文渲染
        val blocks = MarkdownParser.parseBlocks(body)
        if (blocks.isNotEmpty()) {
            for (block in blocks) {
                val remaining = maxContentBottom - cursorY
                if (remaining <= MIN_REMAINING_BLOCK_HEIGHT) {
                    truncated = true
                    break
                }
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val headingSize = when (block.level) {
                            1 -> 44f
                            2 -> 40f
                            3 -> 37f
                            else -> 35f
                        }
                        val headingPaint = TextPaint(bodyPaint).apply {
                            isFakeBoldText = true
                            textSize = headingSize
                        }
                        val spannable = buildInlineSpannable(block.text, resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = headingPaint,
                            width = contentWidth,
                            lineSpacingMult = 1.26f,
                            maxHeightPx = remaining - 12f,
                        )
                        cursorY += 10f
                        drawOps += CardDrawOp.TextLayout(startX, cursorY, layout)
                        cursorY += layout.height + 18f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    is MarkdownBlock.Quote -> {
                        val innerWidth = (contentWidth - 52f).toInt().coerceAtLeast(120)
                        val spannable = buildInlineSpannable(normalizeQuoteBlockText(block.text), resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = quotePaint,
                            width = innerWidth,
                            lineSpacingMult = 1.34f,
                            maxHeightPx = remaining - 36f,
                        )
                        val boxHeight = layout.height + 30f
                        val rect = RectF(startX, cursorY, startX + contentWidth, cursorY + boxHeight)
                        drawOps += CardDrawOp.QuoteBox(rect, startX + 30f, cursorY + 15f, layout)
                        cursorY += boxHeight + 22f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    is MarkdownBlock.TaskItem -> {
                        val indent = 46f
                        val itemWidth = (contentWidth - indent).toInt().coerceAtLeast(120)
                        val itemPaint = if (block.checked) todoDonePaint else todoPendingPaint
                        val spannable = buildInlineSpannable(block.text, resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = itemPaint,
                            width = itemWidth,
                            lineSpacingMult = 1.32f,
                            maxHeightPx = remaining - 10f,
                        )
                        drawOps += CardDrawOp.CheckBoxItem(
                            boxX = startX + 2f,
                            boxY = cursorY + 8f,
                            checked = block.checked,
                            textX = startX + indent,
                            textY = cursorY,
                            layout = layout,
                        )
                        cursorY += layout.height + 18f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    is MarkdownBlock.BulletItem -> {
                        val indent = 36f
                        val itemWidth = (contentWidth - indent).toInt().coerceAtLeast(120)
                        val spannable = buildInlineSpannable(block.text, resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = bodyPaint,
                            width = itemWidth,
                            lineSpacingMult = 1.34f,
                            maxHeightPx = remaining - 10f,
                        )
                        drawOps += CardDrawOp.BulletDot(startX + 12f, cursorY + 21f, 5f)
                        drawOps += CardDrawOp.TextLayout(startX + indent, cursorY, layout)
                        cursorY += layout.height + 16f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    is MarkdownBlock.OrderedItem -> {
                        val prefixWidth = (bodyPaint.measureText(block.number) + 14f)
                            .coerceAtMost(contentWidth * 0.35f)
                        val itemWidth = (contentWidth - prefixWidth).toInt().coerceAtLeast(120)
                        val numLayout = buildStaticLayout(block.number, bodyPaint, prefixWidth.toInt().coerceAtLeast(40), 1.34f)
                        val spannable = buildInlineSpannable(block.text, resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = bodyPaint,
                            width = itemWidth,
                            lineSpacingMult = 1.34f,
                            maxHeightPx = remaining - 10f,
                        )
                        drawOps += CardDrawOp.TextLayout(startX, cursorY, numLayout)
                        drawOps += CardDrawOp.TextLayout(startX + prefixWidth, cursorY, layout)
                        cursorY += layout.height + 16f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    is MarkdownBlock.CodeBlock -> {
                        val innerWidth = (contentWidth - 48f).toInt().coerceAtLeast(120)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = block.code.ifBlank { " " },
                            paint = codePaint,
                            width = innerWidth,
                            lineSpacingMult = 1.30f,
                            maxHeightPx = remaining - 44f,
                        )
                        val boxHeight = layout.height + 38f
                        val rect = RectF(startX, cursorY, startX + contentWidth, cursorY + boxHeight)
                        drawOps += CardDrawOp.CodeBox(rect, startX + 24f, cursorY + 19f, layout)
                        cursorY += boxHeight + 22f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }

                    MarkdownBlock.Divider -> {
                        cursorY += 10f
                        drawOps += CardDrawOp.HorizontalLine(startX, cursorY, startX + contentWidth, 1.2f)
                        cursorY += 24f
                    }

                    is MarkdownBlock.Paragraph -> {
                        val spannable = buildInlineSpannable(block.text, resolvedPalette)
                        val (layout, clipped) = fitStaticLayoutWithinHeight(
                            text = spannable,
                            paint = bodyPaint,
                            width = contentWidth,
                            lineSpacingMult = 1.38f,
                            maxHeightPx = remaining - 10f,
                        )
                        drawOps += CardDrawOp.TextLayout(startX, cursorY, layout)
                        cursorY += layout.height + 22f
                        if (clipped) {
                            truncated = true
                            break
                        }
                    }
                }
            }
        }

        // 独立待办清单区块
        val orderedTodos = todos
            .sortedWith(compareBy({ it.position }, { it.id }))
            .filter { it.text.isNotBlank() }
        if (!truncated && orderedTodos.isNotEmpty()) {
            val remainingForTodos = maxContentBottom - cursorY
            if (remainingForTodos <= 130f) {
                truncated = true
            } else {
                if (blocks.isNotEmpty()) {
                    cursorY += 10f
                    drawOps += CardDrawOp.HorizontalLine(startX, cursorY, startX + contentWidth, 1.2f)
                    cursorY += 28f
                }
                val doneCount = orderedTodos.count { it.isDone }
                val todoHeaderLayout = buildStaticLayout(
                    "待办清单 · $doneCount/${orderedTodos.size}",
                    sectionHeaderPaint,
                    contentWidth,
                    1.2f,
                )
                drawOps += CardDrawOp.TextLayout(startX, cursorY, todoHeaderLayout)
                cursorY += todoHeaderLayout.height + 20f

                for (todo in orderedTodos) {
                    val remaining = maxContentBottom - cursorY
                    if (remaining <= MIN_REMAINING_BLOCK_HEIGHT) {
                        truncated = true
                        break
                    }
                    val indent = 48f
                    val itemWidth = (contentWidth - indent).toInt().coerceAtLeast(120)
                    val itemPaint = if (todo.isDone) todoDonePaint else todoPendingPaint
                    val (layout, clipped) = fitStaticLayoutWithinHeight(
                        text = todo.text.trim(),
                        paint = itemPaint,
                        width = itemWidth,
                        lineSpacingMult = 1.32f,
                        maxHeightPx = remaining - 8f,
                    )
                    drawOps += CardDrawOp.CheckBoxItem(
                        boxX = startX + 2f,
                        boxY = cursorY + 8f,
                        checked = todo.isDone,
                        textX = startX + indent,
                        textY = cursorY,
                        layout = layout,
                    )
                    cursorY += layout.height + 16f
                    if (clipped) {
                        truncated = true
                        break
                    }
                }
            }
        }

        if (truncated) {
            cursorY += 6f
            val bannerHeight = 56f
            val bannerRect = RectF(startX, cursorY, startX + contentWidth, cursorY + bannerHeight)
            drawOps += CardDrawOp.TruncationBanner(bannerRect, TRUNCATION_BANNER_TEXT)
            cursorY += bannerHeight + 18f
        }

        if (blocks.isEmpty() && orderedTodos.isEmpty()) {
            val emptyLayout = buildStaticLayout("空白手帐页", metaPaint, contentWidth, 1.25f)
            drawOps += CardDrawOp.TextLayout(startX, cursorY, emptyLayout)
            cursorY += emptyLayout.height + 24f
        }

        // 底部水印徽章
        cursorY = (cursorY + 24f).coerceAtLeast(MIN_CARD_HEIGHT - OUTER_MARGIN - INNER_PADDING_BOTTOM - 76f)
        drawOps += CardDrawOp.HorizontalLine(startX, cursorY, startX + contentWidth, 1f)
        cursorY += 26f

        val badgeText = "白猫手帐 · WhiteCat Note"
        val wordCountText = formatFooterWordCount(title, body)
        val badgeLayout = buildStaticLayout(badgeText, footerPaint, (contentWidth * 0.7f).toInt(), 1.1f)
        val countLayout = buildStaticLayout(wordCountText, footerPaint, (contentWidth * 0.3f).toInt(), 1.1f)
        val countTextWidth = footerPaint.measureText(wordCountText)
        drawOps += CardDrawOp.TextLayout(startX, cursorY, badgeLayout)
        drawOps += CardDrawOp.TextLayout(startX + contentWidth - countTextWidth, cursorY, countLayout)
        cursorY += badgeLayout.height

        val totalHeight = clampCardHeight(cursorY)

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 外层宣纸/玄墨底色
        canvas.drawColor(resolvedPalette.backgroundColor)

        // 手帐卡片本体
        val cardRect = RectF(
            OUTER_MARGIN,
            OUTER_MARGIN,
            CARD_WIDTH - OUTER_MARGIN,
            totalHeight - OUTER_MARGIN,
        )
        val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = resolvedPalette.cardColor
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = resolvedPalette.dividerColor
        }
        canvas.drawRoundRect(cardRect, CARD_CORNER_RADIUS, CARD_CORNER_RADIUS, cardFillPaint)
        canvas.drawRoundRect(cardRect, CARD_CORNER_RADIUS, CARD_CORNER_RADIUS, cardBorderPaint)

        // 绘制内部元素
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedPalette.dividerColor
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedPalette.accentColor
        }
        val tagBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedPalette.tagBackgroundColor
        }
        val quoteBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedPalette.quoteBackgroundColor
        }
        val codeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = resolvedPalette.codeBackgroundColor
        }
        val checkStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = resolvedPalette.secondaryTextColor
        }
        val checkMarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = resolvedPalette.onAccentColor
        }

        drawOps.forEach { op ->
            when (op) {
                is CardDrawOp.TextLayout -> {
                    canvas.save()
                    canvas.translate(op.x, op.y)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
                is CardDrawOp.AccentDot -> {
                    canvas.drawCircle(op.cx, op.cy, op.radius, accentPaint)
                }
                is CardDrawOp.BulletDot -> {
                    canvas.drawCircle(op.cx, op.cy, op.radius, accentPaint)
                }
                is CardDrawOp.HorizontalLine -> {
                    linePaint.strokeWidth = op.strokeWidth
                    canvas.drawLine(op.startX, op.y, op.endX, op.y, linePaint)
                }
                is CardDrawOp.TagPill -> {
                    canvas.drawRoundRect(op.rect, 999f, 999f, tagBgPaint)
                    val baseline = op.rect.centerY() - (tagPaint.descent() + tagPaint.ascent()) / 2f
                    canvas.drawText(op.label, op.rect.left + 17f, baseline, tagPaint)
                }
                is CardDrawOp.QuoteBox -> {
                    canvas.drawRoundRect(op.rect, 14f, 14f, quoteBgPaint)
                    val barRect = RectF(op.rect.left, op.rect.top, op.rect.left + 6f, op.rect.bottom)
                    canvas.drawRoundRect(barRect, 3f, 3f, accentPaint)
                    canvas.save()
                    canvas.translate(op.textX, op.textY)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
                is CardDrawOp.CodeBox -> {
                    canvas.drawRoundRect(op.rect, 16f, 16f, codeBgPaint)
                    canvas.drawRoundRect(op.rect, 16f, 16f, cardBorderPaint)
                    canvas.save()
                    canvas.translate(op.textX, op.textY)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
                is CardDrawOp.CheckBoxItem -> {
                    val boxSize = 28f
                    val boxRect = RectF(op.boxX, op.boxY, op.boxX + boxSize, op.boxY + boxSize)
                    if (op.checked) {
                        canvas.drawRoundRect(boxRect, 7f, 7f, accentPaint)
                        canvas.drawLine(
                            op.boxX + 7f,
                            op.boxY + 14.5f,
                            op.boxX + 12f,
                            op.boxY + 20f,
                            checkMarkPaint,
                        )
                        canvas.drawLine(
                            op.boxX + 12f,
                            op.boxY + 20f,
                            op.boxX + 21f,
                            op.boxY + 9f,
                            checkMarkPaint,
                        )
                    } else {
                        canvas.drawRoundRect(boxRect, 7f, 7f, checkStrokePaint)
                    }
                    canvas.save()
                    canvas.translate(op.textX, op.textY)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
                is CardDrawOp.TruncationBanner -> {
                    canvas.drawRoundRect(op.rect, 16f, 16f, tagBgPaint)
                    val textWidth = metaPaint.measureText(op.label)
                    val textX = op.rect.centerX() - textWidth / 2f
                    val baseline = op.rect.centerY() - (metaPaint.descent() + metaPaint.ascent()) / 2f
                    canvas.drawText(op.label, textX, baseline, metaPaint)
                }
            }
        }

        return bitmap
    }

    fun saveShareCardPng(
        context: Context,
        bitmap: Bitmap,
        noteId: Long,
    ): File {
        val shareDir = File(context.cacheDir, SHARE_CACHE_SUBDIR).apply { mkdirs() }
        pruneExpiredShareFiles(shareDir)
        val outFile = File(shareDir, "whitecat-note-$noteId-${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.flush()
        }
        return outFile
    }

    suspend fun renderAndShareCard(
        context: Context,
        noteId: Long,
        title: String,
        body: String,
        updatedAt: Long,
        tags: List<TagEntity>,
        todos: List<TodoItemEntity>,
        palette: NoteShareCardPalette,
    ): Uri = withContext(Dispatchers.IO) {
        val bitmap = renderToBitmap(
            context = context,
            title = title,
            body = body,
            updatedAt = updatedAt,
            tags = tags,
            todos = todos,
            palette = palette,
        )
        val file = try {
            saveShareCardPng(context, bitmap, noteId)
        } finally {
            bitmap.recycle()
        }
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }

    fun launchShareImageIntent(
        context: Context,
        imageUri: Uri,
        subject: String,
        showToastOnFailure: Boolean = true,
    ): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(subject, imageUri)
        }
        val chooser = Intent.createChooser(sendIntent, "分享精美手帐长图").apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val canResolve = runCatching {
            sendIntent.resolveActivity(context.packageManager) != null ||
                chooser.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)
        if (!canResolve) {
            if (showToastOnFailure) {
                Toast.makeText(context, "未找到可分享图片的应用", Toast.LENGTH_SHORT).show()
            }
            return false
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.onFailure {
            if (showToastOnFailure) {
                Toast.makeText(context, "未找到可分享图片的应用", Toast.LENGTH_SHORT).show()
            }
        }.getOrDefault(false)
    }

    internal fun computeMaxContentBottom(): Float =
        MAX_BITMAP_HEIGHT - OUTER_MARGIN - INNER_PADDING_BOTTOM - 210f

    internal fun clampCardHeight(contentBottomY: Float): Int =
        (contentBottomY + INNER_PADDING_BOTTOM + OUTER_MARGIN)
            .toInt()
            .coerceIn(MIN_CARD_HEIGHT, MAX_BITMAP_HEIGHT)

    internal fun formatFooterWordCount(title: String, body: String): String {
        val readingStats = MarkdownParser.computeReadingStats(body, title)
        return "共 ${readingStats.wordCount} 字"
    }

    internal fun formatShareCardTimestamp(updatedAt: Long): String =
        SimpleDateFormat("yyyy年MM月dd日 HH:mm", Locale.getDefault()).format(Date(updatedAt))

    internal fun polishPaletteContrast(palette: NoteShareCardPalette): NoteShareCardPalette {
        val isDark = ColorUtils.calculateLuminance(palette.cardColor) < 0.45
        if (!isDark) return palette
        val liftedSurface = ColorUtils.blendARGB(palette.cardColor, Color.WHITE, 0.05f)
        val refinedDivider = ColorUtils.blendARGB(palette.dividerColor, palette.textColor, 0.08f)
        return palette.copy(
            dividerColor = refinedDivider,
            quoteBackgroundColor = if (palette.quoteBackgroundColor == palette.cardColor) {
                liftedSurface
            } else {
                palette.quoteBackgroundColor
            },
            codeBackgroundColor = if (palette.codeBackgroundColor == palette.cardColor) {
                liftedSurface
            } else {
                palette.codeBackgroundColor
            },
        )
    }

    private fun pruneExpiredShareFiles(shareDir: File) {
        val cutoff = System.currentTimeMillis() - CACHE_TTL_MS
        shareDir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    private fun buildStaticLayout(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        lineSpacingMult: Float = 1f,
        spacingAdd: Float = 0f,
        maxLines: Int = Int.MAX_VALUE,
        ellipsize: TextUtils.TruncateAt? = null,
    ): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(spacingAdd, lineSpacingMult)
            .setIncludePad(false)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
                }
                if (maxLines < Int.MAX_VALUE) {
                    setMaxLines(maxLines)
                }
                if (ellipsize != null) {
                    setEllipsize(ellipsize)
                }
            }
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()

    internal fun normalizeQuoteBlockText(rawText: String): String =
        rawText.ifBlank { " " }

    internal fun computeClippedEndOffset(
        lineEnd: Int,
        textLength: Int,
    ): Int {
        if (textLength <= 0) return 0
        return lineEnd.coerceIn(1, textLength)
    }

    internal fun computeVisibleLineCount(
        maxHeightPx: Float,
        lineCount: Int,
        lineAtMaxHeight: Int,
        lineBottom: (Int) -> Int,
    ): Int {
        if (lineCount <= 0) return 0
        if (maxHeightPx <= 0f) return 1
        var visibleLines = lineAtMaxHeight.coerceIn(1, lineCount)
        while (visibleLines > 1 && lineBottom(visibleLines - 1) > maxHeightPx) {
            visibleLines--
        }
        return visibleLines
    }

    private fun fitStaticLayoutWithinHeight(
        text: CharSequence,
        paint: TextPaint,
        width: Int,
        lineSpacingMult: Float,
        maxHeightPx: Float,
    ): Pair<StaticLayout, Boolean> {
        val full = buildStaticLayout(text, paint, width, lineSpacingMult)
        if (maxHeightPx > 0f && full.height <= maxHeightPx) return full to false
        if (text.isEmpty() || full.lineCount <= 0) return full to true
        val visibleLines = computeVisibleLineCount(
            maxHeightPx = maxHeightPx,
            lineCount = full.lineCount,
            lineAtMaxHeight = if (maxHeightPx <= 0f) 1 else full.getLineForVertical(maxHeightPx.toInt().coerceAtLeast(1)),
            lineBottom = { line -> full.getLineBottom(line) },
        )
        if (visibleLines <= 0) return full to true
        val endOffset = computeClippedEndOffset(
            lineEnd = full.getLineEnd(visibleLines - 1),
            textLength = text.length,
        )
        if (endOffset <= 0) return full to true
        val clippedText = text.subSequence(0, endOffset)
        val clipped = buildStaticLayout(
            text = clippedText,
            paint = paint,
            width = width,
            lineSpacingMult = lineSpacingMult,
            maxLines = visibleLines,
            ellipsize = TextUtils.TruncateAt.END,
        )
        return clipped to true
    }

    private fun buildInlineSpannable(
        raw: String,
        palette: NoteShareCardPalette,
    ): CharSequence {
        val tokens = MarkdownParser.parseInline(raw)
        if (tokens.isEmpty()) return raw
        return SpannableStringBuilder().apply {
            tokens.forEach { token ->
                val start = length
                when (token) {
                    is InlineToken.Plain -> append(token.text)
                    is InlineToken.Bold -> {
                        append(token.text)
                        setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineToken.Italic -> {
                        append(token.text)
                        setSpan(StyleSpan(Typeface.ITALIC), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineToken.Strike -> {
                        append(token.text)
                        setSpan(StrikethroughSpan(), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineToken.Code -> {
                        append(token.text)
                        setSpan(TypefaceSpan("monospace"), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(BackgroundColorSpan(palette.codeBackgroundColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(ForegroundColorSpan(palette.accentColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    is InlineToken.Link -> {
                        append(token.label)
                        setSpan(ForegroundColorSpan(palette.accentColor), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(UnderlineSpan(), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
        }
    }

    private sealed interface CardDrawOp {
        data class TextLayout(val x: Float, val y: Float, val layout: StaticLayout) : CardDrawOp
        data class AccentDot(val cx: Float, val cy: Float, val radius: Float) : CardDrawOp
        data class BulletDot(val cx: Float, val cy: Float, val radius: Float) : CardDrawOp
        data class HorizontalLine(val startX: Float, val y: Float, val endX: Float, val strokeWidth: Float) : CardDrawOp
        data class TagPill(val rect: RectF, val label: String) : CardDrawOp
        data class QuoteBox(val rect: RectF, val textX: Float, val textY: Float, val layout: StaticLayout) : CardDrawOp
        data class CodeBox(val rect: RectF, val textX: Float, val textY: Float, val layout: StaticLayout) : CardDrawOp
        data class CheckBoxItem(
            val boxX: Float,
            val boxY: Float,
            val checked: Boolean,
            val textX: Float,
            val textY: Float,
            val layout: StaticLayout,
        ) : CardDrawOp
        data class TruncationBanner(val rect: RectF, val label: String) : CardDrawOp
    }
}
