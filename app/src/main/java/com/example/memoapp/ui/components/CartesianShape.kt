package com.example.memoapp.ui.components

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

val MemoCardShape: Shape = CartesianCurveShape(18.dp)
val MemoDialogShape: Shape = CartesianCurveShape(22.dp)
val MemoPillShape: Shape = CircleShape
val MemoInputShape: Shape = CartesianCurveShape(14.dp)
val MemoCompactInputShape: Shape = CartesianCurveShape(12.dp)
val MemoBodyInputShape: Shape = CartesianCurveShape(18.dp)

/**
 * 基于超椭圆（Superellipse）曲线的连续圆角形状，
 * 视觉曲率过渡比标准圆弧更自然克制，强化卡片与浮层的精致感。
 */
class CartesianCurveShape(
    private val radius: Dp,
    private val exponent: Double = 4.0,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radiusPx = with(density) { radius.toPx() }
            .coerceAtMost(min(size.width, size.height) / 2f)
        val path = Path().apply {
            moveTo(radiusPx, 0f)
            lineTo(size.width - radiusPx, 0f)
            addCartesianCorner(size.width - radiusPx, radiusPx, -PI / 2, 0.0, radiusPx, exponent)
            lineTo(size.width, size.height - radiusPx)
            addCartesianCorner(size.width - radiusPx, size.height - radiusPx, 0.0, PI / 2, radiusPx, exponent)
            lineTo(radiusPx, size.height)
            addCartesianCorner(radiusPx, size.height - radiusPx, PI / 2, PI, radiusPx, exponent)
            lineTo(0f, radiusPx)
            addCartesianCorner(radiusPx, radiusPx, PI, 3 * PI / 2, radiusPx, exponent)
            close()
        }
        return Outline.Generic(path)
    }
}

private fun Path.addCartesianCorner(
    centerX: Float,
    centerY: Float,
    startAngle: Double,
    endAngle: Double,
    radius: Float,
    exponent: Double,
) {
    val steps = 14
    val power = 2.0 / exponent
    for (step in 1..steps) {
        val angle = startAngle + (endAngle - startAngle) * step / steps
        val x = centerX + radius * signedPower(cos(angle), power).toFloat()
        val y = centerY + radius * signedPower(sin(angle), power).toFloat()
        lineTo(x, y)
    }
}

private fun signedPower(value: Double, power: Double): Double =
    if (value < 0.0) -abs(value).pow(power) else value.pow(power)

fun formatShortTime(timeMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMillis))

fun formatFullTime(timeMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timeMillis))

fun formatCompactTime(timeMillis: Long): String {
    val nowCal = Calendar.getInstance()
    val targetCal = Calendar.getInstance().apply { timeInMillis = timeMillis }
    val pattern = if (nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR)) {
        "MM/dd HH:mm"
    } else {
        "yyyy/MM/dd HH:mm"
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timeMillis))
}
