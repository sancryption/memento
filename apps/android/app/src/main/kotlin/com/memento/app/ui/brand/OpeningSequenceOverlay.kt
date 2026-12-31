package com.memento.app.ui.brand

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.memento.app.ui.components.MementoIcons
import com.memento.app.ui.theme.MementoMotion
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.MementoType
import kotlinx.coroutines.launch

/**
 * Approved Memento v2.0.0 opening sequence following `DESIGN.md` v2.0.0 §7.1:
 * - Warm off-white / dark ground with subtle soft-greige organic corner shape
 * - Static hourglass frame with falling sand
 * - Masked tagline ("Review before cleanup") & "Memento" wordmark reveal
 * - Expanding hairline rule
 * - Contrasting base wave with yellow "Open Library" action
 */
@Composable
fun OpeningSequenceOverlay(
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    autoEnter: Boolean = false,
) {
    val colors = MementoTheme.colors
    val played = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val restored = remember { played.value }
    androidx.compose.runtime.SideEffect { played.value = true }
    val reducedMotion = MementoTheme.reducedMotion || restored
    val scope = rememberCoroutineScope()

    val taglineReveal = remember { Animatable(if (reducedMotion) 0f else 1f) }
    val wordmarkReveal = remember { Animatable(if (reducedMotion) 0f else 1f) }
    val blobProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val waveProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val ruleScale = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val subtitleAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val footerAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val footerOffset = remember { Animatable(if (reducedMotion) 0f else 1f) }
    val curtainExit = remember { Animatable(0f) }

    var isExiting by remember { mutableStateOf(false) }

    var remaining by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableLongStateOf(3_800L) }
    val ready = remaining == 0L
    val currentEnter by androidx.compose.runtime.rememberUpdatedState(onOpenLibrary)
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        var started: Long? = null
        val timer = scope.launch {
            androidx.compose.runtime.withFrameNanos { }
            started = android.os.SystemClock.elapsedRealtime()
            kotlinx.coroutines.delay(remaining)
            remaining = 0L
            if (autoEnter) currentEnter()
        }
        onPauseOrDispose {
            timer.cancel()
            started?.let { remaining = (remaining - (android.os.SystemClock.elapsedRealtime() - it)).coerceAtLeast(0L) }
        }
    }

    fun enterLibrary() {
        if (!ready || isExiting) return
        isExiting = true
        if (reducedMotion) {
            onOpenLibrary()
            return
        }
        scope.launch {
            curtainExit.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = MementoMotion.OPENING_EXIT_CURTAIN_MS,
                    easing = MementoMotion.Editorial,
                ),
            )
            onOpenLibrary()
        }
    }

    BackHandler { /* Only Open Library completes onboarding. */ }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            taglineReveal.snapTo(0f)
            wordmarkReveal.snapTo(0f)
            blobProgress.snapTo(1f)
            waveProgress.snapTo(1f)
            ruleScale.snapTo(1f)
            subtitleAlpha.snapTo(1f)
            footerAlpha.snapTo(1f)
            footerOffset.snapTo(0f)
            return@LaunchedEffect
        }
        launch {
            blobProgress.animateTo(1f, tween(MementoMotion.BLOB_DURATION_MS, MementoMotion.BLOB_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            waveProgress.animateTo(1f, tween(MementoMotion.WAVE_DURATION_MS, MementoMotion.WAVE_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            taglineReveal.animateTo(0f, tween(MementoMotion.TAGLINE_DURATION_MS, MementoMotion.TAGLINE_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            wordmarkReveal.animateTo(0f, tween(MementoMotion.WORDMARK_DURATION_MS, MementoMotion.WORDMARK_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            ruleScale.animateTo(1f, tween(MementoMotion.HAIRLINE_RULE_DURATION_MS, MementoMotion.HAIRLINE_RULE_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            subtitleAlpha.animateTo(1f, tween(MementoMotion.SUBTITLE_DURATION_MS, MementoMotion.SUBTITLE_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            footerAlpha.animateTo(1f, tween(MementoMotion.ENTER_BUTTON_DURATION_MS, MementoMotion.ENTER_BUTTON_DELAY_MS, MementoMotion.Editorial))
        }
        launch {
            footerOffset.animateTo(0f, tween(MementoMotion.ENTER_BUTTON_DURATION_MS, MementoMotion.ENTER_BUTTON_DELAY_MS, MementoMotion.Editorial))
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("opening_sequence_overlay")
            .graphicsLayer {
                translationY = -size.height * curtainExit.value
            }
            .background(colors.canvas),
    ) {
        // Subtle organic soft-greige corner shape settling in
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 76.dp, y = (-68).dp)
                .size(width = 240.dp, height = 224.dp)
                .graphicsLayer {
                    val s = 0.86f + 0.14f * blobProgress.value
                    scaleX = s
                    scaleY = s
                    translationX = 12.dp.toPx() * (1f - blobProgress.value)
                    translationY = (-12).dp.toPx() * (1f - blobProgress.value)
                }
                .background(
                    color = colors.module,
                    shape = RoundedCornerShape(
                        topStart = 128.dp,
                        topEnd = 108.dp,
                        bottomStart = 136.dp,
                        bottomEnd = 100.dp,
                    ),
                ),
        )

        // Contrasting base wave rising into rest position
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(176.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                .graphicsLayer {
                    translationY = 14.dp.toPx() * (1f - waveProgress.value)
                },
        ) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(0f, h * 0.21f)
                cubicTo(w * 0.17f, h * 0.07f, w * 0.34f, h * 0.28f, w * 0.52f, h * 0.16f)
                cubicTo(w * 0.69f, h * 0.06f, w * 0.85f, h * 0.06f, w, h * 0.16f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path = path, color = if (colors.isDark) MementoTheme.palette(false).canvas else colors.chromeDark)
        }

        // Centered choreography column
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 68.dp, bottom = 152.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            OpeningHourglass(reducedMotion)

            Spacer(modifier = Modifier.height(22.dp))

            Box(modifier = Modifier.clipToBounds()) {
                Text(
                    text = "Review before cleanup",
                    style = MementoType.openingTagline,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        translationY = size.height * 1.2f * taglineReveal.value
                    },
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Box(modifier = Modifier.clipToBounds()) {
                Text(
                    text = "Memento",
                    style = MementoType.openingWordmark,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        translationY = size.height * 1.15f * wordmarkReveal.value
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .width(156.dp)
                    .height(1.5.dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin.Center
                        scaleX = ruleScale.value
                    }
                    .background(colors.ink),
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Choose how long to keep each capture.",
                style = MementoType.metadata,
                color = colors.inkMetadata,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(subtitleAlpha.value),
            )
        }

        // Bottom action on the wave
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp)
                .alpha(footerAlpha.value)
                .graphicsLayer {
                    translationY = 12.dp.toPx() * footerOffset.value
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!autoEnter) Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("opening_enter_button")
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accent)
                    .then(if (colors.isDark) Modifier.border(2.dp, colors.accent, RoundedCornerShape(14.dp)) else Modifier)
                    .clickable(enabled = ready && !isExiting) { enterLibrary() }
                    .padding(horizontal = 20.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = "Open Library"
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Open Library",
                    style = MementoType.button,
                    color = colors.accentInk,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = MementoIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.accentInk,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Expiration means review only",
                style = MementoType.navLabel,
                color = if (colors.isDark) MementoTheme.palette(false).ink else colors.chromeDarkMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}
