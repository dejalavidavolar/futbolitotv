package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver

/**
 * Curated comprehensive football jersey & broadcast color spectrum arranged in paired columns
 * (vivid/primary on top, deeper/alternate shade on bottom) for effortless horizontal scrolling.
 */
private val BroadcastColorColumns: List<Pair<Long, Long>> = listOf(
    // Neutrals
    0xFFFFFFFFL to 0xFFD4DCE6L, // Blanco puro / Plata
    0xFF64748BL to 0xFF111418L, // Gris acero / Negro
    // Reds & Burgundies
    0xFFEF4444L to 0xFFDC2626L, // Rojo vivo / Rojo clásico
    0xFFB91C1CL to 0xFF7F1D1DL, // Rojo carmesí / Granate / Burdeo
    0xFFFB7185L to 0xFF9F1239L, // Coral / Vino tinto
    // Oranges & Golds
    0xFFFF6B00L to 0xFFEA580CL, // Naranja intenso / Naranja quemado
    0xFFFB923CL to 0xFFC2410CL, // Mandarina / Terracota
    0xFFFACC15L to 0xFFEAB308L, // Amarillo canario / Amarillo oro
    0xFFFDE047L to 0xFFCA8A04L, // Amarillo limón / Dorado
    // Greens
    0xFF84CC16L to 0xFF4D7C0FL, // Lima neón / Verde oliva
    0xFF22C55EL to 0xFF16A34AL, // Verde esmeralda / Verde césped
    0xFF15803DL to 0xFF064E3BL, // Verde bosque / Verde botella
    0xFF2DD4BFL to 0xFF0F766EL, // Turquesa menta / Verde petróleo
    // Cyans & Blues
    0xFF38BDF8L to 0xFF0284C7L, // Celeste clásico / Azul cielo
    0xFF0EA5E9L to 0xFF0369A1L, // Celeste intenso / Azul océano
    0xFF3B82F6L to 0xFF1D4ED8L, // Azul brillante / Azul rey
    0xFF2563EBL to 0xFF1E3A8AL, // Azul eléctrico / Azul marino
    0xFF172554L to 0xFF0A1642L, // Azul noche / Azul Champions
    // Purples & Pinks
    0xFF6366F1L to 0xFF4338CAL, // Índigo / Azul violeta
    0xFFA855F7L to 0xFF7E22CEL, // Morado / Púrpura real
    0xFF581C87L to 0xFFEC4899L, // Violeta oscuro / Fucsia
    0xFFF472B6L to 0xFFDB2777L, // Rosado claro / Magenta
    // Earth & Cream
    0xFFFEF3C7L to 0xFFD97706L, // Crema / Ámbar
    0xFFA16207L to 0xFF713F12L, // Bronce / Café
)

/**
 * Simple, modern, 1-tap horizontally scrollable circular color picker.
 * Shows only clean color circles across the full spectrum — tap any circle to apply immediately.
 */
@Composable
fun ColorWheelPickerDialog(
    title: String,
    initialColorArgb: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val normalizedInitial = remember(initialColorArgb) {
        (initialColorArgb and 0xFFFFFFFFL) or 0xFF000000L
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.85f)),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = 320.dp, max = 500.dp)
                .testTag("color_picker_dialog"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(vertical = 16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(normalizedInitial))
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("close_color_picker_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = SoftSilver,
                        )
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("color_circle_carousel"),
                ) {
                    items(
                        items = BroadcastColorColumns,
                        key = { it.first },
                    ) { (topColorArgb, bottomColorArgb) ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            ColorCircleSwatch(
                                colorArgb = topColorArgb,
                                selected = normalizedInitial == topColorArgb,
                                onClick = { onConfirm(topColorArgb) },
                            )
                            ColorCircleSwatch(
                                colorArgb = bottomColorArgb,
                                selected = normalizedInitial == bottomColorArgb,
                                onClick = { onConfirm(bottomColorArgb) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorCircleSwatch(
    colorArgb: Long,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val swatchColor = Color(colorArgb)
    val checkColor = if (swatchColor.luminance() > 0.55f) ObsidianBlack else Color.White

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable { onClick() },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (selected) 44.dp else 40.dp)
                .clip(CircleShape)
                .background(swatchColor)
                .border(
                    width = if (selected) 2.5.dp else 1.2.dp,
                    color = if (selected) PitchEmerald else Color.White.copy(alpha = 0.28f),
                    shape = CircleShape,
                ),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = checkColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
