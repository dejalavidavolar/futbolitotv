package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.R
import com.example.model.ConnectionTestState
import com.example.model.GoalAudioClip
import com.example.model.GraphicsPack
import com.example.model.OverlayConfig
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MenuDisplayFont
import com.example.ui.theme.MenuSansFont
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.StudioSansFont
import com.example.ui.theme.TelemetryMonoFont

private enum class ImagePickTarget {
    HOME_LOGO,
    AWAY_LOGO,
}

/**
 * Ultra-fluid in-window 4-tab Setup Sheet (zero Popup/Dialog window creation lag):
 * 1. Partido (Modern Rival card + Stadium + Reiniciar partido)
 * 2. Gráficos y audio (Estilos selector + Scoreboard toggle + Auto goal replay + Goal audios)
 * 3. YouTube (Clean Direct RTMP + Upload Speed Test + 4 Video Profiles + Local Video Backup)
 * 4. Mi equipo (Modern Home team card with white-ring emblem & 2 numbered color circles)
 */
@Composable
fun SetupModalSheet(
    activeTab: SetupTab?,
    homeTeam: TeamInfo,
    awayTeam: TeamInfo,
    stadiumName: String,
    broadcastTitle: String,
    overlay: OverlayConfig,
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    connectionTest: ConnectionTestState,
    playingPreviewAudioId: String?,
    onSelectTab: (SetupTab) -> Unit,
    onDismiss: () -> Unit,
    onUpdateTeam: (
        isHome: Boolean,
        name: String?,
        abbr: String?,
        color: Long?,
        secondaryColor: Long?,
        clearLogo: Boolean,
    ) -> Unit,
    onPickTeamLogo: (isHome: Boolean, sourceUri: Uri) -> Unit,
    onUpdateStadiumName: (String) -> Unit,
    onResetMatch: () -> Unit,
    onSelectGraphicsPack: (GraphicsPack) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onAddGoalAudioClips: (List<Uri>) -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleSaveRecording: (Boolean) -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val isOpen = activeTab != null
    var displayedTab by remember { mutableStateOf(activeTab ?: SetupTab.MATCH) }
    if (activeTab != null) {
        displayedTab = activeTab
    }

    var pickTarget by remember { mutableStateOf<ImagePickTarget?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            when (pickTarget) {
                ImagePickTarget.HOME_LOGO -> onPickTeamLogo(true, uri)
                ImagePickTarget.AWAY_LOGO -> onPickTeamLogo(false, uri)
                null -> Unit
            }
        }
        pickTarget = null
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            onAddGoalAudioClips(uris)
        }
    }

    fun launchPhotoPicker(target: ImagePickTarget) {
        pickTarget = target
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = if (isDragging) tween(0) else spring(stiffness = Spring.StiffnessMedium),
        label = "sheet_drag_offset",
    )

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = remember(focusManager, keyboardController) {
        {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    val handleDismiss: () -> Unit = {
        dismissKeyboard()
        onDismiss()
    }

    LaunchedEffect(isOpen) {
        if (!isOpen) {
            dismissKeyboard()
            dragOffsetPx = 0f
            isDragging = false
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sheetMaxHeight = (maxHeight * 0.92f).coerceAtLeast(240.dp)

        // Smooth dimmed backdrop scrim
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (isImeVisible) dismissKeyboard() else handleDismiss()
                        },
                    ),
            )
        }

        // Smooth GPU-accelerated in-window bottom sheet
        AnimatedVisibility(
            visible = isOpen,
            enter = slideInVertically(
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                initialOffsetY = { it },
            ) + fadeIn(tween(160)),
            exit = slideOutVertically(
                animationSpec = tween(180, easing = FastOutSlowInEasing),
                targetOffsetY = { it },
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .statusBarsPadding()
                .imePadding(),
        ) {
            val scrollState = rememberScrollState()
            LaunchedEffect(displayedTab) {
                dismissKeyboard()
                scrollState.scrollTo(0)
            }

            val currentTabLabel = when (displayedTab) {
                SetupTab.MATCH -> stringResource(R.string.tab_match)
                SetupTab.GRAPHICS -> stringResource(R.string.tab_graphics)
                SetupTab.YOUTUBE_ECO -> stringResource(R.string.tab_youtube)
                SetupTab.MY_TEAM -> stringResource(R.string.tab_my_team)
            }

            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = ObsidianSurface,
                contentColor = Color.White,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp)
                    .heightIn(max = sheetMaxHeight)
                    .graphicsLayer {
                        translationY = animatedDragOffset
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (isImeVisible) dismissKeyboard() },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp),
                ) {
                    // Compact Landscape Keyboard Mode Bar: reclaims ~100dp when typing & gives clear "Listo" exit
                    AnimatedVisibility(
                        visible = isImeVisible,
                        enter = expandVertically(tween(150)) + fadeIn(tween(140)),
                        exit = shrinkVertically(tween(140)) + fadeOut(tween(110)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.label_editing_tab, currentTabLabel),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = SoftSilver,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = PitchEmerald,
                                contentColor = ObsidianBlack,
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { dismissKeyboard() }
                                    .testTag("dismiss_keyboard_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardHide,
                                        contentDescription = null,
                                        tint = ObsidianBlack,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.action_done),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ObsidianBlack,
                                    )
                                }
                            }
                        }
                    }

                    // Standard Draggable Header + 4 Segmented Pill Tabs (smoothly collapses while keyboard is open)
                    AnimatedVisibility(
                        visible = !isImeVisible,
                        enter = expandVertically(tween(160)) + fadeIn(tween(140)),
                        exit = shrinkVertically(tween(140)) + fadeOut(tween(110)),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .draggable(
                                        orientation = Orientation.Vertical,
                                        state = rememberDraggableState { delta ->
                                            isDragging = true
                                            dragOffsetPx = (dragOffsetPx + delta).coerceAtLeast(0f)
                                        },
                                        onDragStopped = { velocity ->
                                            isDragging = false
                                            if (dragOffsetPx > 140f || velocity > 900f) {
                                                handleDismiss()
                                            } else {
                                                dragOffsetPx = 0f
                                            }
                                        },
                                    )
                                    .padding(top = 10.dp, bottom = 6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.22f)),
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                    )
                                    IconButton(
                                        onClick = handleDismiss,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("close_setup_sheet_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.action_close),
                                            tint = SoftSilver,
                                        )
                                    }
                                }
                            }

                            // 4 Segmented Pill Tabs: Partido | Gráficos y audio | YouTube | Mi equipo
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(4.dp),
                                ) {
                                    SetupTabPill(
                                        label = stringResource(R.string.tab_match),
                                        selected = displayedTab == SetupTab.MATCH,
                                        tag = "tab_match",
                                        modifier = Modifier.weight(0.90f),
                                        onClick = { onSelectTab(SetupTab.MATCH) },
                                    )
                                    SetupTabPill(
                                        label = stringResource(R.string.tab_graphics),
                                        selected = displayedTab == SetupTab.GRAPHICS,
                                        tag = "tab_graphics",
                                        modifier = Modifier.weight(1.40f),
                                        onClick = { onSelectTab(SetupTab.GRAPHICS) },
                                    )
                                    SetupTabPill(
                                        label = stringResource(R.string.tab_youtube),
                                        selected = displayedTab == SetupTab.YOUTUBE_ECO,
                                        tag = "tab_youtube",
                                        modifier = Modifier.weight(0.92f),
                                        onClick = { onSelectTab(SetupTab.YOUTUBE_ECO) },
                                    )
                                    SetupTabPill(
                                        label = stringResource(R.string.tab_my_team),
                                        selected = displayedTab == SetupTab.MY_TEAM,
                                        tag = "tab_my_team",
                                        modifier = Modifier.weight(0.96f),
                                        onClick = { onSelectTab(SetupTab.MY_TEAM) },
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    // Lightweight zero-subcomposition vertical scroll body for locked 60/120fps tab switches & scrolling
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(scrollState)
                            .padding(top = 2.dp, bottom = if (isImeVisible) 10.dp else 18.dp),
                    ) {
                        when (displayedTab) {
                            SetupTab.MATCH -> RivalMatchTabContent(
                                awayTeam = awayTeam,
                                stadiumName = stadiumName,
                                onUpdateRival = { name, abbr, color, secColor, clear ->
                                    onUpdateTeam(false, name, abbr, color, secColor, clear)
                                },
                                onPickRivalLogo = {
                                    dismissKeyboard()
                                    launchPhotoPicker(ImagePickTarget.AWAY_LOGO)
                                },
                                onUpdateStadiumName = onUpdateStadiumName,
                                onResetMatch = onResetMatch,
                                onDismissKeyboard = dismissKeyboard,
                            )
                            SetupTab.GRAPHICS -> GraphicsSetupTabContent(
                                homeTeam = homeTeam,
                                awayTeam = awayTeam,
                                overlay = overlay,
                                playingPreviewAudioId = playingPreviewAudioId,
                                onSelectGraphicsPack = onSelectGraphicsPack,
                                onToggleShowScoreboard = onToggleShowScoreboard,
                                onToggleGoalReplayEnabled = onToggleGoalReplayEnabled,
                                onSelectGoalReplayDuration = onSelectGoalReplayDuration,
                                onToggleGoalAudioEnabled = onToggleGoalAudioEnabled,
                                onPickGoalAudios = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                                onTogglePreviewGoalAudio = onTogglePreviewGoalAudio,
                                onRemoveGoalAudioClip = onRemoveGoalAudioClip,
                            )
                            SetupTab.YOUTUBE_ECO -> YoutubeSetupTabContent(
                                broadcastTitle = broadcastTitle,
                                streamSettings = streamSettings,
                                connectionState = connectionState,
                                connectionTest = connectionTest,
                                onUpdateRtmpUrl = onUpdateRtmpUrl,
                                onUpdateStreamKey = onUpdateStreamKey,
                                onRunConnectionTest = onRunConnectionTest,
                                onApplyRecommendedProfile = onApplyRecommendedProfile,
                                onSelectVideoProfile = onSelectVideoProfile,
                                onToggleSaveRecording = onToggleSaveRecording,
                                onDismissKeyboard = dismissKeyboard,
                                onStartBroadcast = {
                                    handleDismiss()
                                    onStartBroadcast()
                                },
                            )
                            SetupTab.MY_TEAM -> MyTeamTabContent(
                                homeTeam = homeTeam,
                                onUpdateHome = { name, abbr, color, secColor, clear ->
                                    onUpdateTeam(true, name, abbr, color, secColor, clear)
                                },
                                onPickHomeLogo = {
                                    dismissKeyboard()
                                    launchPhotoPicker(ImagePickTarget.HOME_LOGO)
                                },
                                onDismissKeyboard = dismissKeyboard,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupTabPill(
    label: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) PitchEmerald else Color.Transparent,
        animationSpec = tween(160),
        label = "tab_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) ObsidianBlack else SoftSilver,
        animationSpec = tween(160),
        label = "tab_text",
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier
            .height(40.dp)
            .testTag(tag)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RivalMatchTabContent(
    awayTeam: TeamInfo,
    stadiumName: String,
    onUpdateRival: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickRivalLogo: () -> Unit,
    onUpdateStadiumName: (String) -> Unit,
    onResetMatch: () -> Unit,
    onDismissKeyboard: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_rival_team))

    TeamEditorCard(
        label = stringResource(R.string.label_away_team),
        team = awayTeam,
        onNameChange = { onUpdateRival(it, null, null, null, false) },
        onAbbrChange = { onUpdateRival(null, it, null, null, false) },
        onPrimaryColorSelect = { onUpdateRival(null, null, it, null, false) },
        onSecondaryColorSelect = { onUpdateRival(null, null, null, it, false) },
        onPickLogo = onPickRivalLogo,
        onClearLogo = { onUpdateRival(null, null, null, null, true) },
        onDismissKeyboard = onDismissKeyboard,
    )

    OutlinedTextField(
        value = stadiumName,
        onValueChange = onUpdateStadiumName,
        label = { Text(stringResource(R.string.label_stadium_name)) },
        placeholder = { Text(stringResource(R.string.placeholder_stadium_name)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDismissKeyboard() }),
        colors = studioTextFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewOnFocus()
            .testTag("stadium_name_input"),
    )

    OutlinedButton(
        onClick = onResetMatch,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("reset_match_button"),
        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = LiveCrimson),
    ) {
        Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.action_reset_match),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun MyTeamTabContent(
    homeTeam: TeamInfo,
    onUpdateHome: (name: String?, abbr: String?, color: Long?, secondaryColor: Long?, clearLogo: Boolean) -> Unit,
    onPickHomeLogo: () -> Unit,
    onDismissKeyboard: () -> Unit,
) {
    SectionTitle(stringResource(R.string.section_my_team))

    TeamEditorCard(
        label = stringResource(R.string.label_home_team),
        team = homeTeam,
        onNameChange = { onUpdateHome(it, null, null, null, false) },
        onAbbrChange = { onUpdateHome(null, it, null, null, false) },
        onPrimaryColorSelect = { onUpdateHome(null, null, it, null, false) },
        onSecondaryColorSelect = { onUpdateHome(null, null, null, it, false) },
        onPickLogo = onPickHomeLogo,
        onClearLogo = { onUpdateHome(null, null, null, null, true) },
        onDismissKeyboard = onDismissKeyboard,
    )
}

@Composable
private fun TeamEditorCard(
    label: String,
    team: TeamInfo,
    onNameChange: (String) -> Unit,
    onAbbrChange: (String) -> Unit,
    onPrimaryColorSelect: (Long) -> Unit,
    onSecondaryColorSelect: (Long) -> Unit,
    onPickLogo: () -> Unit,
    onClearLogo: () -> Unit,
    onDismissKeyboard: () -> Unit,
) {
    var activeColorPickerTarget by remember { mutableStateOf<Int?>(null) }
    val primaryColor = Color(team.colorArgb)
    val secondaryColor = Color(team.secondaryColorArgb)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            // Left: Selectable circular emblem with crisp solid white border
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(82.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(ObsidianBlack)
                        .border(
                            width = 1.8.dp,
                            color = Color.White.copy(alpha = 0.88f),
                            shape = CircleShape,
                        )
                        .clickable { onPickLogo() }
                        .testTag("team_emblem_circle"),
                ) {
                    if (!team.logoUri.isNullOrBlank()) {
                        AsyncImage(
                            model = team.logoUri,
                            contentDescription = team.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.label_team_emblem_short),
                                tint = SoftSilver,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(R.string.label_team_emblem_short),
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (!team.logoUri.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = ObsidianBlack,
                        border = BorderStroke(1.dp, LiveCrimson.copy(alpha = 0.75f)),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { onClearLogo() }
                            .testTag("team_emblem_clear_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_remove_logo),
                                tint = LiveCrimson,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Right: Team name + abbreviation inputs and two clean numbered color circles (1 & 2)
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = team.name,
                        onValueChange = onNameChange,
                        label = { Text(label) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { onDismissKeyboard() }),
                        colors = studioTextFieldColors(),
                        modifier = Modifier
                            .weight(1.75f)
                            .bringIntoViewOnFocus(),
                    )
                    OutlinedTextField(
                        value = team.abbreviation,
                        onValueChange = { onAbbrChange(it.take(3)) },
                        label = { Text(stringResource(R.string.label_team_abbr)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { onDismissKeyboard() }),
                        colors = studioTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .bringIntoViewOnFocus(),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.label_team_colors),
                        style = MaterialTheme.typography.labelMedium,
                        color = SoftSilver,
                    )
                    NumberedColorCircleButton(
                        number = "1",
                        color = primaryColor,
                        contentDescription = stringResource(R.string.label_color_primary),
                        tag = "team_primary_color_button",
                        onClick = { activeColorPickerTarget = 1 },
                    )
                    NumberedColorCircleButton(
                        number = "2",
                        color = secondaryColor,
                        contentDescription = stringResource(R.string.label_color_secondary),
                        tag = "team_secondary_color_button",
                        onClick = { activeColorPickerTarget = 2 },
                    )
                }
            }
        }
    }

    when (activeColorPickerTarget) {
        1 -> ColorWheelPickerDialog(
            title = stringResource(R.string.label_color_primary),
            initialColorArgb = team.colorArgb,
            onDismiss = { activeColorPickerTarget = null },
            onConfirm = { colorLong ->
                onPrimaryColorSelect(colorLong)
                activeColorPickerTarget = null
            },
        )
        2 -> ColorWheelPickerDialog(
            title = stringResource(R.string.label_color_secondary),
            initialColorArgb = team.secondaryColorArgb,
            onDismiss = { activeColorPickerTarget = null },
            onConfirm = { colorLong ->
                onSecondaryColorSelect(colorLong)
                activeColorPickerTarget = null
            },
        )
    }
}

@Composable
private fun NumberedColorCircleButton(
    number: String,
    color: Color,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
) {
    val labelColor = if (color.luminance() > 0.55f) ObsidianBlack else Color.White
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = contentDescription) { onClick() }
            .testTag(tag),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(color)
                .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
        ) {
            Text(
                text = number,
                fontFamily = MenuDisplayFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = labelColor,
            )
        }
    }
}

@Composable
private fun GraphicsSetupTabContent(
    homeTeam: TeamInfo,
    awayTeam: TeamInfo,
    overlay: OverlayConfig,
    playingPreviewAudioId: String?,
    onSelectGraphicsPack: (GraphicsPack) -> Unit,
    onToggleShowScoreboard: (Boolean) -> Unit,
    onToggleGoalReplayEnabled: (Boolean) -> Unit,
    onSelectGoalReplayDuration: (Int) -> Unit,
    onToggleGoalAudioEnabled: (Boolean) -> Unit,
    onPickGoalAudios: () -> Unit,
    onTogglePreviewGoalAudio: (GoalAudioClip) -> Unit,
    onRemoveGoalAudioClip: (String) -> Unit,
) {
    // 1. Broadcast Styles Selector ("Estilos")
    SectionTitle(stringResource(R.string.section_graphics_packs))

    GraphicsPack.entries.forEach { pack ->
        val selected = overlay.graphicsPack == pack
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianContainer,
            border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) PitchEmerald else SlateOutline.copy(alpha = 0.7f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onSelectGraphicsPack(pack) }
                .testTag("graphics_pack_${pack.id}"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Ultra-lightweight static preview stage (zero Animatable/LaunchedEffect overhead)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF040836), Color(0xFF07134F)),
                            ),
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ChampionsStyleMiniPreview(
                            homeTeam = homeTeam,
                            awayTeam = awayTeam,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        EspnBroadcastWatermark(height = 15.dp)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (pack) {
                                GraphicsPack.CHAMPIONS -> stringResource(R.string.pack_champions_name)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when (pack) {
                                GraphicsPack.CHAMPIONS -> stringResource(R.string.pack_champions_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftSilver,
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    if (selected) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = PitchEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.65f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = PitchEmerald,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.badge_pack_active),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PitchEmerald,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 2. Scoreboard visibility toggle (fixed official proportional size)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_show_scoreboard),
                checked = overlay.showScoreboard,
                onCheckedChange = onToggleShowScoreboard,
            )
        }
    }

    // 3. Automatic 10-15s Instant Goal Replay toggle + duration selector
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_goal_replay))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_goal_replay_enabled),
                checked = overlay.goalReplayEnabled,
                onCheckedChange = onToggleGoalReplayEnabled,
            )
            Text(
                text = stringResource(R.string.subtitle_goal_replay),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )
            if (overlay.goalReplayEnabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = null,
                        tint = PitchEmerald,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.label_goal_replay_duration),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftSilver,
                        modifier = Modifier.weight(1f),
                    )
                    listOf(10, 12, 15).forEach { seconds ->
                        val selected = overlay.goalReplayDurationSec == seconds
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectGoalReplayDuration(seconds) },
                            label = {
                                Text(
                                    text = "${seconds}s",
                                    fontFamily = MenuSansFont,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                                selectedLabelColor = PitchEmerald,
                            ),
                            modifier = Modifier.testTag("goal_replay_duration_${seconds}s"),
                        )
                    }
                }
            }
        }
    }

    // 4. Random Goal Sound Effects Manager
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_goal_audios))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_goal_audio_enabled),
                checked = overlay.goalAudioEnabled,
                onCheckedChange = onToggleGoalAudioEnabled,
            )
            Text(
                text = stringResource(R.string.subtitle_goal_audios),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )

            OutlinedButton(
                onClick = onPickGoalAudios,
                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PitchEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_goal_audios_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_add_goal_audios),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            if (overlay.goalAudioClips.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_goal_audios),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedSlate,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    overlay.goalAudioClips.forEach { clip ->
                        val isPlaying = playingPreviewAudioId == clip.id
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianBlack,
                            border = BorderStroke(
                                1.dp,
                                if (isPlaying) PitchEmerald.copy(alpha = 0.65f) else SlateOutline.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MusicNote,
                                    contentDescription = null,
                                    tint = if (isPlaying) PitchEmerald else SoftSilver,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = clip.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onTogglePreviewGoalAudio(clip) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(
                                            if (isPlaying) R.string.action_stop_audio else R.string.action_play_audio,
                                        ),
                                        tint = PitchEmerald,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveGoalAudioClip(clip.id) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete_audio),
                                        tint = LiveCrimson,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pure-static, zero-Animatable miniature Champions scoreboard preview for instant tab switches.
 */
@Composable
private fun ChampionsStyleMiniPreview(
    homeTeam: TeamInfo,
    awayTeam: TeamInfo,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(22.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFF0A145A)),
    ) {
        // Mini white clock segment
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(22.dp)
                .background(Color(0xFFF3F6FD))
                .padding(horizontal = 7.dp),
        ) {
            Text(
                text = "00:00",
                fontFamily = StudioSansFont,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF050B42),
                maxLines = 1,
            )
        }

        // Home color bar + abbr
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(22.dp)
                .background(Color(homeTeam.colorArgb)),
        )
        Text(
            text = homeTeam.abbreviation.take(3).uppercase(),
            fontFamily = StudioSansFont,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp),
        )

        // Score strip
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(22.dp)
                .background(Color(0xFF050A3B))
                .padding(horizontal = 7.dp),
        ) {
            Text(
                text = "${homeTeam.score}   ${awayTeam.score}",
                fontFamily = StudioSansFont,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
        }

        // Away abbr + color bar
        Text(
            text = awayTeam.abbreviation.take(3).uppercase(),
            fontFamily = StudioSansFont,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(22.dp)
                .background(Color(awayTeam.colorArgb)),
        )
    }
}

@Composable
private fun YoutubeSetupTabContent(
    broadcastTitle: String,
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    connectionTest: ConnectionTestState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
    onSelectVideoProfile: (VideoProfile) -> Unit,
    onToggleSaveRecording: (Boolean) -> Unit,
    onDismissKeyboard: () -> Unit,
    onStartBroadcast: () -> Unit,
) {
    // 1. Direct RTMP Streaming Card (clean, simple, reliable)
    RtmpStreamingCard(
        broadcastTitle = broadcastTitle,
        streamSettings = streamSettings,
        connectionState = connectionState,
        onUpdateRtmpUrl = onUpdateRtmpUrl,
        onUpdateStreamKey = onUpdateStreamKey,
        onDismissKeyboard = onDismissKeyboard,
        onStartBroadcast = onStartBroadcast,
    )

    // 2. Real Upload Connection Speed Test + Recommended Stream Mode
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_connection_test))
    ConnectionSpeedTestCard(
        test = connectionTest,
        activeProfile = streamSettings.videoProfile,
        onRunConnectionTest = onRunConnectionTest,
        onApplyRecommendedProfile = onApplyRecommendedProfile,
    )

    // 3. 4 Explicit Video Profiles (720p 30/60, 1080p 30/60) with Recommended Badge
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_video_profile))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoProfileCard(
                title = stringResource(R.string.profile_720_30_title),
                subtitle = stringResource(R.string.profile_720_30_desc),
                selected = streamSettings.videoProfile == VideoProfile.HD_720_30,
                isRecommended = connectionTest.recommendedProfile == VideoProfile.HD_720_30,
                tag = "profile_720_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.HD_720_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_720_60_title),
                subtitle = stringResource(R.string.profile_720_60_desc),
                selected = streamSettings.videoProfile == VideoProfile.HD_720_60,
                isRecommended = connectionTest.recommendedProfile == VideoProfile.HD_720_60,
                tag = "profile_720_60",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.HD_720_60) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            VideoProfileCard(
                title = stringResource(R.string.profile_1080_30_title),
                subtitle = stringResource(R.string.profile_1080_30_desc),
                selected = streamSettings.videoProfile == VideoProfile.FHD_1080_30,
                isRecommended = connectionTest.recommendedProfile == VideoProfile.FHD_1080_30,
                tag = "profile_1080_30",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_30) },
            )
            VideoProfileCard(
                title = stringResource(R.string.profile_1080_60_title),
                subtitle = stringResource(R.string.profile_1080_60_desc),
                selected = streamSettings.videoProfile == VideoProfile.FHD_1080_60,
                isRecommended = connectionTest.recommendedProfile == VideoProfile.FHD_1080_60,
                tag = "profile_1080_60",
                modifier = Modifier.weight(1f),
                onClick = { onSelectVideoProfile(VideoProfile.FHD_1080_60) },
            )
        }
    }

    // 4. Automatic Local Device Backup During Live Stream
    HorizontalDivider(color = SlateOutline.copy(alpha = 0.5f))
    SectionTitle(stringResource(R.string.section_local_recording))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
            ToggleRow(
                title = stringResource(R.string.label_save_recording),
                checked = streamSettings.saveRecordingToDevice,
                onCheckedChange = onToggleSaveRecording,
            )
            Text(
                text = stringResource(R.string.subtitle_save_recording),
                style = MaterialTheme.typography.bodySmall,
                color = SoftSilver,
            )
        }
    }
}

@Composable
private fun RtmpStreamingCard(
    broadcastTitle: String,
    streamSettings: StreamSettings,
    connectionState: StreamConnectionState,
    onUpdateRtmpUrl: (String) -> Unit,
    onUpdateStreamKey: (String) -> Unit,
    onDismissKeyboard: () -> Unit,
    onStartBroadcast: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showKey by remember { mutableStateOf(false) }
    var titleCopied by remember { mutableStateOf(false) }

    LaunchedEffect(titleCopied) {
        if (titleCopied) {
            delay(1_800L)
            titleCopied = false
        }
    }

    val isLiveRtmp = connectionState is StreamConnectionState.Live ||
        connectionState is StreamConnectionState.Reconnecting

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.section_rtmp_stream))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianContainer,
            border = BorderStroke(
                1.dp,
                if (isLiveRtmp) LiveCrimson.copy(alpha = 0.65f) else SlateOutline.copy(alpha = 0.7f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                // Automatic Match Broadcast Title ("Equipo Local vs Rival") with 1-tap copy & YouTube Studio shortcut
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianBlack,
                    border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.label_stream_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSlate,
                            )
                            Text(
                                text = broadcastTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.hint_youtube_rtmp_title),
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftSilver.copy(alpha = 0.78f),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (titleCopied) PitchEmerald.copy(alpha = 0.22f) else SlateOutline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(broadcastTitle))
                                        titleCopied = true
                                    }
                                    .testTag("copy_stream_title_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (titleCopied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(R.string.action_copy),
                                        tint = if (titleCopied) PitchEmerald else SoftSilver,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(if (titleCopied) R.string.status_copied else R.string.action_copy),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (titleCopied) PitchEmerald else SoftSilver,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = PitchEmerald.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        clipboard.setText(AnnotatedString(broadcastTitle))
                                        titleCopied = true
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://studio.youtube.com"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    }
                                    .testTag("open_youtube_studio_button"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = stringResource(R.string.action_open_studio),
                                        tint = PitchEmerald,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.action_open_studio),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PitchEmerald,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = streamSettings.rtmpUrl == StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                        onClick = { onUpdateRtmpUrl(StreamSettings.DEFAULT_YOUTUBE_RTMP_URL) },
                        label = { Text("YouTube RTMP") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = PitchEmerald,
                        ),
                    )
                    FilterChip(
                        selected = streamSettings.rtmpUrl == StreamSettings.SECURE_YOUTUBE_RTMPS_URL,
                        onClick = { onUpdateRtmpUrl(StreamSettings.SECURE_YOUTUBE_RTMPS_URL) },
                        label = { Text("YouTube RTMPS") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PitchEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = PitchEmerald,
                        ),
                    )
                }

                OutlinedTextField(
                    value = streamSettings.rtmpUrl,
                    onValueChange = onUpdateRtmpUrl,
                    label = { Text(stringResource(R.string.label_rtmp_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDismissKeyboard() }),
                    colors = studioTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("rtmp_url_input"),
                )

                OutlinedTextField(
                    value = streamSettings.streamKey,
                    onValueChange = onUpdateStreamKey,
                    label = { Text(stringResource(R.string.label_stream_key)) },
                    placeholder = { Text(stringResource(R.string.placeholder_stream_key)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onDismissKeyboard() }),
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = null,
                                    tint = SoftSilver,
                                )
                            }
                            IconButton(onClick = {
                                clipboard.getText()?.text?.trim()?.let { onUpdateStreamKey(it) }
                                onDismissKeyboard()
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = stringResource(R.string.action_paste),
                                    tint = PitchEmerald,
                                )
                            }
                        }
                    },
                    colors = studioTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewOnFocus()
                        .testTag("stream_key_input"),
                )

                Button(
                    onClick = onStartBroadcast,
                    enabled = isLiveRtmp || streamSettings.hasManualKey,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLiveRtmp) LiveCrimson else PitchEmerald,
                        contentColor = if (isLiveRtmp) Color.White else ObsidianBlack,
                        disabledContainerColor = SlateOutline.copy(alpha = 0.35f),
                        disabledContentColor = MutedSlate,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sheet_go_live_button"),
                ) {
                    Icon(
                        imageVector = if (isLiveRtmp) Icons.Filled.Stop else Icons.Filled.LiveTv,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (isLiveRtmp) R.string.action_stop_live else R.string.action_go_live),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionSpeedTestCard(
    test: ConnectionTestState,
    activeProfile: VideoProfile,
    onRunConnectionTest: () -> Unit,
    onApplyRecommendedProfile: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianContainer,
        border = BorderStroke(
            1.dp,
            if (test.recommendedProfile != null) PitchEmerald.copy(alpha = 0.45f) else SlateOutline.copy(alpha = 0.7f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            OutlinedButton(
                onClick = onRunConnectionTest,
                enabled = !test.isTesting,
                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PitchEmerald),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_speed_test_button"),
            ) {
                if (test.isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = PitchEmerald,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.action_testing_connection),
                        style = MaterialTheme.typography.labelLarge,
                    )
                } else {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_run_speed_test),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            if (!test.errorMessage.isNullOrBlank()) {
                Text(
                    text = test.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = LiveCrimson,
                )
            }

            val measuredMbps = test.uploadMbps
            val recommended = test.recommendedProfile
            if (measuredMbps != null && recommended != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SpeedMetricBox(
                        label = stringResource(R.string.label_upload_speed),
                        value = "%.1f Mbps".format(measuredMbps),
                        modifier = Modifier.weight(1f),
                    )
                    SpeedMetricBox(
                        label = stringResource(R.string.label_latency),
                        value = if ((test.latencyMs ?: 0) > 0) "${test.latencyMs} ms" else "—",
                        modifier = Modifier.weight(1f),
                    )
                }

                val isAlreadyApplied = activeProfile == recommended
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PitchEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.label_recommended_mode),
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftSilver,
                            )
                            Text(
                                text = videoProfileLabel(recommended),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PitchEmerald,
                            )
                        }
                        Button(
                            onClick = onApplyRecommendedProfile,
                            enabled = !isAlreadyApplied,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PitchEmerald,
                                contentColor = ObsidianBlack,
                                disabledContainerColor = PitchEmerald.copy(alpha = 0.20f),
                                disabledContentColor = PitchEmerald,
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("apply_recommended_profile_button"),
                        ) {
                            if (isAlreadyApplied) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Activo", fontWeight = FontWeight.Bold)
                            } else {
                                Text(stringResource(R.string.action_apply_recommended), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun videoProfileLabel(profile: VideoProfile): String = when (profile) {
    VideoProfile.HD_720_30 -> stringResource(R.string.profile_720_30_title)
    VideoProfile.HD_720_60 -> stringResource(R.string.profile_720_60_title)
    VideoProfile.FHD_1080_30 -> stringResource(R.string.profile_1080_30_title)
    VideoProfile.FHD_1080_60 -> stringResource(R.string.profile_1080_60_title)
}

@Composable
private fun SpeedMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, SlateOutline.copy(alpha = 0.5f)),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MutedSlate)
            Text(
                text = value,
                fontFamily = TelemetryMonoFont,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun VideoProfileCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isRecommended: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) PitchEmerald.copy(alpha = 0.14f) else ObsidianContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) PitchEmerald else SlateOutline,
        ),
        modifier = modifier
            .testTag(tag)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.HighQuality,
                contentDescription = null,
                tint = if (selected) PitchEmerald else SoftSilver,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) PitchEmerald else Color.White,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SoftSilver,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isRecommended) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PitchEmerald.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = stringResource(R.string.badge_recommended),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = PitchEmerald,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = PitchEmerald,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = SoftSilver,
    )
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBlack,
                checkedTrackColor = PitchEmerald,
            ),
        )
    }
}

@Composable
private fun studioTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PitchEmerald,
    unfocusedBorderColor = SlateOutline,
    focusedLabelColor = PitchEmerald,
    unfocusedLabelColor = MutedSlate,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = PitchEmerald,
)

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.bringIntoViewOnFocus(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    this
        .bringIntoViewRequester(requester)
        .onFocusEvent { state ->
            if (state.isFocused) {
                scope.launch {
                    delay(120L)
                    requester.bringIntoView()
                }
            }
        }
}
