package com.lillink.app.ui.theme

import androidx.compose.ui.graphics.Color

// --- Brand palette (approved) ---
val LilLinkOrchid = Color(0xFFF0ADD4)
val LilLinkPeach = Color(0xFFFEDCBE)
val LilLinkAqua = Color(0xFF9CD7D8)
val LilLinkPink = Color(0xFFF96CA0)
val LilLinkBlush = Color(0xFFFECDD4)

// --- Surfaces ---
val LilLinkBackground = Color(0xFFFFF7F5)
val LilLinkCardSurface = Color(0xFFFFFCFB)
val LilLinkPadSurface = Color(0xFFFFE9EC)

// --- Text and lines ---
/** Main text color. Dark enough for every pastel above. */
val LilLinkInk = Color(0xFF2D2040)
/** Secondary text. About 5.8:1 on the page background. */
val LilLinkInkMuted = Color(0xFF6B5B7B)
/** Borders of interactive controls (at least 3:1 against card surfaces). */
val LilLinkOutline = Color(0xFF8C7A9B)

/** The darker tile of the checkerboard wallpaper; the lighter tile is the page color. */
val LilLinkCheckerTile = Color(0xFFFFEFEC)

// --- Bevel edges (translucent, so one pair works on every fill) ---
/** Lit edge of a raised surface, and the far edge of a sunken one. White at 75%. */
val LilLinkBevelLight = Color(0xBFFFFFFF)
/** Shaded edge of a raised surface, and the near edge of a sunken one. Ink at 25%. */
val LilLinkBevelShade = Color(0x402D2040)

// --- Errors ---
val LilLinkError = Color(0xFFB3123F)
val LilLinkErrorContainer = Color(0xFFFFDAD6)
val LilLinkOnError = Color(0xFFFFFFFF)
