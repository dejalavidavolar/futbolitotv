package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver

/**
 * Specification for opening the clean fullscreen landscape text editor modal.
 */
data class TextEditRequest(
    val title: String,
    val initialValue: String,
    val placeholder: String = "",
    val maxLength: Int? = null,
    val uppercaseOnly: Boolean = false,
    val keyboardType: KeyboardType = KeyboardType.Text,
    val capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    val isSecret: Boolean = false,
    val allowPaste: Boolean = false,
    val onConfirm: (String) -> Unit,
)

/**
 * Crisp tappable field row used inside Settings cards. Tapping opens [StudioFullscreenTextEditor]
 * so landscape typing is spacious, readable, and has an unmistakable OK / Cancel bar.
 */
@Composable
fun StudioTappableField(
    label: String,
    value: String,
    placeholder: String = "",
    masked: Boolean = false,
    tag: String = "",
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val displayText = when {
        value.isBlank() -> placeholder
        masked -> "•".repeat(value.length.coerceIn(6, 20))
        else -> value
    }
    val isPlaceholder = value.isBlank()

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.72f)),
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .then(if (tag.isNotBlank()) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = if (trailingContent != null) 4.dp else 12.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = displayText.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isPlaceholder) FontWeight.Normal else FontWeight.Medium,
                    color = if (isPlaceholder) MutedSlate.copy(alpha = 0.75f) else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailingContent != null) {
                Row(verticalAlignment = Alignment.CenterVertically, content = trailingContent)
            } else {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    tint = SoftSilver.copy(alpha = 0.65f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Fullscreen landscape-first text editor overlay.
 * Keeps a prominent Cancelar / Title / Pegar / OK top bar pinned cleanly above the soft keyboard
 * with an auto-focused single-line input box directly below it.
 */
@Composable
fun StudioFullscreenTextEditor(
    request: TextEditRequest?,
    onDismiss: () -> Unit,
) {
    val isVisible = request != null
    var activeRequest by remember { mutableStateOf(request) }
    if (request != null) {
        activeRequest = request
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current

    fun closeEditor() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onDismiss()
    }

    BackHandler(enabled = isVisible) {
        closeEditor()
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(tween(150, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(120, easing = FastOutSlowInEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        val current = activeRequest ?: return@AnimatedVisibility
        val focusRequester = remember { FocusRequester() }
        var textValue by remember(current) {
            mutableStateOf(
                TextFieldValue(
                    text = current.initialValue,
                    selection = TextRange(current.initialValue.length),
                ),
            )
        }
        var revealSecret by remember(current) { mutableStateOf(!current.isSecret) }

        fun sanitize(raw: String): String {
            var next = raw.replace("\n", "").replace("\r", "")
            if (current.uppercaseOnly) {
                next = next.uppercase()
            }
            val limit = current.maxLength
            if (limit != null && next.length > limit) {
                next = next.take(limit)
            }
            return next
        }

        fun confirmAndClose() {
            val finalValue = sanitize(textValue.text)
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            current.onConfirm(finalValue)
            onDismiss()
        }

        LaunchedEffect(current) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }

        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBlack.copy(alpha = 0.96f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("fullscreen_text_editor"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
            ) {
                // Top Action Bar: Cancelar · Title · [Pegar] · OK
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianContainer,
                        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { closeEditor() }
                            .testTag("text_editor_cancel_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = SoftSilver,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.action_cancel),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = SoftSilver,
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (current.maxLength != null) {
                            Text(
                                text = "${textValue.text.length}/${current.maxLength}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate,
                            )
                        }
                    }

                    if (current.allowPaste) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianContainer,
                            border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                    if (pasted.isNotEmpty()) {
                                        val clean = sanitize(pasted)
                                        textValue = TextFieldValue(
                                            text = clean,
                                            selection = TextRange(clean.length),
                                        )
                                    }
                                }
                                .testTag("text_editor_paste_button"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = stringResource(R.string.action_paste),
                                    tint = PitchEmerald,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.action_paste),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PitchEmerald,
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = PitchEmerald,
                        contentColor = ObsidianBlack,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { confirmAndClose() }
                            .testTag("text_editor_ok_button"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = stringResource(R.string.action_ok),
                                tint = ObsidianBlack,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.action_ok),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = ObsidianBlack,
                            )
                        }
                    }
                }

                // Clean Spacious Input Field
                OutlinedTextField(
                    value = textValue,
                    onValueChange = { updated ->
                        val clean = sanitize(updated.text)
                        val clampedSelection = TextRange(
                            start = updated.selection.start.coerceIn(0, clean.length),
                            end = updated.selection.end.coerceIn(0, clean.length),
                        )
                        textValue = updated.copy(text = clean, selection = clampedSelection)
                    },
                    placeholder = if (current.placeholder.isNotBlank()) {
                        { Text(text = current.placeholder, color = MutedSlate) }
                    } else {
                        null
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                    keyboardOptions = KeyboardOptions(
                        capitalization = current.capitalization,
                        keyboardType = current.keyboardType,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { confirmAndClose() }),
                    visualTransformation = if (revealSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (current.isSecret) {
                                IconButton(
                                    onClick = { revealSecret = !revealSecret },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (revealSecret) {
                                            Icons.Filled.VisibilityOff
                                        } else {
                                            Icons.Filled.Visibility
                                        },
                                        contentDescription = null,
                                        tint = SoftSilver,
                                    )
                                }
                            }
                            if (textValue.text.isNotEmpty()) {
                                IconButton(
                                    onClick = { textValue = TextFieldValue("") },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("text_editor_clear_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = SoftSilver,
                                    )
                                }
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PitchEmerald,
                        unfocusedBorderColor = SlateOutline,
                        focusedContainerColor = ObsidianContainer,
                        unfocusedContainerColor = ObsidianContainer,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = PitchEmerald,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .focusRequester(focusRequester)
                        .testTag("fullscreen_text_editor_input"),
                )
            }
        }
    }
}
