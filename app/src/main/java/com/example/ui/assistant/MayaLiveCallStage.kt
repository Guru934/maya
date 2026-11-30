package com.example.ui.assistant

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.LiveActionLogItem
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.LiveTranscriptTurn
import com.example.ui.theme.MayaDesignTokens

/**
 * Full-screen calm Live voice & Car / Hands-free mode for Maya:
 * - Volume-reactive glowing orb + subtle "Maya is thinking" animation
 * - Seamless "Reconnecting..." chip preserving conversation context
 * - Tappable live captions history (tap any past line to copy)
 * - "Show Maya" live camera streaming (~1 FPS) with auto-stop on leave
 * - Keep screen on toggle, Car / Hands-free big-button mode, and visible 2-minute battery auto-stop
 */
@Composable
fun MayaLiveCallStage(
    liveState: LiveSessionUiState,
    isHindiUi: Boolean,
    onToggleMute: () -> Unit,
    onEndLive: () -> Unit,
    onOpenTools: () -> Unit,
    onToggleCarMode: (Boolean) -> Unit = {},
    onToggleKeepScreenOn: (Boolean) -> Unit = {},
    onToggleCamera: () -> Unit = {},
    onStopCamera: () -> Unit = {},
    onSendVideoFrame: (ByteArray) -> Unit = {},
    onCopyCaptionLine: (String) -> Unit = {}
) {
    val context = LocalContext.current

    // Keep device screen awake while Live call is active and user enabled Keep Screen On
    DisposableEffect(context, liveState.keepScreenOn, liveState.isLive, liveState.isCarMode) {
        val activity = context.findActivity()
        val shouldKeepAwake = liveState.keepScreenOn && (liveState.isLive || liveState.isConnecting || liveState.isReconnecting)
        if (shouldKeepAwake) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Automatically stop camera streaming if user leaves the Live screen
    DisposableEffect(Unit) {
        onDispose {
            if (liveState.isCameraStreaming) {
                onStopCamera()
            }
        }
    }

    if (liveState.isCarMode) {
        CarHandsFreeStage(
            liveState = liveState,
            isHindiUi = isHindiUi,
            onToggleMute = onToggleMute,
            onEndLive = onEndLive,
            onExitCarMode = { onToggleCarMode(false) },
            onCopyCaptionLine = onCopyCaptionLine
        )
        return
    }

    val primary = MaterialTheme.colorScheme.primary
    val onlineGreen = MaterialTheme.colorScheme.tertiary

    val statusText = when {
        liveState.isReconnecting -> stringResource(R.string.live_reconnecting_chip)
        liveState.isConnecting -> stringResource(
            if (isHindiUi) R.string.maya_live_connecting_hi else R.string.maya_live_connecting
        )
        liveState.isMuted -> stringResource(R.string.maya_live_muted)
        !liveState.acknowledgementHint.isNullOrBlank() -> liveState.acknowledgementHint
        liveState.isMayaThinking -> stringResource(
            if (isHindiUi) R.string.live_thinking_label_hi else R.string.live_thinking_label
        )
        liveState.isMayaSpeaking -> stringResource(R.string.speaking_now)
        else -> stringResource(
            if (isHindiUi) R.string.maya_live_active_hi else R.string.maya_live_active
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 620.dp
        val orbSize = when {
            liveState.isCameraStreaming -> 112.dp
            isCompactHeight -> 152.dp
            else -> 196.dp
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = MayaDesignTokens.Space8),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Status Bar: Live Pill + Battery-safe Auto-Stop indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(MayaDesignTokens.PillRadius),
                    modifier = Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        RoundedCornerShape(MayaDesignTokens.PillRadius)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        liveState.isMuted -> MaterialTheme.colorScheme.error
                                        liveState.isLive -> onlineGreen
                                        else -> primary
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(MayaDesignTokens.Space8))
                        Text(
                            text = buildString {
                                append(
                                    if (liveState.isReconnecting) stringResource(R.string.live_reconnecting_chip)
                                    else stringResource(R.string.maya_live_badge)
                                )
                                append(" · ")
                                append(liveState.selectedVoice.label.substringBefore(" "))
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }

                if (liveState.isLive && liveState.silenceSecondsRemaining >= 0) {
                    Spacer(modifier = Modifier.width(MayaDesignTokens.Space8))
                    val formatted = GeminiLiveVoiceManager.formatCountdown(liveState.silenceSecondsRemaining)
                    val isWarning = liveState.silenceSecondsRemaining <= 20
                    Surface(
                        color = if (isWarning) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(MayaDesignTokens.PillRadius),
                        modifier = Modifier.testTag("live_auto_stop_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = if (isWarning) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.live_auto_stop_label, formatted),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isWarning) MaterialTheme.colorScheme.onErrorContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Reconnecting chip (never loses conversation)
            AnimatedVisibility(visible = liveState.isReconnecting) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
                    modifier = Modifier
                        .padding(top = MayaDesignTokens.Space8)
                        .testTag("live_reconnecting_chip")
                ) {
                    Text(
                        text = stringResource(R.string.live_reconnecting_chip),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // Quick Live Mode Toggles: Car Mode | Keep Screen On | Show Maya Camera
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(top = MayaDesignTokens.Space8),
                horizontalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
            ) {
                LiveQuickChip(
                    label = stringResource(R.string.live_car_mode_label),
                    icon = Icons.Rounded.DirectionsCar,
                    active = liveState.isCarMode,
                    tag = "live_car_mode_button",
                    onClick = { onToggleCarMode(true) },
                    modifier = Modifier.weight(1f)
                )
                LiveQuickChip(
                    label = stringResource(R.string.live_keep_screen_on),
                    icon = Icons.Rounded.WbSunny,
                    active = liveState.keepScreenOn,
                    tag = "live_keep_screen_on_button",
                    onClick = { onToggleKeepScreenOn(!liveState.keepScreenOn) },
                    modifier = Modifier.weight(1f)
                )
                LiveQuickChip(
                    label = stringResource(
                        if (liveState.isCameraStreaming) R.string.live_stop_camera
                        else R.string.live_show_maya
                    ),
                    icon = if (liveState.isCameraStreaming) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam,
                    active = liveState.isCameraStreaming,
                    tag = "live_camera_toggle_button",
                    onClick = onToggleCamera,
                    modifier = Modifier.weight(1f)
                )
            }

            // Center Stage: Camera Preview (when active) + Reactive Orb + Thinking Pill + Tappable Captions + Actions
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(MayaDesignTokens.Space8))

                AnimatedVisibility(visible = liveState.isCameraStreaming) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LiveCameraPreviewCard(
                            onFrameCaptured = onSendVideoFrame,
                            onStopCamera = onStopCamera
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                MayaReactiveLiveOrb(
                    audioLevel = liveState.audioLevel,
                    isLive = liveState.isLive,
                    isMuted = liveState.isMuted,
                    isBusy = liveState.isConnecting || liveState.isReconnecting || liveState.isMayaThinking,
                    orbSize = orbSize,
                    accessibilityLabel = statusText
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Subtle "Maya is thinking" animated pill (never a frozen screen)
                if (liveState.isMayaThinking || liveState.isConnecting) {
                    MayaLiveThinkingPill(
                        label = statusText,
                        modifier = Modifier.testTag("live_thinking_chip")
                    )
                } else {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 340.dp)
                            .padding(horizontal = MayaDesignTokens.Space16)
                    )
                }

                // Tappable Live Captions Card (tap any line to copy)
                val captionLines = buildDisplayCaptionLines(liveState)
                AnimatedVisibility(
                    visible = captionLines.isNotEmpty(),
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(180))
                ) {
                    LiveTappableCaptionsCard(
                        turns = captionLines,
                        onCopyLine = onCopyCaptionLine,
                        modifier = Modifier.padding(top = MayaDesignTokens.Space16)
                    )
                }

                if (liveState.recentActions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(MayaDesignTokens.Space16))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
                    ) {
                        liveState.recentActions.take(4).forEach { actionItem ->
                            LiveActionFeedbackRow(item = actionItem)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(MayaDesignTokens.Space16))
            }

            // Bottom Live Call Controls: Mute | End | Voice Options (all >= 56dp targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val muteLabel = stringResource(
                    if (liveState.isMuted) R.string.maya_live_unmute else R.string.maya_live_mute
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = if (liveState.isMuted) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = muteLabel }
                            .clickable(
                                enabled = liveState.isLive,
                                role = Role.Button,
                                onClick = onToggleMute
                            )
                            .testTag("live_mute_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (liveState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (liveState.isMuted) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = muteLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val endLabel = stringResource(R.string.maya_live_end)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = MaterialTheme.colorScheme.error,
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = "End live voice call" }
                            .clickable(role = Role.Button, onClick = onEndLive)
                            .testTag("end_live_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onError,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = endLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val voiceOptionsLabel = stringResource(R.string.open_tools_sheet)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = voiceOptionsLabel }
                            .clickable(role = Role.Button, onClick = onOpenTools)
                            .testTag("live_voice_picker_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Voice",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Big, high-contrast, eyes-free Car / Hands-Free screen:
 * Keeps Live voice active even with screen off via MayaHandsFreeService,
 * reads incoming reminders aloud, and asks before calling or texting.
 */
@Composable
private fun CarHandsFreeStage(
    liveState: LiveSessionUiState,
    isHindiUi: Boolean,
    onToggleMute: () -> Unit,
    onEndLive: () -> Unit,
    onExitCarMode: () -> Unit,
    onCopyCaptionLine: (String) -> Unit
) {
    val statusHeadline = when {
        liveState.isReconnecting -> stringResource(R.string.live_reconnecting_chip)
        liveState.isConnecting -> stringResource(
            if (isHindiUi) R.string.maya_live_connecting_hi else R.string.maya_live_connecting
        )
        liveState.isMuted -> stringResource(R.string.maya_live_muted)
        liveState.isMayaThinking -> stringResource(
            if (isHindiUi) R.string.live_thinking_label_hi else R.string.live_thinking_label
        )
        liveState.isMayaSpeaking -> stringResource(R.string.speaking_now)
        else -> stringResource(
            if (isHindiUi) R.string.maya_live_active_hi else R.string.maya_live_active
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = MayaDesignTokens.Space8)
            .testTag("car_mode_stage"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Car Mode header + Exit pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(MayaDesignTokens.PillRadius)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.live_auto_stop_off_car),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(MayaDesignTokens.PillRadius),
                modifier = Modifier
                    .clip(RoundedCornerShape(MayaDesignTokens.PillRadius))
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Button, onClick = onExitCarMode)
                    .testTag("car_mode_exit_button")
            ) {
                Text(
                    text = stringResource(R.string.live_car_mode_exit),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Big uncluttered center orb & bold status
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (liveState.isReconnecting) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .testTag("live_reconnecting_chip")
                ) {
                    Text(
                        text = stringResource(R.string.live_reconnecting_chip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            MayaReactiveLiveOrb(
                audioLevel = liveState.audioLevel,
                isLive = liveState.isLive,
                isMuted = liveState.isMuted,
                isBusy = liveState.isConnecting || liveState.isReconnecting || liveState.isMayaThinking,
                orbSize = 216.dp,
                accessibilityLabel = statusHeadline
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = statusHeadline,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.live_car_mode_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .padding(horizontal = 16.dp)
            )

            val latestLine = liveState.mayaCaption.ifBlank { liveState.userCaption }
            if (latestLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(MayaDesignTokens.CardRadiusLarge),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .clip(RoundedCornerShape(MayaDesignTokens.CardRadiusLarge))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            RoundedCornerShape(MayaDesignTokens.CardRadiusLarge)
                        )
                        .clickable { onCopyCaptionLine(latestLine) }
                        .testTag("live_captions_box")
                ) {
                    Text(
                        text = latestLine,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(MayaDesignTokens.Space16)
                    )
                }
            }
        }

        // Giant driving-safe Mute & End buttons (76dp height)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .padding(vertical = MayaDesignTokens.Space16),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val muteLabel = stringResource(
                if (liveState.isMuted) R.string.maya_live_unmute else R.string.maya_live_mute
            )
            Surface(
                color = if (liveState.isMuted) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(MayaDesignTokens.CardRadiusLarge),
                modifier = Modifier
                    .weight(1f)
                    .height(76.dp)
                    .clip(RoundedCornerShape(MayaDesignTokens.CardRadiusLarge))
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = muteLabel }
                    .clickable(enabled = liveState.isLive, role = Role.Button, onClick = onToggleMute)
                    .testTag("live_mute_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (liveState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (liveState.isMuted) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = muteLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (liveState.isMuted) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(MayaDesignTokens.CardRadiusLarge),
                modifier = Modifier
                    .weight(1f)
                    .height(76.dp)
                    .clip(RoundedCornerShape(MayaDesignTokens.CardRadiusLarge))
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = "End live voice call" }
                    .clickable(role = Role.Button, onClick = onEndLive)
                    .testTag("end_live_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.maya_live_end),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onError
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveQuickChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = modifier
            .clip(RoundedCornerShape(MayaDesignTokens.CardRadius))
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                RoundedCornerShape(MayaDesignTokens.CardRadius)
            )
            .minimumInteractiveComponentSize()
            .semantics {
                selected = active
                contentDescription = label
            }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MayaLiveThinkingPill(
    label: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "live_thinking_dots")
    val dot1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, delayMillis = 0, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ld1"
    )
    val dot2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, delayMillis = 140, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ld2"
    )
    val dot3 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, delayMillis = 280, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ld3"
    )

    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(MayaDesignTokens.PillRadius),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(dot1, dot2, dot3).forEach { wave ->
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationY = -wave * 5f
                            alpha = 0.35f + wave * 0.65f
                        }
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun LiveTappableCaptionsCard(
    turns: List<LiveTranscriptTurn>,
    onCopyLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadiusLarge),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                RoundedCornerShape(MayaDesignTokens.CardRadiusLarge)
            )
            .testTag("live_captions_box")
    ) {
        Column(
            modifier = Modifier.padding(MayaDesignTokens.Space16),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live captions",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.live_tap_caption_to_copy),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            turns.takeLast(8).forEachIndexed { idx, turn ->
                val isUser = turn.role == "user"
                Surface(
                    color = if (isUser) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .minimumInteractiveComponentSize()
                        .semantics {
                            contentDescription = "${if (isUser) "You" else "Maya"}: ${turn.text}. Tap to copy."
                        }
                        .clickable(role = Role.Button) { onCopyLine(turn.text) }
                        .testTag("live_caption_line_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isUser) "You" else "Maya",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isUser) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = turn.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun buildDisplayCaptionLines(liveState: LiveSessionUiState): List<LiveTranscriptTurn> {
    if (liveState.transcriptHistory.isNotEmpty()) return liveState.transcriptHistory
    val fallback = mutableListOf<LiveTranscriptTurn>()
    if (liveState.userCaption.isNotBlank()) {
        fallback.add(LiveTranscriptTurn(role = "user", text = liveState.userCaption))
    }
    if (liveState.mayaCaption.isNotBlank()) {
        fallback.add(LiveTranscriptTurn(role = "assistant", text = liveState.mayaCaption))
    }
    return fallback
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun LiveActionFeedbackRow(item: LiveActionLogItem) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                RoundedCornerShape(MayaDesignTokens.CardRadius)
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = MayaDesignTokens.Space16, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (item.success) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (item.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (item.success) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.detail.isNotBlank()) {
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
