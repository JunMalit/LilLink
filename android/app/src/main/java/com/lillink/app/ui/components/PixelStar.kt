package com.lillink.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** The filled cells of the 5 x 5 pixel star, as (column, row). */
private val StarCells = listOf(
    2 to 0,
    1 to 1, 2 to 1, 3 to 1,
    0 to 2, 1 to 2, 2 to 2, 3 to 2, 4 to 2,
    1 to 3, 2 to 3, 3 to 3,
    1 to 4, 3 to 4,
)

/** The Lil Link pixel star. Decorative: it has no accessibility description. */
@Composable
fun PixelStar(size: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val cell = this.size.width / 5f
        for ((column, row) in StarCells) {
            drawRect(color, Offset(column * cell, row * cell), Size(cell, cell))
        }
    }
}
