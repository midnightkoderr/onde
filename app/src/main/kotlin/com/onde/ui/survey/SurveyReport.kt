package com.onde.ui.survey

import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onde.data.SurveyPointWithNearby
import com.onde.heatmap.ColorRamp
import com.onde.heatmap.RoamingZone
import com.onde.plan.FloorPlan
import com.onde.ui.canvas.Viewport
import kotlin.math.ceil
import kotlin.math.max

/** Longer side of the floor plan in the report. */
private const val PLAN_SIDE_PX = 2400f

/** Keeps the text readable next to a tall, narrow plan. */
private const val MIN_WIDTH_PX = 1400f

/** The report is laid out like a screen of this width, so pins and text keep their proportions. */
private const val WIDTH_DP = 480f

private val Margin = 16.dp
private val MainColor = Color(0xFFE6E6E6)
private val DetailColor = Color(0xFFB0B0B0)
private val BorderColor = Color(0xFF5C5C5C)
private val TitleStyle = TextStyle(color = MainColor, fontSize = 22.sp, fontWeight = FontWeight.Medium)
private val DetailStyle = TextStyle(color = DetailColor, fontSize = 14.sp)

/** The texts around the floor plan. */
class ReportText(
    val title: String,
    val details: String,
    /** Both ends of the color scale. Null for roaming zones. */
    val scaleEnds: Pair<String, String>?,
    val stats: List<String>,
)

class ReportSurvey(
    val planSize: Size,
    val plan: FloorPlan,
    val points: List<SurveyPointWithNearby>,
    val heatmap: HeatmapImage,
    val display: DisplaySettings,
)

/** A part of the report. [draw] gets the vertical position where it starts. */
private class Block(val height: Float, val draw: DrawScope.(top: Float) -> Unit)

/** Title, floor plan with heatmap and pins, legend and statistics on one image. */
fun renderReport(text: ReportText, survey: ReportSurvey, fonts: FontFamily.Resolver): Bitmap {
    val planScale = PLAN_SIDE_PX / max(survey.planSize.width, survey.planSize.height)
    val planArea = survey.planSize * planScale
    val width = max(planArea.width, MIN_WIDTH_PX)
    val density = Density(width / WIDTH_DP)
    val measurer = TextMeasurer(fonts, density, LayoutDirection.Ltr)
    val margin = with(density) { Margin.toPx() }

    fun line(value: String, style: TextStyle): Block {
        val layout = measurer.measure(value, style, constraints = Constraints(maxWidth = (width - 2 * margin).toInt()))
        return Block(layout.size.height.toFloat()) { top -> drawText(layout, topLeft = Offset(margin, top)) }
    }

    fun gap(size: Dp) = Block(with(density) { size.toPx() }) {}

    val scaleEnds = text.scaleEnds
    val legend = if (scaleEnds != null) {
        listOf(scaleBlock(measurer, scaleEnds, survey.display.heatmap.ramp, width, margin))
    } else {
        survey.heatmap.layer.zones.map { zoneBlock(measurer, it, margin) }
    }
    val drawable = survey.withSoftwarePlan()
    val blocks = buildList {
        add(gap(Margin))
        add(line(text.title, TitleStyle))
        add(line(text.details, DetailStyle))
        add(gap(Margin))
        add(Block(planArea.height) { top -> drawPlan(drawable, planScale, Offset((width - planArea.width) / 2, top)) })
        add(gap(Margin))
        addAll(legend)
        add(gap(8.dp))
        text.stats.forEach { add(line(it, DetailStyle)) }
        add(gap(Margin))
    }

    val size = Size(width, ceil(blocks.sumOf { it.height.toDouble() }).toFloat())
    val report = Bitmap.createBitmap(size.width.toInt(), size.height.toInt(), Bitmap.Config.ARGB_8888)
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(report.asImageBitmap()), size) {
        drawRect(Color.Black)
        var top = 0f
        for (block in blocks) {
            block.draw(this, top)
            top += block.height
        }
    }
    return report
}

private fun DrawScope.drawPlan(survey: ReportSurvey, scale: Float, topLeft: Offset) {
    val view = Viewport(scale, rotation = 0f, offset = topLeft)
    drawSurvey(
        view = view,
        size = survey.planSize,
        plan = survey.plan,
        heatmap = survey.heatmap,
        contours = survey.heatmap.contoursOn(survey.planSize),
        display = survey.display,
    )
    for ((point) in survey.points) {
        drawPin(view.toScreen(point.on(survey.planSize)), pinColor(point, survey.display.heatmap.ramp), isLarge = false)
    }
    drawRect(BorderColor, topLeft, survey.planSize * scale, style = Stroke(1.dp.toPx()))
}

private fun scaleBlock(
    measurer: TextMeasurer,
    ends: Pair<String, String>,
    ramp: ColorRamp,
    width: Float,
    margin: Float,
): Block {
    val worst = measurer.measure(ends.first, DetailStyle)
    val best = measurer.measure(ends.second, DetailStyle)
    val height = worst.size.height.toFloat()
    return Block(height) { top ->
        val space = 8.dp.toPx()
        val bar = 10.dp.toPx()
        val start = margin + worst.size.width + space
        val end = width - margin - best.size.width - space
        drawText(worst, topLeft = Offset(margin, top))
        drawText(best, topLeft = Offset(end + space, top))
        drawRoundRect(
            brush = Brush.horizontalGradient(rampColors(ramp), startX = start, endX = end),
            topLeft = Offset(start, top + (height - bar) / 2),
            size = Size(end - start, bar),
            cornerRadius = CornerRadius(bar / 2),
        )
    }
}

private fun zoneBlock(measurer: TextMeasurer, zone: RoamingZone, margin: Float): Block {
    val name = measurer.measure(zone.bssid, DetailStyle)
    return Block(name.size.height.toFloat()) { top ->
        val radius = 5.dp.toPx()
        drawCircle(Color(zone.color), radius, Offset(margin + radius, top + name.size.height / 2f))
        drawText(name, topLeft = Offset(margin + radius * 2 + 8.dp.toPx(), top))
    }
}

/** Plans are loaded into graphics memory, which can't be drawn onto a normal bitmap. */
private fun ReportSurvey.withSoftwarePlan(): ReportSurvey {
    val image = (plan as? FloorPlan.Image)?.bitmap?.asAndroidBitmap() ?: return this
    if (image.config != Bitmap.Config.HARDWARE) return this
    val copy = image.copy(Bitmap.Config.ARGB_8888, false)
    return ReportSurvey(planSize, FloorPlan.Image(copy.asImageBitmap()), points, heatmap, display)
}
