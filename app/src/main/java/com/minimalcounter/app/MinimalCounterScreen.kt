package com.minimalcounter.app

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.minimalcounter.app.ui.theme.BlackButtonPressedTint
import com.minimalcounter.app.ui.theme.DmSansFontFamily
import com.minimalcounter.app.ui.theme.PureBlack
import com.minimalcounter.app.ui.theme.PureWhite
import com.minimalcounter.app.ui.theme.ScrimBackdrop
import com.minimalcounter.app.ui.theme.ScrimBackdropNoBlurFallback
import com.minimalcounter.app.ui.theme.SheetHandleColor
import com.minimalcounter.app.ui.theme.TransitionBadgeBorder
import com.minimalcounter.app.ui.theme.WhiteButtonPressedTint
import kotlin.math.pow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val HOLD_DURATION_MS = 7000L
internal val EaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

internal data class EmergeState(
    val translationYDp: Float,
    val scale: Float,
    val alpha: Float,
)

internal fun optimalCountFontSizeSp(value: Int, screenWidthDp: Float): TextUnit {
    val len = value.toString().length
    val sizeSp = when {
        len <= 2 -> (screenWidthDp * 0.34f).coerceIn(108.8f, 168f)
        len == 3 -> (screenWidthDp * 0.26f).coerceIn(86.4f, 131.2f)
        len == 4 -> (screenWidthDp * 0.20f).coerceIn(67.2f, 102.4f)
        else -> (screenWidthDp * 0.15f).coerceIn(51.2f, 76.8f)
    }
    return sizeSp.sp
}

internal fun computeEmergeState(progress: Float): EmergeState {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val emergeProgress = ((clampedProgress - 0.12f) / 0.72f).coerceIn(0f, 1f)
    val easedEmerge = 1f - (1f - emergeProgress).pow(3)
    val translationYDp = (1f - easedEmerge) * 28f
    val scale = 0.92f + easedEmerge * 0.08f
    val alpha = ((clampedProgress - 0.18f) / 0.42f).coerceIn(0f, 1f)
    return EmergeState(
        translationYDp = translationYDp,
        scale = scale,
        alpha = alpha,
    )
}

private class AnimationJobHolder {
    var holdJob: Job? = null
    var retractionJob: Job? = null
    var modalGuardJob: Job? = null
}

@Composable
fun MinimalCounterScreen(
    initialCount: Int,
    onPersistCount: (Int) -> Unit,
    feedbackEngine: TactileFeedbackEngine,
    onNavigateBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val jobs = remember { AnimationJobHolder() }

    var count by rememberSaveable { mutableIntStateOf(initialCount) }
    var previewValue by remember { mutableIntStateOf(count + 1) }
    var sheetBaseCount by remember { mutableIntStateOf(count) }
    var isHolding by remember { mutableStateOf(false) }
    var isModalOpen by remember { mutableStateOf(false) }
    var modalInteractive by remember { mutableStateOf(false) }

    val curtainTopFraction = remember { Animatable(1f) }
    val previewTranslationYDp = remember { Animatable(28f) }
    val previewScale = remember { Animatable(0.92f) }
    val previewAlpha = remember { Animatable(0f) }

    val countScale by animateFloatAsState(
        targetValue = if (isHolding) 0.955f else 1f,
        animationSpec = tween(durationMillis = 350, easing = EaseOutExpo),
        label = "countScale",
    )

    val overlayAlpha by animateFloatAsState(
        targetValue = if (isModalOpen) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = EaseOutExpo),
        label = "overlayAlpha",
    )

    val sheetSlideFraction by animateFloatAsState(
        targetValue = if (isModalOpen) 0f else 1.05f,
        animationSpec = tween(durationMillis = 420, easing = EaseOutExpo),
        label = "sheetSlideFraction",
    )

    val supportsHardwareBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val blurRadius by animateDpAsState(
        targetValue = if (isModalOpen) 18.dp else 0.dp,
        animationSpec = tween(durationMillis = 320, easing = EaseOutExpo),
        label = "backgroundBlurRadius",
    )

    val latestIsHolding by rememberUpdatedState(isHolding)
    val latestIsModalOpen by rememberUpdatedState(isModalOpen)

    fun retractCurtain(keepPreviewCentered: Boolean) {
        jobs.retractionJob?.cancel()
        jobs.retractionJob = scope.launch {
            launch {
                curtainTopFraction.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 550, easing = EaseOutExpo),
                )
            }
            if (!keepPreviewCentered) {
                launch {
                    previewTranslationYDp.animateTo(
                        targetValue = 28f,
                        animationSpec = tween(durationMillis = 550, easing = EaseOutExpo),
                    )
                }
                launch {
                    previewScale.animateTo(
                        targetValue = 0.92f,
                        animationSpec = tween(durationMillis = 550, easing = EaseOutExpo),
                    )
                }
                launch {
                    previewAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 450, easing = EaseOutExpo),
                    )
                }
            }
        }
    }

    fun openConfirmationSheet() {
        jobs.modalGuardJob?.cancel()
        sheetBaseCount = count
        isModalOpen = true
        modalInteractive = false
        jobs.modalGuardJob = scope.launch {
            delay(280L)
            if (isModalOpen) {
                modalInteractive = true
            }
        }
    }

    fun closeConfirmationSheet(isConfirmed: Boolean) {
        jobs.modalGuardJob?.cancel()
        isModalOpen = false
        modalInteractive = false
        retractCurtain(keepPreviewCentered = isConfirmed)
    }

    fun handleConfirmAction() {
        if (!modalInteractive || !isModalOpen) return
        val newCount = count + 1
        count = newCount
        onPersistCount(newCount)
        closeConfirmationSheet(isConfirmed = true)
        feedbackEngine.playConfirm()
    }

    fun handleCancelAction() {
        if (!modalInteractive || !isModalOpen) return
        feedbackEngine.playCancel()
        closeConfirmationSheet(isConfirmed = false)
    }

    fun startHold() {
        if (isHolding || isModalOpen) return

        jobs.retractionJob?.cancel()
        jobs.retractionJob = null
        jobs.holdJob?.cancel()
        jobs.holdJob = null

        isHolding = true
        previewValue = count + 1
        feedbackEngine.playHoldStart()

        jobs.holdJob = scope.launch {
            val startNanos = System.nanoTime()
            curtainTopFraction.snapTo(1f)
            previewTranslationYDp.snapTo(28f)
            previewScale.snapTo(0.92f)
            previewAlpha.snapTo(0f)

            var lastTriggeredSecond = 0
            while (isActive && isHolding) {
                withFrameNanos { }
                if (!isHolding) break

                val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0
                val progress = (elapsedMs / HOLD_DURATION_MS).toFloat().coerceIn(0f, 1f)

                curtainTopFraction.snapTo(1f - progress)
                val emerge = computeEmergeState(progress)
                previewTranslationYDp.snapTo(emerge.translationYDp)
                previewScale.snapTo(emerge.scale)
                previewAlpha.snapTo(emerge.alpha)

                val completedSeconds = (elapsedMs / 1000.0).toInt()
                if (completedSeconds > lastTriggeredSecond && completedSeconds < 7) {
                    lastTriggeredSecond = completedSeconds
                    feedbackEngine.playHoldSecond(completedSeconds)
                }

                if (progress >= 1f) {
                    isHolding = false
                    curtainTopFraction.snapTo(0f)
                    previewTranslationYDp.snapTo(0f)
                    previewScale.snapTo(1f)
                    previewAlpha.snapTo(1f)
                    feedbackEngine.playHoldComplete()
                    openConfirmationSheet()
                    break
                }
            }
        }
    }

    fun cancelHold() {
        if (!isHolding) return
        isHolding = false
        jobs.holdJob?.cancel()
        jobs.holdJob = null
        retractCurtain(keepPreviewCentered = false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                cancelHold()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(enabled = isModalOpen || isHolding) {
        if (isModalOpen) {
            if (modalInteractive) {
                handleCancelAction()
            }
        } else if (isHolding) {
            cancelHold()
        }
    }

    val backInteractionSource = remember { MutableInteractionSource() }
    val isBackPressed by backInteractionSource.collectIsPressedAsState()
    val backScale by animateFloatAsState(
        targetValue = if (isBackPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 160, easing = EaseOutExpo),
        label = "backScale",
    )
    val backTintAlpha by animateFloatAsState(
        targetValue = if (isBackPressed) 0.10f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "backTintAlpha",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        val screenWidthDp = maxWidth.value

        // Background layers (0–3) blurred together behind the sharp confirmation sheet.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (supportsHardwareBlur && blurRadius > 0.dp) {
                        Modifier.blur(
                            radius = blurRadius,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle,
                        )
                    } else {
                        Modifier
                    }
                ),
        ) {
            // Layer 0: Base pure black screen and current count.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CounterNumberText(
                value = count,
                color = PureWhite,
                screenWidthDp = screenWidthDp,
                modifier = Modifier.graphicsLayer {
                    scaleX = countScale
                    scaleY = countScale
                },
            )
        }

        // Layer 1: Rising pure white curtain and emerging black preview.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val curtainY = size.height * curtainTopFraction.value.coerceIn(0f, 1f)
                    if (curtainY < size.height) {
                        clipRect(left = 0f, top = curtainY, right = size.width, bottom = size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
                .background(PureWhite)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CounterNumberText(
                value = previewValue,
                color = PureBlack,
                screenWidthDp = screenWidthDp,
                modifier = Modifier.graphicsLayer {
                    translationY = previewTranslationYDp.value.dp.toPx()
                    scaleX = previewScale.value
                    scaleY = previewScale.value
                    alpha = previewAlpha.value
                },
            )
        }

        // Layer 2: Full-screen 7.0-second long-hold touch surface.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = "Press and hold for 7 seconds to increase the counter"
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        if (latestIsModalOpen || latestIsHolding) return@awaitEachGesture

                        down.consume()
                        val activePointerId = down.id
                        startHold()

                        while (true) {
                            val event = awaitPointerEvent()
                            val tracked = event.changes.firstOrNull { it.id == activePointerId }
                            if (tracked == null || tracked.changedToUpIgnoreConsumed() || !tracked.pressed) {
                                tracked?.consume()
                                cancelHold()
                                break
                            }
                            tracked.consume()
                        }
                    }
                },
        )

        // Layer 3a: White back arrow visual clipped above the curtain edge.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val curtainY = size.height * curtainTopFraction.value.coerceIn(0f, 1f)
                    if (curtainY > 0f) {
                        clipRect(left = 0f, top = 0f, right = size.width, bottom = curtainY) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
        ) {
            BackArrowVisual(
                iconColor = PureWhite,
                tintColor = PureWhite.copy(alpha = backTintAlpha),
                scale = backScale,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 20.dp, start = 16.dp),
            )
        }

        // Layer 3b: Black back arrow visual clipped below the curtain edge.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val curtainY = size.height * curtainTopFraction.value.coerceIn(0f, 1f)
                    if (curtainY < size.height) {
                        clipRect(left = 0f, top = curtainY, right = size.width, bottom = size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
        ) {
            BackArrowVisual(
                iconColor = PureBlack,
                tintColor = PureBlack.copy(alpha = backTintAlpha),
                scale = backScale,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 20.dp, start = 16.dp),
            )
        }

        // Layer 3c: Interactive hit target for the top-left back button.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 20.dp, start = 16.dp)
                .size(48.dp)
                .clip(CircleShape)
                .semantics { contentDescription = "Go back" }
                .clickable(
                    interactionSource = backInteractionSource,
                    indication = null,
                    role = Role.Button,
                ) {
                    feedbackEngine.playBackTap()
                    if (isHolding) {
                        cancelHold()
                    } else {
                        onNavigateBack()
                    }
                },
        )
        }

        // Layer 4: Custom monochrome confirmation bottom sheet overlay.
        if (isModalOpen || overlayAlpha > 0.001f || sheetSlideFraction < 1.049f) {
            ConfirmationBottomSheetOverlay(
                transitionText = "$sheetBaseCount → ${sheetBaseCount + 1}",
                overlayAlpha = overlayAlpha,
                sheetSlideFraction = sheetSlideFraction,
                isModalOpen = isModalOpen,
                modalInteractive = modalInteractive,
                onScrimTap = ::handleCancelAction,
                onCancel = ::handleCancelAction,
                onConfirm = ::handleConfirmAction,
            )
        }
    }
}

@Composable
private fun CounterNumberText(
    value: Int,
    color: Color,
    screenWidthDp: Float,
    modifier: Modifier = Modifier,
) {
    val fontSize = optimalCountFontSizeSp(value = value, screenWidthDp = screenWidthDp)
    Text(
        text = value.toString(),
        color = color,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        style = TextStyle(
            fontFamily = DmSansFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = fontSize,
            lineHeight = fontSize,
            letterSpacing = (-0.04).em,
            fontFeatureSettings = "tnum",
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        modifier = modifier,
    )
}

@Composable
private fun BackArrowVisual(
    iconColor: Color,
    tintColor: Color,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(tintColor),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            val s = size.width / 24f
            val stroke = Stroke(
                width = 1.75.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
            drawLine(
                color = iconColor,
                start = Offset(19f * s, 12f * s),
                end = Offset(5f * s, 12f * s),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round,
            )
            val chevron = Path().apply {
                moveTo(12f * s, 19f * s)
                lineTo(5f * s, 12f * s)
                lineTo(12f * s, 5f * s)
            }
            drawPath(
                path = chevron,
                color = iconColor,
                style = stroke,
            )
        }
    }
}

@Composable
private fun ConfirmationBottomSheetOverlay(
    transitionText: String,
    overlayAlpha: Float,
    sheetSlideFraction: Float,
    isModalOpen: Boolean,
    modalInteractive: Boolean,
    onScrimTap: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val latestIsModalOpen by rememberUpdatedState(isModalOpen)
    val sheetShape = remember { RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) }
    val scrimInteractionSource = remember { MutableInteractionSource() }

    val cancelInteractionSource = remember { MutableInteractionSource() }
    val isCancelPressed by cancelInteractionSource.collectIsPressedAsState()
    val cancelScale by animateFloatAsState(
        targetValue = if (isCancelPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 160, easing = EaseOutExpo),
        label = "cancelScale",
    )
    val cancelOverlayTint by animateColorAsState(
        targetValue = if (isCancelPressed) BlackButtonPressedTint else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "cancelOverlayTint",
    )

    val confirmInteractionSource = remember { MutableInteractionSource() }
    val isConfirmPressed by confirmInteractionSource.collectIsPressedAsState()
    val confirmScale by animateFloatAsState(
        targetValue = if (isConfirmPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 160, easing = EaseOutExpo),
        label = "confirmScale",
    )
    val confirmFillColor by animateColorAsState(
        targetValue = if (isConfirmPressed) WhiteButtonPressedTint else PureWhite,
        animationSpec = tween(durationMillis = 200),
        label = "confirmFillColor",
    )

    val scrimColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ScrimBackdrop
    } else {
        ScrimBackdropNoBlurFallback
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha }
            .background(scrimColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isModalOpen) {
                        Modifier.clickable(
                            interactionSource = scrimInteractionSource,
                            indication = null,
                            onClick = onScrimTap,
                        )
                    } else {
                        Modifier
                    }
                ),
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = size.height * sheetSlideFraction
                }
                .clip(sheetShape)
                .background(PureBlack)
                .drawWithContent {
                    drawContent()
                    val strokePx = 1.dp.toPx()
                    val inset = strokePx / 2f
                    val radius = (28.dp.toPx() - inset).coerceAtLeast(0f)
                    val topBorderPath = Path().apply {
                        moveTo(inset, inset + radius)
                        arcTo(
                            rect = Rect(inset, inset, inset + 2f * radius, inset + 2f * radius),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false,
                        )
                        lineTo(size.width - inset - radius, inset)
                        arcTo(
                            rect = Rect(
                                size.width - inset - 2f * radius,
                                inset,
                                size.width - inset,
                                inset + 2f * radius,
                            ),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false,
                        )
                    }
                    drawPath(
                        path = topBorderPath,
                        color = PureWhite,
                        style = Stroke(width = strokePx),
                    )
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        if (!latestIsModalOpen) return@awaitEachGesture
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 12.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 3.dp)
                            .clip(CircleShape)
                            .background(SheetHandleColor),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .border(width = 1.dp, color = TransitionBadgeBorder, shape = CircleShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = transitionText,
                            color = PureWhite,
                            style = TextStyle(
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                letterSpacing = 0.18.em,
                                fontFeatureSettings = "tnum",
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }

                    Text(
                        text = "Increase count?",
                        color = PureWhite,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp),
                        style = TextStyle(
                            fontFamily = DmSansFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 22.sp,
                            letterSpacing = (-0.02).em,
                        ),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .graphicsLayer {
                                scaleX = cancelScale
                                scaleY = cancelScale
                            }
                            .clip(CircleShape)
                            .background(PureBlack)
                            .background(cancelOverlayTint)
                            .border(width = 1.dp, color = PureWhite, shape = CircleShape)
                            .clickable(
                                interactionSource = cancelInteractionSource,
                                indication = null,
                                enabled = modalInteractive,
                                role = Role.Button,
                                onClick = onCancel,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Cancel",
                            color = PureWhite,
                            style = TextStyle(
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                letterSpacing = 0.02.em,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .graphicsLayer {
                                scaleX = confirmScale
                                scaleY = confirmScale
                            }
                            .clip(CircleShape)
                            .background(confirmFillColor)
                            .border(width = 1.dp, color = PureWhite, shape = CircleShape)
                            .clickable(
                                interactionSource = confirmInteractionSource,
                                indication = null,
                                enabled = modalInteractive,
                                role = Role.Button,
                                onClick = onConfirm,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Confirm",
                            color = PureBlack,
                            style = TextStyle(
                                fontFamily = DmSansFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                letterSpacing = 0.02.em,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                    }
                }
            }
        }
    }
}
