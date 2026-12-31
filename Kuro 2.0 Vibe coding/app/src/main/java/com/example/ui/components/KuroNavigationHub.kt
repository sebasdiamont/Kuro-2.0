package com.example.ui.components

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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.KuroFeatureFlags
import com.example.ui.NavTab
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

private val LIBRARY_GROUP_TABS = setOf(
    NavTab.LIBRARY,
    NavTab.SERIES,
    NavTab.COLLECTIONS,
    NavTab.HISTORY,
    NavTab.PRIVATE
)

private val VIDEO_GROUP_TABS = setOf(
    NavTab.MULTIMEDIA,
    NavTab.EDITOR
)

/**
 * Floating frosted bento navigation dock with animated glowing pill active capsules.
 * Upgrades to full optical Liquid Glass (live blur + AGSL lens refraction + chromatic rim)
 * when the Liquid Glass toggle is enabled in Settings.
 */
@Composable
fun KuroBottomNavigationBar(
    currentTab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    applyNavigationBarInsets: Boolean = true
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val liquidGlassActive = LocalLiquidGlassActive.current

    val primaryItems = listOf(
        Triple(NavTab.HOME, s.tabHome, Icons.Default.Home),
        Triple(NavTab.LIBRARY, s.tabLibrary, Icons.AutoMirrored.Filled.LibraryBooks),
        Triple(NavTab.AI_GENERATOR, if (s.isEnglish) "Studio" else "IA Gen", Icons.Default.AutoAwesome),
        Triple(NavTab.MULTIMEDIA, if (s.isEnglish) "Music" else "Música", Icons.Default.MusicNote),
        Triple(NavTab.WEB, "Web", Icons.Default.Public)
    )

    val infiniteDock = rememberInfiniteTransition(label = "vibe_dock_glow")
    val glowPhase by infiniteDock.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "vibe_dock_phase"
    )
    val dockBorderBrush = Brush.linearGradient(
        listOf(
            kuro.accent.copy(alpha = 0.55f + 0.30f * glowPhase),
            kuro.infoAccent.copy(alpha = 0.35f + 0.30f * (1f - glowPhase)),
            kuro.accentSecondary.copy(alpha = 0.45f + 0.25f * glowPhase)
        )
    )

    val dockShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (liquidGlassActive) Modifier
                else Modifier.background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, kuro.bgBase.copy(alpha = 0.85f), kuro.bgBase)
                    )
                )
            )
            .then(if (applyNavigationBarInsets) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (liquidGlassActive) {
            LiquidGlassBox(
                shape = dockShape,
                cornerRadius = 28.dp,
                tintColor = kuro.bgSurface,
                borderHighlight = Color.White,
                borderLowlight = kuro.border,
                blurRadius = 24.dp,
                refractionPx = 22f,
                dispersionPx = 3.2f,
                rimWidthDp = 28.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = if (kuro.isDark) 22.dp else 12.dp,
                        shape = dockShape,
                        ambientColor = Color.Black.copy(alpha = 0.50f),
                        spotColor = kuro.accent.copy(alpha = 0.32f)
                    )
            ) {
                VibeDockItemsRow(primaryItems, currentTab, onSelectTab, liquidGlassActive = true)
            }
        } else {
            Surface(
                color = kuro.bgSurface.copy(alpha = if (kuro.isDark) 0.90f else 0.96f),
                shape = dockShape,
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(width = 1.2.dp, brush = dockBorderBrush, shape = dockShape)
            ) {
                VibeDockItemsRow(primaryItems, currentTab, onSelectTab, liquidGlassActive = false)
            }
        }
    }
}

@Composable
private fun VibeDockItemsRow(
    primaryItems: List<Triple<NavTab, String, ImageVector>>,
    currentTab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    liquidGlassActive: Boolean
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        primaryItems.forEach { (tab, label, icon) ->
            val selected = when (tab) {
                NavTab.LIBRARY -> currentTab in LIBRARY_GROUP_TABS
                NavTab.MULTIMEDIA -> currentTab in VIDEO_GROUP_TABS
                else -> currentTab == tab
            }
            DockNavItem(
                selected = selected,
                label = label,
                icon = icon,
                liquidGlassActive = liquidGlassActive,
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tab_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun DockNavItem(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    liquidGlassActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor by animateColorAsState(
        targetValue = if (selected) (if (kuro.isDark) Color.White else kuro.accent) else kuro.textMuted.copy(alpha = 0.78f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_fg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) kuro.infoAccent else kuro.textMuted,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_icon_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.20f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dock_scale"
    )
    val liftY by animateFloatAsState(
        targetValue = if (selected) -2.5f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dock_lift"
    )
    val pillBrush = if (selected) {
        Brush.linearGradient(
            listOf(kuro.accent.copy(alpha = 0.30f), kuro.infoAccent.copy(alpha = 0.18f))
        )
    } else {
        Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
    }
    val itemShape = RoundedCornerShape(21.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 52.dp)
            .liquidGlassPressScale(interactionSource, active = liquidGlassActive, pressedScale = 0.92f)
            .then(
                if (liquidGlassActive && selected) {
                    Modifier.liquidGlassSurface(
                        active = true,
                        shape = itemShape,
                        tintColor = kuro.accent.copy(alpha = if (kuro.isDark) 0.28f else 0.20f),
                        borderHighlight = Color.White,
                        borderLowlight = kuro.accent,
                        cornerRadius = 21.dp,
                        accentGlow = kuro.infoAccent,
                        isDark = kuro.isDark,
                        elevated = true
                    )
                } else {
                    Modifier
                        .clip(itemShape)
                        .then(
                            if (liquidGlassActive) Modifier else Modifier.background(pillBrush)
                        )
                        .then(
                            if (selected && !liquidGlassActive) {
                                Modifier.border(
                                    width = 0.9.dp,
                                    brush = Brush.horizontalGradient(
                                        listOf(kuro.accent.copy(alpha = 0.65f), kuro.infoAccent.copy(alpha = 0.50f))
                                    ),
                                    shape = itemShape
                                )
                            } else Modifier
                        )
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    translationY = liftY.dp.toPx()
                }
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        if (selected) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(kuro.accent, kuro.infoAccent)))
            )
        }
    }
}

@Composable
fun KuroNavigationRail(
    currentTab: NavTab,
    currentShelf: String,
    activeDownloadsCount: Int,
    onSelectTab: (NavTab) -> Unit,
    onSelectShelf: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val liquidGlassActive = LocalLiquidGlassActive.current

    val railBody: @Composable () -> Unit = {
        Row {
            NavigationRail(
                containerColor = Color.Transparent,
                header = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(top = 14.dp, bottom = 12.dp)
                            .size(42.dp)
                            .liquidGlassSurface(
                                active = liquidGlassActive,
                                shape = RoundedCornerShape(14.dp),
                                tintColor = kuro.accentSubtle,
                                borderHighlight = Color.White,
                                borderLowlight = kuro.accent.copy(alpha = 0.35f),
                                cornerRadius = 14.dp,
                                accentGlow = kuro.infoAccent,
                                isDark = kuro.isDark
                            )
                            .clickable { onSelectTab(NavTab.HOME) }
                    ) {
                        Text(
                            text = "讀",
                            color = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                },
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                RailItem(
                    selected = currentTab == NavTab.HOME,
                    icon = Icons.Default.Home,
                    label = s.tabHome,
                    onClick = { onSelectTab(NavTab.HOME) },
                    tag = "rail_tab_home"
                )
                RailItem(
                    selected = currentTab == NavTab.LIBRARY && currentShelf == "all",
                    icon = Icons.AutoMirrored.Filled.LibraryBooks,
                    label = s.tabLibrary,
                    onClick = { onSelectShelf("all") },
                    tag = "rail_tab_library"
                )
                RailItem(
                    selected = currentTab == NavTab.MULTIMEDIA,
                    icon = Icons.Default.MusicNote,
                    label = if (s.isEnglish) "Music" else "Música",
                    onClick = { onSelectTab(NavTab.MULTIMEDIA) },
                    tag = "rail_tab_videos"
                )
                RailItem(
                    selected = currentTab == NavTab.WEB,
                    icon = Icons.Default.Public,
                    label = "Web",
                    onClick = { onSelectTab(NavTab.WEB) },
                    tag = "rail_tab_web"
                )
                RailItem(
                    selected = currentTab == NavTab.AI_GENERATOR,
                    icon = Icons.Default.AutoAwesome,
                    label = s.tabAiGenerator,
                    onClick = { onSelectTab(NavTab.AI_GENERATOR) },
                    tag = "rail_tab_ai_generator"
                )
                HorizontalDivider(
                    color = if (liquidGlassActive) Color.White.copy(alpha = 0.22f) else kuro.border.copy(alpha = 0.55f),
                    thickness = 0.75.dp,
                    modifier = Modifier
                        .width(40.dp)
                        .padding(vertical = 8.dp)
                )
                RailItem(
                    selected = currentTab == NavTab.SERIES,
                    icon = Icons.Default.CollectionsBookmark,
                    label = s.tabSeries,
                    onClick = { onSelectTab(NavTab.SERIES) },
                    tag = "rail_tab_series"
                )
                RailItem(
                    selected = currentTab == NavTab.COLLECTIONS,
                    icon = Icons.Default.FolderSpecial,
                    label = s.tabCollections,
                    onClick = { onSelectTab(NavTab.COLLECTIONS) },
                    tag = "rail_tab_collections"
                )
                RailItem(
                    selected = currentTab == NavTab.PRIVATE,
                    icon = Icons.Default.Lock,
                    label = s.tabPrivate,
                    onClick = { onSelectTab(NavTab.PRIVATE) },
                    tag = "rail_tab_private"
                )
                RailItem(
                    selected = currentTab == NavTab.HISTORY,
                    icon = Icons.Default.History,
                    label = s.tabHistory,
                    onClick = { onSelectTab(NavTab.HISTORY) },
                    tag = "rail_tab_history"
                )
                if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                    RailItem(
                        selected = currentTab == NavTab.EDITOR,
                        icon = Icons.Default.MovieFilter,
                        label = s.tabEditor,
                        onClick = { onSelectTab(NavTab.EDITOR) },
                        tag = "rail_tab_editor"
                    )
                }
                HorizontalDivider(
                    color = if (liquidGlassActive) Color.White.copy(alpha = 0.22f) else kuro.border.copy(alpha = 0.55f),
                    thickness = 0.75.dp,
                    modifier = Modifier
                        .width(40.dp)
                        .padding(vertical = 8.dp)
                )
                NavigationRailItem(
                    selected = currentTab == NavTab.DOWNLOADS,
                    onClick = { onSelectTab(NavTab.DOWNLOADS) },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (activeDownloadsCount > 0) {
                                    Badge(containerColor = kuro.accent, contentColor = Color.White) {
                                        Text(activeDownloadsCount.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = s.tabDownloads)
                        }
                    },
                    label = { Text(s.tabDownloads, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent,
                        selectedTextColor = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent,
                        indicatorColor = if (liquidGlassActive) kuro.accent.copy(alpha = 0.34f) else kuro.accentSubtle,
                        unselectedIconColor = kuro.textMuted,
                        unselectedTextColor = kuro.textMuted
                    ),
                    modifier = Modifier.testTag("rail_tab_downloads")
                )
                RailItem(
                    selected = currentTab == NavTab.SETTINGS,
                    icon = Icons.Default.Settings,
                    label = s.tabSettings,
                    onClick = { onSelectTab(NavTab.SETTINGS) },
                    tag = "rail_tab_settings"
                )
            }
            if (!liquidGlassActive) {
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .background(kuro.border.copy(alpha = 0.75f))
                )
            }
        }
    }

    if (liquidGlassActive) {
        LiquidGlassBox(
            shape = RoundedCornerShape(28.dp),
            cornerRadius = 28.dp,
            tintColor = kuro.bgSurface,
            borderHighlight = Color.White,
            borderLowlight = kuro.border,
            blurRadius = 24.dp,
            refractionPx = 18f,
            dispersionPx = 2.6f,
            modifier = modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            railBody()
        }
    } else {
        Surface(
            color = kuro.bgSurface.copy(alpha = if (kuro.isDark) 0.90f else 0.96f),
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 10.dp,
            modifier = modifier
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            kuro.glassHighlight,
                            kuro.border.copy(alpha = 0.5f),
                            kuro.infoAccent.copy(alpha = 0.25f)
                        )
                    ),
                    shape = RoundedCornerShape(28.dp)
                )
        ) {
            railBody()
        }
    }
}

@Composable
private fun RailItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tag: String
) {
    val kuro = LocalKuroColors.current
    val liquidGlassActive = LocalLiquidGlassActive.current
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = label) },
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        },
        colors = NavigationRailItemDefaults.colors(
            selectedIconColor = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent,
            selectedTextColor = if (liquidGlassActive && kuro.isDark) Color.White else kuro.accent,
            indicatorColor = if (liquidGlassActive) kuro.accent.copy(alpha = 0.34f) else kuro.accentSubtle,
            unselectedIconColor = kuro.textMuted,
            unselectedTextColor = kuro.textMuted
        ),
        modifier = Modifier.testTag(tag)
    )
}
