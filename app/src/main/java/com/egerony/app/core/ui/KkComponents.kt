package com.egerony.app.core.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGoldSoft
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSuccess
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgSurfaceHigh
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary

/*
 * Koobkit 1.6.0 design kit (black + gold). Used by the redesigned screens (Home, Tournaments, Live, Chat,
 * Profile, Menu, History, Invite). Rules: gold = main accent; green ONLY for LIVE / online / success.
 */

/** Large rounded gold call-to-action (e.g. "Daawo LIVE", "Ku biir", "Hubi"). Light haptic tick on tap. */
@Composable
fun GoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(height / 2),
        contentPadding = PaddingValues(horizontal = 20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = EgGreen,
            contentColor = EgOnGreen,
            disabledContainerColor = EgGreen.copy(alpha = 0.35f),
            disabledContentColor = EgOnGreen.copy(alpha = 0.6f)
        )
    ) {
        leading?.invoke(this)
        if (leading != null) Spacer(Modifier.size(8.dp))
        Text(text = text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (trailing != null) Spacer(Modifier.size(8.dp))
        trailing?.invoke(this)
    }
}

/** Dark secondary button with a thin gold (or neutral) outline (e.g. "Watch", "Notify", "View Details"). */
@Composable
fun DarkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    goldOutline: Boolean = true,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    OutlinedButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(height / 2),
        contentPadding = PaddingValues(horizontal = 16.dp),
        border = BorderStroke(1.dp, if (goldOutline) EgGoldBorder else EgOutline),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = EgSurface, contentColor = EgTextPrimary)
    ) {
        leading?.invoke(this)
        if (leading != null) Spacer(Modifier.size(6.dp))
        Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (trailing != null) Spacer(Modifier.size(6.dp))
        trailing?.invoke(this)
    }
}

/** Dark elevated card with a thin gold-grey border. [glow] = stronger gold border (hero / featured cards). */
@Composable
fun KkCard(
    modifier: Modifier = Modifier,
    glow: Boolean = false,
    onClick: (() -> Unit)? = null,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(EgSurface)
            .border(1.dp, if (glow) EgGoldBorder else EgOutline, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

/** Compact chip: selected = solid gold with dark text; otherwise dark with a neutral border. */
@Composable
fun KkChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) EgGreen else EgSurfaceHigh)
            .then(if (selected) Modifier else Modifier.border(1.dp, EgOutline, shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        leading?.invoke()
        Text(
            text = text,
            color = if (selected) EgOnGreen else EgTextPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

enum class KkStatus { LIVE, OPEN, UPCOMING, ONGOING, FINISHED, COMPLETED }

/** Small status pill: LIVE (red), Open (green), Upcoming (blue), Finished (grey), Completed (green). */
@Composable
fun KkStatusPill(status: KkStatus, modifier: Modifier = Modifier, label: String? = null) {
    val (bg, fg, defaultText) = when (status) {
        KkStatus.LIVE -> Triple(EgLiveRed, Color.White, "LIVE")
        KkStatus.OPEN -> Triple(EgSuccess.copy(alpha = 0.18f), EgSuccess, "Open")
        KkStatus.UPCOMING -> Triple(Color(0xFF3B82F6).copy(alpha = 0.20f), Color(0xFF7DB0FF), "Upcoming")
        KkStatus.ONGOING -> Triple(EgGreen.copy(alpha = 0.18f), EgGreen, "Ongoing")
        KkStatus.FINISHED -> Triple(EgSurfaceHigh, EgTextMuted, "Finished")
        KkStatus.COMPLETED -> Triple(EgSuccess, Color.White, "Completed")
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (status == KkStatus.LIVE) Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
        Text(text = label ?: defaultText, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Moving gold-tinted shimmer used by skeletons (battery friendly: one infinite float). */
@Composable
fun shimmerBrush(): Brush {
    val t = rememberInfiniteTransition(label = "kk_shimmer")
    val x by t.animateFloat(
        initialValue = -400f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "kk_shimmer_x"
    )
    return Brush.linearGradient(
        colors = listOf(EgSurfaceHigh, EgGoldSoft.copy(alpha = 0.28f), EgSurfaceHigh),
        start = androidx.compose.ui.geometry.Offset(x, 0f),
        end = androidx.compose.ui.geometry.Offset(x + 400f, 0f)
    )
}

/** One grey-gold loading block. Use several to sketch a screen while data loads (instead of a spinner). */
@Composable
fun SkeletonBox(modifier: Modifier = Modifier, height: Dp = 16.dp, radius: Dp = 10.dp) {
    Box(modifier = modifier.height(height).clip(RoundedCornerShape(radius)).background(shimmerBrush()))
}

/** A loading card that looks like a list row (image + two lines). */
@Composable
fun SkeletonRowCard(modifier: Modifier = Modifier) {
    KkCard(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SkeletonBox(Modifier.size(64.dp), height = 64.dp, radius = 14.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(Modifier.fillMaxWidth(0.7f), height = 16.dp)
                SkeletonBox(Modifier.fillMaxWidth(0.45f), height = 12.dp)
            }
        }
    }
}

/** Skeleton list: [count] row cards. */
@Composable
fun SkeletonList(count: Int = 4, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(count) { SkeletonRowCard() }
    }
}

/**
 * Premium empty state: a gold-ringed icon, bold title, short Somali text and an optional gold button.
 * [icon] is any composable (emoji Text, Icon or an Image from the hero set).
 */
@Composable
fun KkEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    ctaText: String? = null,
    onCta: (() -> Unit)? = null,
    icon: @Composable () -> Unit = { Text("\uD83C\uDFC6", fontSize = 40.sp) }
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(EgGoldSoft)
                .border(1.5.dp, EgGoldBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) { icon() }
        Text(text = title, color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(text = body, color = EgTextMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
        if (ctaText != null && onCta != null) {
            Spacer(Modifier.height(6.dp))
            GoldButton(text = ctaText, onClick = onCta)
        }
    }
}

/** Section header: bold title on the left, optional gold "See All >" on the right. */
@Composable
fun KkSectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null, horizontalPadding: Dp = 0.dp) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, color = EgTextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        if (action != null && onAction != null) {
            Text(
                text = "$action  \u203A",
                color = EgGreen,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onAction).padding(6.dp)
            )
        }
    }
}
