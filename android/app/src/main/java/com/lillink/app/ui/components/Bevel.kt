package com.lillink.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lillink.app.ui.theme.LilLinkBevelLight
import com.lillink.app.ui.theme.LilLinkBevelShade
import com.lillink.app.ui.theme.LilLinkSizes

/**
 * The shared "90s desktop" edge treatments (docs/DESIGN_SYSTEM.md): raised and sunken bevels, a
 * hard shadow, and the dotted focus rectangle. They only draw; they never change layout or touch
 * handling, so any component can use them.
 */
enum class BevelStyle {
    /** Lit top and left edges, shaded bottom and right: a button standing out of the page. */
    Raised,

    /** The reverse: a well, a text field, or a button that is being pressed. */
    Sunken,
}

private val FocusDash = 2.dp
private val FocusStroke = 1.dp

/**
 * Draws a mitered two-tone edge just inside the bounds, above the content. Apply it after the
 * background and clip so the edges follow the shape.
 */
fun Modifier.bevel(
    style: BevelStyle,
    width: Dp = LilLinkSizes.BevelWidth,
    light: Color = LilLinkBevelLight,
    shade: Color = LilLinkBevelShade,
): Modifier = drawWithContent {
    drawContent()
    val w = width.toPx()
    val right = size.width
    val bottom = size.height
    if (right <= 2 * w || bottom <= 2 * w) return@drawWithContent

    val topLeft = Path().apply {
        moveTo(0f, 0f)
        lineTo(right, 0f)
        lineTo(right - w, w)
        lineTo(w, w)
        lineTo(w, bottom - w)
        lineTo(0f, bottom)
        close()
    }
    val bottomRight = Path().apply {
        moveTo(right, bottom)
        lineTo(0f, bottom)
        lineTo(w, bottom - w)
        lineTo(right - w, bottom - w)
        lineTo(right - w, w)
        lineTo(right, 0f)
        close()
    }
    drawPath(topLeft, if (style == BevelStyle.Raised) light else shade)
    drawPath(bottomRight, if (style == BevelStyle.Raised) shade else light)
}

/**
 * Draws [shape] in [color] behind the content, moved [offset] right and down, with no blur.
 * It paints outside the bounds and does not affect layout, so leave room for it.
 */
fun Modifier.hardShadow(
    shape: Shape,
    color: Color,
    offset: Dp = LilLinkSizes.ShadowOffset,
): Modifier = drawBehind {
    val shift = offset.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(shift, shift) { drawOutline(outline, color) }
}

/** The classic dotted focus rectangle, drawn inside the control. Does nothing unless [visible]. */
fun Modifier.dottedFocusRing(
    visible: Boolean,
    color: Color,
    inset: Dp = LilLinkSizes.FocusRingInset,
): Modifier = if (!visible) {
    this
} else {
    drawWithContent {
        drawContent()
        val edge = inset.toPx()
        if (size.width > 2 * edge && size.height > 2 * edge) {
            val dash = FocusDash.toPx()
            drawRect(
                color = color,
                topLeft = Offset(edge, edge),
                size = Size(size.width - 2 * edge, size.height - 2 * edge),
                style = Stroke(
                    width = FocusStroke.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                ),
            )
        }
    }
}
