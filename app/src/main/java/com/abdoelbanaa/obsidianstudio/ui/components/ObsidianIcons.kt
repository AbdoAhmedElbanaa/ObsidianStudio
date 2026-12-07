package com.abdoelbanaa.obsidianstudio.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object ObsidianIcons {

    private fun icon(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.NonZero) {
                parsePath(pathData)
            }
        }.build()

    // Simple SVG path parser for M, m, L, l, H, h, V, v, C, c, Q, q, Z, z
    private fun androidx.compose.ui.graphics.vector.PathBuilder.parsePath(d: String) {
        val tokens = Regex("[a-zA-Z]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = ' '
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
                if (cmd == 'Z' || cmd == 'z') {
                    close()
                    continue
                }
            }
            when (cmd) {
                'M' -> { moveTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2; cmd = 'L' }
                'm' -> { moveToRelative(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2; cmd = 'l' }
                'L' -> { lineTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2 }
                'l' -> { lineToRelative(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2 }
                'H' -> { horizontalLineTo(tokens[i].toFloat()); i += 1 }
                'h' -> { horizontalLineToRelative(tokens[i].toFloat()); i += 1 }
                'V' -> { verticalLineTo(tokens[i].toFloat()); i += 1 }
                'v' -> { verticalLineToRelative(tokens[i].toFloat()); i += 1 }
                'C' -> {
                    curveTo(
                        tokens[i].toFloat(), tokens[i + 1].toFloat(),
                        tokens[i + 2].toFloat(), tokens[i + 3].toFloat(),
                        tokens[i + 4].toFloat(), tokens[i + 5].toFloat()
                    )
                    i += 6
                }
                'c' -> {
                    curveToRelative(
                        tokens[i].toFloat(), tokens[i + 1].toFloat(),
                        tokens[i + 2].toFloat(), tokens[i + 3].toFloat(),
                        tokens[i + 4].toFloat(), tokens[i + 5].toFloat()
                    )
                    i += 6
                }
                'Q' -> {
                    quadTo(tokens[i].toFloat(), tokens[i + 1].toFloat(), tokens[i + 2].toFloat(), tokens[i + 3].toFloat())
                    i += 4
                }
                'q' -> {
                    quadToRelative(tokens[i].toFloat(), tokens[i + 1].toFloat(), tokens[i + 2].toFloat(), tokens[i + 3].toFloat())
                    i += 4
                }
                else -> i++
            }
        }
    }

    val ObsidianCrystal: ImageVector by lazy {
        icon("ObsidianCrystal", "M12 2 L20 7.5 L18.2 17.5 L12 22 L5.8 17.5 L4 7.5 Z M12 8 L9 12 L12 16 L15 12 Z")
    }

    val Dashboard: ImageVector by lazy {
        icon("Dashboard", "M3 13 h8 V3 H3 v10 Z M3 21 h8 v-6 H3 v6 Z M13 21 h8 V11 h-8 v10 Z M13 3 v6 h8 V3 h-8 Z")
    }

    val Tune: ImageVector by lazy {
        icon("Tune", "M3 17 v2 h6 v-2 H3 Z M3 5 v2 h10 V5 H3 Z M13 21 v-2 h8 v-2 h-8 v-2 h-2 v6 h2 Z M7 9 v2 H3 v2 h4 v2 h2 V9 H7 Z M21 13 v-2 H11 v2 h10 Z M15 9 h2 V7 h4 V5 h-4 V3 h-2 v6 Z")
    }

    val Cpu: ImageVector by lazy {
        icon("Cpu", "M9 3 h2 v2 H9 V3 Z M13 3 h2 v2 h-2 V3 Z M9 19 h2 v2 H9 v-2 Z M13 19 h2 v2 h-2 v-2 Z M3 9 h2 v2 H3 V9 Z M3 13 h2 v2 H3 v-2 Z M19 9 h2 v2 h-2 V9 Z M19 13 h2 v2 h-2 v-2 Z M6 6 h12 v12 H6 V6 Z M8 8 v8 h8 V8 H8 Z M10 10 h4 v4 h-4 v-4 Z")
    }

    val Gpu: ImageVector by lazy {
        icon("Gpu", "M4 6 h16 v12 H4 V6 Z M6 8 v8 h12 V8 H6 Z M9 10 h6 v4 H9 v-4 Z M2 9 h2 v2 H2 V9 Z M2 13 h2 v2 H2 v-2 Z M20 9 h2 v2 h-2 V9 Z M20 13 h2 v2 h-2 v-2 Z")
    }

    val Memory: ImageVector by lazy {
        icon("Memory", "M3 7 h18 v10 H3 V7 Z M5 9 v6 h14 V9 H5 Z M7 10 h2 v4 H7 v-4 Z M11 10 h2 v4 h-2 v-4 Z M15 10 h2 v4 h-2 v-4 Z M6 17 h2 v2 H6 v-2 Z M11 17 h2 v2 h-2 v-2 Z M16 17 h2 v2 h-2 v-2 Z")
    }

    val Battery: ImageVector by lazy {
        icon("Battery", "M15.67 4 H14 V2 h-4 v2 H8.33 C7.6 4 7 4.6 7 5.33 v15.33 C7 21.4 7.6 22 8.33 22 h7.33 C16.4 22 17 21.4 17 20.67 V5.33 C17 4.6 16.4 4 15.67 4 Z M11 20 v-5.5 H9 L13 7 v5.5 h2 L11 20 Z")
    }

    val Thermal: ImageVector by lazy {
        icon("Thermal", "M13.5 2 C13.5 2 18 6.5 18 11.5 C18 15.6 15.3 19 12 19 C8.7 19 6 15.6 6 11.5 C6 9 7.3 6.8 9 5.5 C8.8 7.5 9.8 9 11 9.5 C10.5 7 11.5 4.2 13.5 2 Z M12 17 C13.8 17 15 15.5 15 13.5 C15 12 14.2 10.6 13 9.7 C12.8 11.2 11.8 12.2 10.7 12.6 C10.2 13.3 9.8 14 9.8 14.8 C9.8 16.1 10.8 17 12 17 Z")
    }

    val Display: ImageVector by lazy {
        icon("Display", "M12 3 C7 3 3 7 3 12 C3 17 7 21 12 21 C13.1 21 14 20.1 14 19 C14 18.5 13.8 18 13.5 17.7 C13.2 17.3 13 16.9 13 16.4 C13 15.3 13.9 14.4 15 14.4 H17 C19.8 14.4 22 12.2 22 9.4 C22 5.8 17.5 3 12 3 Z M6.5 12 C5.7 12 5 11.3 5 10.5 C5 9.7 5.7 9 6.5 9 C7.3 9 8 9.7 8 10.5 C8 11.3 7.3 12 6.5 12 Z M9.5 8 C8.7 8 8 7.3 8 6.5 C8 5.7 8.7 5 9.5 5 C10.3 5 11 5.7 11 6.5 C11 7.3 10.3 8 9.5 8 Z M14.5 8 C13.7 8 13 7.3 13 6.5 C13 5.7 13.7 5 14.5 5 C15.3 5 16 5.7 16 6.5 C16 7.3 15.3 8 14.5 8 Z M17.5 12 C16.7 12 16 11.3 16 10.5 C16 9.7 16.7 9 17.5 9 C18.3 9 19 9.7 19 10.5 C19 11.3 18.3 12 17.5 12 Z")
    }

    val Haptics: ImageVector by lazy {
        icon("Haptics", "M7 4 h10 v16 H7 V4 Z M9 6 v12 h6 V6 H9 Z M3 8 h2 v8 H3 V8 Z M0 10 h2 v4 H0 v-4 Z M19 8 h2 v8 h-2 V8 Z M22 10 h2 v4 h-2 v-4 Z")
    }

    val Storage: ImageVector by lazy {
        icon("Storage", "M4 4 h16 v6 H4 V4 Z M6 6 v2 h2 V6 H6 Z M4 14 h16 v6 H4 v-6 Z M6 16 v2 h2 v-2 H6 Z")
    }

    val Network: ImageVector by lazy {
        icon("Network", "M12 4 C7.3 4 3.1 5.9 0 9 L12 21 L24 9 C20.9 5.9 16.7 4 12 4 Z M12 17.5 L3.8 9.3 C6.1 7.5 8.9 6.5 12 6.5 C15.1 6.5 17.9 7.5 20.2 9.3 L12 17.5 Z")
    }

    val Shield: ImageVector by lazy {
        icon("Shield", "M12 2 L4 5 v6.1 C4 16.1 7.4 20.8 12 22 C16.6 20.8 20 16.1 20 11.1 V5 L12 2 Z M10.5 15.5 L7.5 12.5 L8.9 11.1 L10.5 12.7 L15.1 8.1 L16.5 9.5 L10.5 15.5 Z")
    }

    val Profiles: ImageVector by lazy {
        icon("Profiles", "M12 2 L2 7 L12 12 L22 7 L12 2 Z M2 12 L12 17 L22 12 L20 11 L12 15 L4 11 L2 12 Z M2 17 L12 22 L22 17 L20 16 L12 20 L4 16 L2 17 Z")
    }

    val Report: ImageVector by lazy {
        icon("Report", "M6 2 h8 l6 6 v14 H6 V2 Z M13 4 v5 h5 L13 4 Z M8 13 h8 v2 H8 v-2 Z M8 17 h8 v2 H8 v-2 Z M8 9 h3 v2 H8 V9 Z")
    }

    val Terminal: ImageVector by lazy {
        icon("Terminal", "M3 4 h18 v16 H3 V4 Z M5 6 v12 h14 V6 H5 Z M7 9 l3 3 l-3 3 l1.4 1.4 l4.4 -4.4 l-4.4 -4.4 L7 9 Z M12 15 h5 v2 h-5 v-2 Z")
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt", "M13 2 L4 14 h6 l-1 8 l9 -12 h-6 l1 -8 Z")
    }

    val Rocket: ImageVector by lazy {
        icon("Rocket", "M12 2 C15.5 5 17 9 17 13 L19 15 v3 h-3 l-2 -2 h-4 l-2 2 H5 v-3 l2 -2 C7 9 8.5 5 12 2 Z M12 7 C10.9 7 10 7.9 10 9 C10 10.1 10.9 11 12 11 C13.1 11 14 10.1 14 9 C14 7.9 13.1 7 12 7 Z")
    }

    val Code: ImageVector by lazy {
        icon("Code", "M8.7 16.3 L4.4 12 L8.7 7.7 L7.3 6.3 L1.6 12 L7.3 17.7 L8.7 16.3 Z M15.3 16.3 L19.6 12 L15.3 7.7 L16.7 6.3 L22.4 12 L16.7 17.7 L15.3 16.3 Z M13.5 5 L10.5 19 h-1.9 L11.6 5 h1.9 Z")
    }

    val Leaf: ImageVector by lazy {
        icon("Leaf", "M17 8 C8 10 5.9 16.2 3.8 21.3 L5.7 22 C6.4 20.4 7.3 18.8 8.5 17.5 C10.4 18.5 12.8 18.6 15.2 17.5 C19.2 15.7 21 11 21 4 C16 4 12.3 5 9.8 7.2 C7.3 9.4 6.2 12.4 6 15.2 C8.4 12.4 11.8 10 17 8 Z")
    }

    val AiBrain: ImageVector by lazy {
        icon("AiBrain", "M12 2 L14.4 8.6 L21 11 L14.4 13.4 L12 20 L9.6 13.4 L3 11 L9.6 8.6 L12 2 Z M19 15 L20.1 17.9 L23 19 L20.1 20.1 L19 23 L17.9 20.1 L15 19 L17.9 17.9 L19 15 Z")
    }

    val Wakelock: ImageVector by lazy {
        icon(
            "Wakelock",
            "M12.5 3 C7.8 3 4 6.8 4 11.5 C4 16.2 7.8 20 12.5 20 C15.4 20 18 18.5 19.5 16.2 C18.5 16.6 17.4 16.8 16.2 16.8 C12.2 16.8 9 13.6 9 9.6 C9 6.9 10.5 4.5 12.7 3.1 C12.6 3.0 12.5 3.0 12.5 3 Z M16 4 h5 v1.6 L17.8 9 H21 v1.6 h-5 V9 L19.2 5.6 H16 V4 Z"
        )
    }
}
