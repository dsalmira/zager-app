package com.zager.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zager.app.ui.theme.LocalZagerColors

enum class ZagerHomeTab(val labelVi: String) {
    INBOX("Tin nhắn"),
    FEED("Bảng tin"),
    CALLS("Cuộc gọi"),
    PROFILE("Cá nhân")
}

class ZagerHaptics(
    private val onTap: () -> Unit,
    private val onConfirm: () -> Unit
) {
    fun tap() = onTap()
    fun confirm() = onConfirm()
}

@Composable
fun rememberZagerHaptics(): ZagerHaptics {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) {
        ZagerHaptics(
            onTap = { runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } },
            onConfirm = { runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } }
        )
    }
}

/** Shared high-performance shimmer skeleton (consolidates duplicate helpers). */
@Composable
fun ZagerShimmerBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val zc = LocalZagerColors.current
    val transition = rememberInfiniteTransition(label = "zager_shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 960f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "zager_shimmer_shift"
    )
    val base = if (zc.isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF0F172A).copy(alpha = 0.06f)
    val hi = if (zc.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFF0F172A).copy(alpha = 0.12f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(base, hi, base),
                    start = Offset(shift - 320f, 0f),
                    end = Offset(shift, 140f)
                )
            )
    )
}

/** Geometric Zager brand mark drawn via Canvas (gradient dark-navy squircle + neon Z). */
@Composable
fun ZagerBrandMark(
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
    showGlow: Boolean = true
) {
    val zc = LocalZagerColors.current
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cr = CornerRadius(w * 0.25f, h * 0.25f)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF0F172A), Color(0xFF060A12)),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = cr
        )
        if (showGlow) {
            drawRoundRect(
                brush = Brush.radialGradient(
                    colors = listOf(zc.accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = w * 0.62f
                ),
                cornerRadius = cr
            )
        }
        drawRoundRect(
            color = Color.White.copy(alpha = 0.16f),
            cornerRadius = cr,
            style = Stroke(width = (w * 0.025f).coerceAtLeast(1f))
        )
        val zPath = Path().apply {
            moveTo(w * 0.29f, h * 0.29f)
            lineTo(w * 0.71f, h * 0.29f)
            lineTo(w * 0.71f, h * 0.385f)
            lineTo(w * 0.445f, h * 0.615f)
            lineTo(w * 0.71f, h * 0.615f)
            lineTo(w * 0.71f, h * 0.71f)
            lineTo(w * 0.29f, h * 0.71f)
            lineTo(w * 0.29f, h * 0.615f)
            lineTo(w * 0.555f, h * 0.385f)
            lineTo(w * 0.29f, h * 0.385f)
            close()
        }
        drawPath(
            path = zPath,
            brush = Brush.linearGradient(
                colors = listOf(zc.accent, zc.accentEnd),
                start = Offset(w * 0.28f, h * 0.28f),
                end = Offset(w * 0.72f, h * 0.72f)
            )
        )
        drawPath(
            path = zPath,
            color = zc.accent.copy(alpha = 0.35f),
            style = Stroke(
                width = (w * 0.015f).coerceAtLeast(0.8f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/** Pill-shaped search bar with translucent glass surface. */
@Composable
fun ZagerPillSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val zc = LocalZagerColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(999.dp),
        color = zc.glassSurface,
        border = BorderStroke(1.dp, zc.glassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(zc.accentText),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Xóa tìm kiếm",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable { onValueChange("") }
                )
            }
        }
    }
}

/** Accent gradient primary action button. */
@Composable
fun ZagerGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 50.dp,
    cornerRadius: Dp = 16.dp,
    leading: (@Composable RowScope.() -> Unit)? = null
) {
    val zc = LocalZagerColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (enabled) {
        zc.accentBrush
    } else {
        Brush.linearGradient(listOf(zc.glassSurfaceAlt, zc.glassSurfaceAlt))
    }
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bgBrush)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leading != null) leading()
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (enabled) zc.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Floating Pill Glass 4-tab Bottom Navigation Bar (silky 60-120fps, 0 live blur). */
@Composable
fun ZagerFloatingBottomBar(
    selectedTab: ZagerHomeTab,
    unreadInboxCount: Int,
    missedCallCount: Int,
    onSelectTab: (ZagerHomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val zc = LocalZagerColors.current
    val haptics = rememberZagerHaptics()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .shadow(
                    elevation = if (zc.isDark) 20.dp else 14.dp,
                    shape = RoundedCornerShape(999.dp),
                    ambientColor = Color.Black.copy(alpha = if (zc.isDark) 0.55f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (zc.isDark) 0.55f else 0.16f)
                ),
            shape = RoundedCornerShape(999.dp),
            color = zc.pillNav,
            border = BorderStroke(1.dp, zc.glassBorderStrong)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ZagerHomeTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    val badgeCount = when (tab) {
                        ZagerHomeTab.INBOX -> unreadInboxCount
                        ZagerHomeTab.CALLS -> missedCallCount
                        else -> 0
                    }
                    val icon: ImageVector = when (tab) {
                        ZagerHomeTab.INBOX -> if (active) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline
                        ZagerHomeTab.FEED -> if (active) Icons.Rounded.DynamicFeed else Icons.Outlined.DynamicFeed
                        ZagerHomeTab.CALLS -> if (active) Icons.Rounded.Call else Icons.Outlined.Call
                        ZagerHomeTab.PROFILE -> if (active) Icons.Rounded.Person else Icons.Outlined.PersonOutline
                    }
                    val bgColor by animateColorAsState(
                        targetValue = if (active) zc.accentSoft else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "nav_pill_bg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (active) zc.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "nav_pill_fg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgColor)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!active) haptics.tap()
                                onSelectTab(tab)
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = tab.labelVi,
                                    tint = contentColor,
                                    modifier = Modifier.size(21.dp)
                                )
                                if (badgeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 8.dp, y = (-5).dp)
                                            .clip(CircleShape)
                                            .background(zc.danger)
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                                            style = TextStyle(
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 10.sp
                                            )
                                        )
                                    }
                                }
                            }
                            Text(
                                text = tab.labelVi,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Grouped glass section container for Settings, Profile, and Modals. */
@Composable
fun ZagerSectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val zc = LocalZagerColors.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = zc.glassSurface,
            border = BorderStroke(1.dp, zc.glassBorder)
        ) {
            Column(content = content)
        }
    }
}

/** Clean glass empty state placeholder. */
@Composable
fun ZagerEmptyState(
    emoji: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val zc = LocalZagerColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(zc.glassSurfaceAlt)
                .border(1.dp, zc.glassBorder, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(emoji, fontSize = 28.sp)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(4.dp))
            ZagerGradientButton(text = actionLabel, onClick = onAction, height = 42.dp, cornerRadius = 999.dp)
        }
    }
}

/** Exact demo pill filter chip (replaces chunky default M3 grey-purple FilterChip). */
@Composable
fun ZagerFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dashed: Boolean = false,
    trailing: (@Composable () -> Unit)? = null
) {
    val zc = LocalZagerColors.current
    val shape = RoundedCornerShape(999.dp)
    val bg = if (selected) zc.accentSoft else if (dashed) Color.Transparent else zc.glassSurface
    val borderColor = when {
        selected -> zc.accent.copy(alpha = 0.50f)
        dashed -> zc.glassBorderStrong
        else -> zc.glassBorder
    }
    val fg = if (selected) zc.accentText else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fg,
                maxLines = 1
            )
            if (trailing != null) trailing()
        }
    }
}

/** Grouped settings chevron row matching the interactive demo. */
@Composable
fun ZagerSettingChevronRow(
    emoji: String,
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    val zc = LocalZagerColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(emoji, fontSize = 18.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (danger) zc.danger else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = zc.subtleText,
                modifier = Modifier.size(18.dp)
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp, end = 16.dp)
                    .height(1.dp)
                    .background(zc.glassBorder)
            )
        }
    }
}

data class ZagerAttachOption(
    val emoji: String,
    val label: String,
    val onClick: () -> Unit
)

/** Exact demo floating single-pill composer with expandable 4-tile glass drawer. */
@Composable
fun ZagerFloatingComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    drawerOpen: Boolean,
    onToggleDrawer: () -> Unit,
    drawerItems: List<ZagerAttachOption>,
    onSend: () -> Unit,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val zc = LocalZagerColors.current
    val plusRotation by animateFloatAsState(
        targetValue = if (drawerOpen) 45f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "plus_rot"
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = drawerOpen,
            enter = fadeIn(tween(140)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160))
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = zc.glassSurfaceStrong,
                border = BorderStroke(1.dp, zc.glassBorderStrong),
                shadowElevation = 14.dp
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    drawerItems.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { item ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(zc.glassSurfaceAlt)
                                        .border(1.dp, zc.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable { item.onClick() }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(item.emoji, fontSize = 18.sp)
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat((4 - rowItems.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (zc.isDark) 16.dp else 10.dp,
                    shape = RoundedCornerShape(999.dp),
                    ambientColor = Color.Black.copy(alpha = if (zc.isDark) 0.45f else 0.14f),
                    spotColor = Color.Black.copy(alpha = if (zc.isDark) 0.45f else 0.14f)
                ),
            shape = RoundedCornerShape(999.dp),
            color = zc.pillNav,
            border = BorderStroke(1.dp, zc.glassBorderStrong)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (drawerOpen) zc.accentSoft else zc.glassSurfaceAlt)
                        .border(1.dp, if (drawerOpen) zc.accent.copy(alpha = 0.45f) else zc.glassBorder, CircleShape)
                        .clickable { onToggleDrawer() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Đính kèm",
                        tint = if (drawerOpen) zc.accentText else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(plusRotation)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(zc.accentText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(zc.accentBrush)
                        .clickable {
                            if (value.isNotBlank()) onSend() else onMicClick()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (value.isNotBlank()) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.Mic,
                        contentDescription = if (value.isNotBlank()) "Gửi" else "Ghi âm",
                        tint = zc.onAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
