package com.toranj.serviceyar.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.*

private val RadialBackground = Color(0xFFF6F7F9)
private val RadialInactive = Color(0xFFE8EAF1)
private val RadialSelected = Color(0xFF1C1E26)
private val RadialText = Color(0xFF111111)
private val RadialTicks = Color(0xFFB8BBC2)
private val RadialOrange = Color(0xFFFF9A2E)
private val RadialBlue = Color(0xFF3AA0FF)

/** Keep all menu content in this one editable model. */
data class RadialMenuSection(
    val title: String,
    val icon: String,
    val number: String,
    val caption: String,
    val subItems: List<String>
)

val serviceYarRadialSections = listOf(
    RadialMenuSection("سرویس", "⚙", "۰۸", "عملیات سرویس",
        listOf("ثبت سرویس", "سوابق", "گزارش")),
    RadialMenuSection("مشتریان", "♙", "۱۲", "مشتریان فعال",
        listOf("مشتری جدید", "لیست مشتریان", "جستجو")),
    RadialMenuSection("خودروها", "🚘", "۲۴", "خودروهای ثبت‌شده",
        listOf("ثبت خودرو", "مشخصات", "سوابق")),
    RadialMenuSection("مالی", "◇", "۰۶", "تراکنش‌های مالی",
        listOf("دریافت", "پرداخت", "گزارش مالی")),
    RadialMenuSection("گزارشات", "▤", "۱۵", "گزارش‌های سیستم",
        listOf("روزانه", "ماهانه", "خروجی")),
    RadialMenuSection("تنظیمات", "⚙", "۰۳", "تنظیمات برنامه",
        listOf("عمومی", "امنیت", "درباره ما"))
)

private data class RadialSegment(
    val index: Int,
    val start: Float,
    val sweep: Float
)

private fun normAngle(angle: Float) = (angle % 360f + 360f) % 360f

private fun angleDelta(a: Float, b: Float): Float =
    (a - b + 540f) % 360f - 180f

private fun polar(center: Offset, radius: Float, angle: Float): Offset {
    val r = Math.toRadians(angle.toDouble())
    return Offset(
        center.x + radius * cos(r).toFloat(),
        center.y + radius * sin(r).toFloat()
    )
}

private fun makeSegments(selected: Int, count: Int): List<RadialSegment> {
    if (count == 0) return emptyList()
    val gap = 5f
    val available = 360f - gap * count
    val weights = (0 until count).map { index ->
        val d = minOf(
            (index - selected + count) % count,
            (selected - index + count) % count
        )
        when (d) { 0 -> 1.55f; 1 -> 1.22f; else -> 1f }
    }
    val total = weights.sum()
    val selectedSweep = available * weights[selected] / total
    var angle = -90f - selectedSweep / 2f
    return (0 until count).map { position ->
        val index = (selected + position) % count
        val sweep = available * weights[index] / total
        RadialSegment(index, angle, sweep).also { angle += sweep + gap }
    }
}

private fun drawRadialText(
    canvas: android.graphics.Canvas,
    text: String,
    x: Float,
    y: Float,
    paint: Paint,
    rotation: Float = 0f
) {
    canvas.save()
    canvas.rotate(rotation, x, y)
    canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
    canvas.restore()
}

/**
 * A self-contained radial menu for ServiceYar.
 * Place it inside a square Box; callbacks are intended for app navigation.
 */
@Composable
fun RadialServiceMenu(
    modifier: Modifier = Modifier,
    sections: List<RadialMenuSection> = serviceYarRadialSections,
    fontTypeface: Typeface? = null,
    initialSelection: Int = 0,
    onSectionSelected: (RadialMenuSection) -> Unit = {},
    onSubItemSelected: (RadialMenuSection, String) -> Unit = { _, _ -> }
) {
    require(sections.isNotEmpty()) { "Radial menu needs at least one section." }
    require(sections.all { it.subItems.isNotEmpty() }) {
        "Each section needs at least one sub-item."
    }

    var selectedIndex by remember(sections) {
        mutableIntStateOf(initialSelection.coerceIn(0, sections.lastIndex))
    }
    var selectedSubIndex by remember { mutableIntStateOf(0) }
    var rotation by remember { mutableFloatStateOf(0f) }
    val animatedRotation by animateFloatAsState(
        rotation,
        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "radialRotation"
    )
    val haptic = LocalHapticFeedback.current
    val selected = sections[selectedIndex]
    val segments = remember(selectedIndex, sections.size) {
        makeSegments(selectedIndex, sections.size)
    }

    fun chooseSection(index: Int) {
        if (index in sections.indices && index != selectedIndex) {
            selectedIndex = index
            selectedSubIndex = 0
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSectionSelected(sections[index])
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(sections, selectedIndex, animatedRotation) {
                    detectTapGestures { point ->
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val dx = point.x - center.x
                        val dy = point.y - center.y
                        val distance = hypot(dx, dy)
                        val angle = normAngle(
                            Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
                        )
                        val unit = minOf(size.width, size.height) / 360f
                        if (distance < 55f * unit) return@detectTapGestures

                        if (distance > 119f * unit) {
                            val options = selected.subItems.take(3)
                            val local = normAngle(angle - animatedRotation)
                            val idx = options.indices.minByOrNull {
                                abs(angleDelta(local, -30f + it * 120f))
                            } ?: 0
                            selectedSubIndex = idx
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSubItemSelected(selected, options[idx])
                        } else {
                            val local = normAngle(angle - animatedRotation)
                            segments.firstOrNull {
                                normAngle(local - it.start) <= it.sweep
                            }?.let { chooseSection(it.index) }
                        }
                    }
                }
                .pointerInput(sections, selectedIndex) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val previous = change.position - drag
                        val oldAngle = Math.toDegrees(
                            atan2(previous.y - center.y, previous.x - center.x).toDouble()
                        ).toFloat()
                        val newAngle = Math.toDegrees(
                            atan2(change.position.y - center.y, change.position.x - center.x).toDouble()
                        ).toFloat()
                        rotation += angleDelta(newAngle, oldAngle)

                        // Select the segment that crosses the fixed top marker.
                        val marker = normAngle(-90f - rotation)
                        val current = makeSegments(selectedIndex, sections.size)
                        current.firstOrNull {
                            normAngle(marker - it.start) <= it.sweep
                        }?.let { chooseSection(it.index) }
                    }
                }
        ) {
            val unit = minOf(size.width, size.height) / 360f
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = 98f * unit
            val outerRing = 135f * unit

            drawRect(RadialBackground)

            // Fine outer ticks.
            repeat(120) { i ->
                val angle = -90f + i * 3f + animatedRotation
                val major = i % 10 == 0
                val medium = i % 5 == 0
                val start = 151f * unit
                val length = when { major -> 10f; medium -> 7f; else -> 3.5f } * unit
                drawLine(
                    RadialTicks.copy(alpha = if (major) .9f else .52f),
                    polar(center, start, angle),
                    polar(center, start + length, angle),
                    strokeWidth = if (major) 1.4f * unit else .8f * unit,
                    cap = StrokeCap.Round
                )
            }

            drawCircle(
                RadialTicks.copy(alpha = .5f),
                outerRing,
                center,
                style = Stroke(1f * unit)
            )

            // Main donut segments with separate rounded ends.
            segments.forEach { segment ->
                val active = segment.index == selectedIndex
                drawArc(
                    color = if (active) RadialSelected else RadialInactive,
                    startAngle = segment.start + animatedRotation,
                    sweepAngle = segment.sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(
                        width = (if (active) 43f else 34f) * unit,
                        cap = StrokeCap.Round
                    )
                )

                val middle = segment.start + segment.sweep / 2f + animatedRotation
                val p = polar(center, radius, middle)
                val section = sections[segment.index]

                drawIntoCanvas { c ->
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = (if (active) Color.White else RadialText).toArgb()
                        textAlign = Paint.Align.CENTER
                        typeface = fontTypeface ?: Typeface.create(
                            "sans-serif-medium", Typeface.NORMAL
                        )
                    }
                    var tangent = middle + 90f
                    if (tangent > 90f && tangent < 270f) tangent += 180f

                    paint.textSize = (if (active) 17f else 15f) * unit
                    drawRadialText(c.nativeCanvas, section.icon, p.x, p.y, paint, tangent)

                    if (active) {
                        paint.textSize = 10.5f * unit
                        drawRadialText(
                            c.nativeCanvas, section.title, p.x,
                            p.y + 13f * unit, paint, tangent
                        )
                    }
                }
            }

            // Three outer sub-items and their rotated labels.
            selected.subItems.take(3).forEachIndexed { index, item ->
                val angle = -30f + index * 120f + animatedRotation
                val point = polar(center, outerRing, angle)
                val active = index == selectedSubIndex

                if (active) {
                    drawCircle(RadialOrange.copy(alpha = .20f), 25f * unit, point)
                    drawCircle(RadialBlue.copy(alpha = .16f), 19f * unit, point)
                }
                drawCircle(
                    if (active) RadialSelected else RadialInactive,
                    (if (active) 15f else 11f) * unit,
                    point
                )

                val label = polar(center, 151f * unit, angle)
                drawIntoCanvas { c ->
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = (if (active) RadialSelected else Color(0xFF777B85)).toArgb()
                        textAlign = Paint.Align.CENTER
                        textSize = 10f * unit
                        typeface = fontTypeface ?: Typeface.create(
                            "sans-serif-medium", Typeface.NORMAL
                        )
                    }
                    var tangent = angle + 90f
                    if (tangent > 90f && tangent < 270f) tangent += 180f
                    drawRadialText(c.nativeCanvas, item, label.x, label.y, paint, tangent)
                }
            }

            // Center disc and soft shadow.
            drawCircle(
                Color.Black.copy(alpha = .075f),
                56f * unit,
                Offset(center.x, center.y + 3f * unit)
            )
            drawCircle(Color.White, 54f * unit, center)

            drawIntoCanvas { c ->
                val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = RadialSelected.toArgb()
                    textAlign = Paint.Align.CENTER
                    textSize = 33f * unit
                    typeface = fontTypeface ?: Typeface.create(
                        "sans-serif-medium", Typeface.NORMAL
                    )
                }
                drawRadialText(
                    c.nativeCanvas, selected.number,
                    center.x, center.y - 7f * unit, numberPaint
                )

                val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color(0xFF858891).toArgb()
                    textAlign = Paint.Align.CENTER
                    textSize = 9f * unit
                    typeface = fontTypeface ?: Typeface.create(
                        "sans-serif", Typeface.NORMAL
                    )
                }
                drawRadialText(
                    c.nativeCanvas, selected.caption,
                    center.x, center.y + 20f * unit, captionPaint
                )
            }
        }
    }
}

@Preview(
    name = "ServiceYar radial menu",
    showBackground = true,
    backgroundColor = 0xFFF6F7F9,
    widthDp = 400,
    heightDp = 460
)
@Composable
private fun RadialServiceMenuPreview() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        RadialServiceMenu(Modifier.size(350.dp))
    }
}
