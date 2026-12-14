package com.studenthelper.app.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme

/**
 * Reusable StudentHelper brand mark matching the Android adaptive launcher icon.
 * Renders the royal-blue gradient badge, graduation cap, and verified student shield.
 */
@Composable
fun StudentHelperLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    inverted: Boolean = false
) {
    Canvas(
        modifier = modifier
            .size(size)
            .clip(shape)
    ) {
        val w = this.size.width
        val h = this.size.height
        // Map coordinates from the 76x76 crop (16..92 on the 108x108 icon grid) for crisp padding
        fun x(v: Float): Float = ((v - 16f) / 76f) * w
        fun y(v: Float): Float = ((v - 16f) / 76f) * h
        val unit = w / 76f

        // Background gradient
        if (inverted) {
            drawRect(color = Color.White)
        } else {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF2563EB),
                        ExamSaathiColors.PrimaryBlue,
                        Color(0xFF0B369C)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x4038BDF8), Color.Transparent),
                    center = Offset(w * 0.85f, h * 0.14f),
                    radius = w * 0.55f
                ),
                center = Offset(w * 0.85f, h * 0.14f),
                radius = w * 0.55f
            )
        }

        val primaryFill = if (inverted) ExamSaathiColors.PrimaryBlue else Color.White
        val secondaryFill = if (inverted) Color(0xFF0B369C) else Color(0xFFDCE7FF)
        val tasselColor = if (inverted) ExamSaathiColors.SecondarySky else Color(0xFF7DD3FC)
        val checkColor = if (inverted) Color.White else ExamSaathiColors.PrimaryBlue

        // Subtle shadow when on blue background
        if (!inverted) {
            val shadowShield = Path().apply {
                moveTo(x(37f), y(53.5f))
                cubicTo(x(37f), y(51.8f), x(38.3f), y(50.5f), x(40f), y(50.5f))
                lineTo(x(71f), y(50.5f))
                cubicTo(x(72.7f), y(50.5f), x(74f), y(51.8f), x(74f), y(53.5f))
                lineTo(x(74f), y(65.5f))
                cubicTo(x(74f), y(74.2f), x(66.3f), y(80.4f), x(56.7f), y(83.4f))
                cubicTo(x(55.9f), y(83.65f), x(55.1f), y(83.65f), x(54.3f), y(83.4f))
                cubicTo(x(44.7f), y(80.4f), x(37f), y(74.2f), x(37f), y(65.5f))
                close()
            }
            drawPath(shadowShield, color = Color(0x2A051B52))
        }

        // Tassel cord and bead
        drawLine(
            color = tasselColor,
            start = Offset(x(76.5f), y(36.4f)),
            end = Offset(x(76.5f), y(48.2f)),
            strokeWidth = 2.5f * unit,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = tasselColor,
            radius = 2.4f * unit,
            center = Offset(x(76.5f), y(50.4f))
        )

        // Cap collar
        val collarPath = Path().apply {
            moveTo(x(41.5f), y(40.8f))
            lineTo(x(41.5f), y(45.2f))
            cubicTo(x(41.5f), y(46.4f), x(47.1f), y(47.6f), x(54f), y(47.6f))
            cubicTo(x(60.9f), y(47.6f), x(66.5f), y(46.4f), x(66.5f), y(45.2f))
            lineTo(x(66.5f), y(40.8f))
            lineTo(x(54f), y(45.6f))
            close()
        }
        drawPath(collarPath, color = secondaryFill)

        // Mortarboard diamond
        val capPath = Path().apply {
            moveTo(x(54f), y(25f))
            lineTo(x(80f), y(35f))
            lineTo(x(54f), y(45f))
            lineTo(x(28f), y(35f))
            close()
        }
        drawPath(capPath, color = primaryFill)

        // Verified Student Document Shield
        val shieldPath = Path().apply {
            moveTo(x(35.5f), y(51.5f))
            cubicTo(x(35.5f), y(49.8f), x(36.8f), y(48.5f), x(38.5f), y(48.5f))
            lineTo(x(69.5f), y(48.5f))
            cubicTo(x(71.2f), y(48.5f), x(72.5f), y(49.8f), x(72.5f), y(51.5f))
            lineTo(x(72.5f), y(63.5f))
            cubicTo(x(72.5f), y(72.2f), x(64.8f), y(78.4f), x(55.2f), y(81.4f))
            cubicTo(x(54.4f), y(81.65f), x(53.6f), y(81.65f), x(52.8f), y(81.4f))
            cubicTo(x(43.2f), y(78.4f), x(35.5f), y(72.2f), x(35.5f), y(63.5f))
            close()
        }
        drawPath(shieldPath, color = primaryFill)

        // Bold Verified Checkmark inside shield
        val checkPath = Path().apply {
            moveTo(x(45.2f), y(63.2f))
            lineTo(x(51.5f), y(69.5f))
            lineTo(x(63.5f), y(57.5f))
        }
        drawPath(
            path = checkPath,
            color = checkColor,
            style = Stroke(
                width = 4.4f * unit,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Preview(name = "StudentHelper Logo Showcase")
@Composable
private fun StudentHelperLogoPreview() {
    ExamSaathiTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudentHelperLogoMark(size = 84.dp, shape = RoundedCornerShape(22.dp))
                    StudentHelperLogoMark(size = 84.dp, shape = CircleShape)
                    StudentHelperLogoMark(size = 84.dp, shape = RoundedCornerShape(22.dp), inverted = true)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudentHelperLogoMark(size = 44.dp, shape = RoundedCornerShape(12.dp))
                    Column {
                        Text(
                            text = "StudentHelper",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Verified Exams & Smart Document Tools",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
