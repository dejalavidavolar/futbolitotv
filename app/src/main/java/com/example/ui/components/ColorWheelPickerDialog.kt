package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.JerseySwatches
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.TelemetryMonoFont
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Compact clickable color tile displaying the active custom color swatch + hex value.
 * Opens the interactive HSV Color Wheel Picker dialog on tap.
 */
@Composable
fun ColorPickerTileButton(
    label: String,
    colorArgb: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = Color(colorArgb)
    val hexText = remember(colorArgb) {
        "#%06X".format(colorArgb.toInt() and 0xFFFFFF)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.8f)),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = SoftSilver,
                    maxLines = 1,
                )
                Text(
                    text = hexText,
                    fontFamily = TelemetryMonoFont,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Icon(
                imageVector = Icons.Filled.ColorLens,
                contentDescription = label,
                tint = PitchEmerald,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Modern interactive 360-degree HSV Color Wheel picker dialog with draggable thumb,
 * live brightness slider, quick team presets, and live hex readout.
 */
@Composable
fun ColorWheelPickerDialog(
    title: String,
    initialColorArgb: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val initialHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb.toInt(), it) }
    }
    var hue by remember(initialColorArgb) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(initialColorArgb) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(initialColorArgb) { mutableFloatStateOf(initialHsv[2]) }

    val selectedInt = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
    val selectedLong = (selectedInt.toLong() and 0xFFFFFFFFL) or 0xFF000000L
    val selectedColor = Color(selectedLong)
    val hexText = "#%06X".format(selectedInt and 0xFFFFFF)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, SlateOutline),
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .widthIn(min = 320.dp, max = 460.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(18.dp),
            ) {
                // Left: Interactive 360-degree HSV Color Wheel
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(176.dp),
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(176.dp)
                            .pointerInput(Unit) {
                                fun updateFromOffset(pos: Offset) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val radius = (minOf(size.width, size.height) / 2f) - 10f
                                    val dx = pos.x - cx
                                    val dy = pos.y - cy
                                    val dist = hypot(dx, dy).coerceAtMost(radius)
                                    val angleDeg = ((atan2(dy, dx) * 180.0 / PI).toFloat() + 360f) % 360f
                                    hue = angleDeg
                                    saturation = (dist / radius).coerceIn(0f, 1f)
                                }
                                detectTapGestures { pos -> updateFromOffset(pos) }
                            }
                            .pointerInput(Unit) {
                                fun updateFromOffset(pos: Offset) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val radius = (minOf(size.width, size.height) / 2f) - 10f
                                    val dx = pos.x - cx
                                    val dy = pos.y - cy
                                    val dist = hypot(dx, dy).coerceAtMost(radius)
                                    val angleDeg = ((atan2(dy, dx) * 180.0 / PI).toFloat() + 360f) % 360f
                                    hue = angleDeg
                                    saturation = (dist / radius).coerceIn(0f, 1f)
                                }
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    updateFromOffset(change.position)
                                }
                            },
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = (minOf(size.width, size.height) / 2f) - 10f

                        // 1. Full 360-degree Hue sweep
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color.Red,
                                    Color.Yellow,
                                    Color.Green,
                                    Color.Cyan,
                                    Color.Blue,
                                    Color.Magenta,
                                    Color.Red,
                                ),
                                center = center,
                            ),
                            radius = radius,
                            center = center,
                        )

                        // 2. White radial center gradient for Saturation (0 at center -> 1 at rim)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White, Color.Transparent),
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                            center = center,
                        )

                        // 3. Brightness/Value dark overlay so the wheel reflects current luminance
                        if (value < 0.99f) {
                            drawCircle(
                                color = Color.Black.copy(alpha = (1f - value).coerceIn(0f, 0.92f)),
                                radius = radius,
                                center = center,
                            )
                        }

                        // Subtle outer ring
                        drawCircle(
                            color = Color.White.copy(alpha = 0.28f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx()),
                        )

                        // Draggable thumb marker
                        val rad = hue * PI / 180.0
                        val thumbOffset = Offset(
                            x = center.x + (cos(rad) * saturation * radius).toFloat(),
                            y = center.y + (sin(rad) * saturation * radius).toFloat(),
                        )
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.55f),
                            radius = 12.dp.toPx(),
                            center = thumbOffset,
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 10.dp.toPx(),
                            center = thumbOffset,
                        )
                        drawCircle(
                            color = selectedColor,
                            radius = 7.dp.toPx(),
                            center = thumbOffset,
                        )
                    }
                }

                // Right: Preview + Brightness Slider + Quick Swatches + Actions
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(selectedColor)
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(10.dp)),
                        )
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                            )
                            Text(
                                text = hexText,
                                fontFamily = TelemetryMonoFont,
                                style = MaterialTheme.typography.labelMedium,
                                color = PitchEmerald,
                            )
                        }
                    }

                    // Brightness / Value slider
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.label_color_brightness),
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSlate,
                        )
                        val fullBrightColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, 1f)))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(
                                    Brush.horizontalGradient(listOf(Color.Black, fullBrightColor)),
                                ),
                        )
                        Slider(
                            value = value,
                            onValueChange = { value = it },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = PitchEmerald,
                                inactiveTrackColor = SlateOutline,
                            ),
                            modifier = Modifier.fillMaxWidth().height(28.dp),
                        )
                    }

                    // Quick 1-tap jersey presets
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        JerseySwatches.forEach { presetArgb ->
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(presetArgb))
                                    .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                    .clickable {
                                        val hsv = FloatArray(3)
                                        AndroidColor.colorToHSV(presetArgb.toInt(), hsv)
                                        hue = hsv[0]
                                        saturation = hsv[1]
                                        value = hsv[2]
                                    },
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            border = BorderStroke(1.dp, SlateOutline),
                            modifier = Modifier.weight(1f).height(42.dp),
                        ) {
                            Text(stringResource(R.string.action_cancel), color = SoftSilver)
                        }
                        Button(
                            onClick = { onConfirm(selectedLong) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PitchEmerald,
                                contentColor = ObsidianBlack,
                            ),
                            modifier = Modifier.weight(1f).height(42.dp),
                        ) {
                            Text(stringResource(R.string.action_apply), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
