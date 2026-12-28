package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
 */
@Composable
fun KuroBottomNavigationBar(
    currentTab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current

    val primaryItems = listOf(
        Triple(NavTab.HOME, s.tabHome, Icons.Default.Home),
        Triple(NavTab.LIBRARY, s.tabLibrary, Icons.AutoMirrored.Filled.LibraryBooks),
        Triple(NavTab.AI_GENERATOR, if (s.isEnglish) "Studio" else "IA Gen", Icons.Default.AutoAwesome),
        Triple(NavTab.MULTIMEDIA, if (s.isEnglish) "Music" else "Música", Icons.Default.MusicNote),
        Triple(NavTab.WEB, "Web", Icons.Default.Public)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(kuro.bgBase)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 0.85.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            kuro.border.copy(alpha = 0.8f),
                            kuro.accent.copy(alpha = 0.35f),
                            kuro.border.copy(alpha = 0.8f)
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(kuro.bgElevated.copy(alpha = 0.45f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp)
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
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
private fun DockNavItem(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val contentColor by animateColorAsState(
        targetValue = if (selected) kuro.accent else kuro.textMuted,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_fg"
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) kuro.accentSubtle else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_bg"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (selected) kuro.accent.copy(alpha = 0.45f) else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_border"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(pillBg)
            .border(0.75.dp, pillBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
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

    Surface(
        color = kuro.bgSurface,
        modifier = modifier
    ) {
        Row {
            NavigationRail(
                containerColor = kuro.bgSurface,
                header = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(top = 14.dp, bottom = 12.dp)
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(kuro.accent.copy(alpha = 0.24f), kuro.accentSubtle)
                                )
                            )
                            .border(1.dp, kuro.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .clickable { onSelectTab(NavTab.HOME) }
                    ) {
                        Text(
                            text = "讀",
                            color = kuro.accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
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
                    color = kuro.border.copy(alpha = 0.55f),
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
                    color = kuro.border.copy(alpha = 0.55f),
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
                        selectedIconColor = kuro.accent,
                        selectedTextColor = kuro.accent,
                        indicatorColor = kuro.accentSubtle,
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
            Box(
                modifier = Modifier
                    .width(0.75.dp)
                    .background(kuro.border.copy(alpha = 0.75f))
            )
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
            selectedIconColor = kuro.accent,
            selectedTextColor = kuro.accent,
            indicatorColor = kuro.accentSubtle,
            unselectedIconColor = kuro.textMuted,
            unselectedTextColor = kuro.textMuted
        ),
        modifier = Modifier.testTag(tag)
    )
}
