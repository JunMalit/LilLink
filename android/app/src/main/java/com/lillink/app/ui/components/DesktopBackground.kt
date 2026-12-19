package com.lillink.app.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.lillink.app.ui.theme.LilLinkBackground
import com.lillink.app.ui.theme.LilLinkCheckerTile
import com.lillink.app.ui.theme.LilLinkSizes

/**
 * The checkerboard "desktop wallpaper". Keep text and touch targets off it: put them in windows.
 * Drawn once per layout, so it does not slow scrolling.
 */
fun Modifier.checkerBackground(
    base: Color = LilLinkBackground,
    tile: Color = LilLinkCheckerTile,
    cell: Dp = LilLinkSizes.CheckerCell,
): Modifier = drawBehind {
    drawRect(base)
    val side = cell.toPx()
    val rows = (size.height / side).toInt() + 1
    val columns = (size.width / side).toInt() + 1
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            if ((row + column) % 2 == 0) {
                drawRect(tile, Offset(column * side, row * side), Size(side, side))
            }
        }
    }
}
