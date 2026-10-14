package com.naryzach.pocketstudio.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** A tuning fork: two prongs joined in a U, a stem, and the little ball at its foot. The material icon set has no such thing, so it is drawn here. */
val TuningFork: ImageVector = ImageVector.Builder(name = "TuningFork", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .apply {
        // the two prongs and the U that joins them
        path(
            fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(8f, 2.5f)
            verticalLineTo(9.5f)
            arcTo(4f, 4f, 0f, false, false, 16f, 9.5f)
            verticalLineTo(2.5f)
        }
        // the stem
        path(
            fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(12f, 13.5f)
            verticalLineTo(19f)
        }
        // the ball at the foot
        path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 18.4f)
            arcTo(2.3f, 2.3f, 0f, true, true, 12f, 23f)
            arcTo(2.3f, 2.3f, 0f, true, true, 12f, 18.4f)
            close()
        }
    }
    .build()
