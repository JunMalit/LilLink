package com.lillink.app.ui.theme

import androidx.compose.ui.unit.dp

object LilLinkSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

object LilLinkSizes {
    /** Smallest comfortable touch target (Material guideline: 48 dp). */
    val MinTouchTarget = 48.dp
    val ButtonHeight = 52.dp
    /** Ink outline of buttons, windows, fields and chips (design decision P2). */
    val ButtonBorder = 2.dp
    val CardBorder = 1.5.dp

    /** Width of the light and shaded edges drawn just inside a raised or sunken surface. */
    val BevelWidth = 2.dp
    /** How far the hard (unblurred) shadow of a raised surface is offset right and down. */
    val ShadowOffset = 4.dp
    /** Distance of the dotted keyboard-focus rectangle from the edge of a control. */
    val FocusRingInset = 5.dp

    /** Window title bars: normal, and the larger one used by the logo window. */
    val TitleBarHeight = 34.dp
    val TitleBarHeightLarge = 42.dp
    val FieldHeight = 52.dp
    val StripeHeight = 12.dp
    /** One square of the checkerboard wallpaper. */
    val CheckerCell = 16.dp

    /** Height of the textless left/right click strip under the pad (thinner than a button). */
    val ClickStripHeight = 48.dp
}
