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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import com.example.ui.theme.KuroMonoFont
import com.example.ui.theme.LocalKuroColors
import com.example.ui.theme.LocalKuroStrings

private val PRIMARY_BOTTOM_TABS = buildSet {
    add(NavTab.HOME)
    add(NavTab.LIBRARY)
    add(NavTab.VIDEOS)
    if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
        add(NavTab.EDITOR)
    }
    add(NavTab.WEB)
}

@Composable
fun KuroBottomNavigationBar(
    currentTab: NavTab,
    activeDownloadsCount: Int,
    onSelectTab: (NavTab) -> Unit,
    onOpenHub: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val isHubSectionActive = currentTab !in PRIMARY_BOTTOM_TABS

    val primaryItems = buildList {
        add(Triple(NavTab.HOME, s.tabHome, Icons.Default.Home))
        add(Triple(NavTab.LIBRARY, s.tabLibrary, Icons.AutoMirrored.Filled.LibraryBooks))
        add(Triple(NavTab.VIDEOS, s.tabVideos, Icons.Default.VideoLibrary))
        if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
            add(Triple(NavTab.EDITOR, s.tabEditor, Icons.Default.MovieFilter))
        }
        add(Triple(NavTab.WEB, if (s.isEnglish) "Web" else "Web", Icons.Default.Public))
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(kuro.bgBase)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Surface(
            color = kuro.bgSurface,
            shape = RoundedCornerShape(26.dp),
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(10.dp, RoundedCornerShape(26.dp), clip = false)
                .border(1.dp, kuro.borderSubtle.copy(alpha = 0.85f), RoundedCornerShape(26.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                primaryItems.forEach { (tab, label, icon) ->
                    val selected = currentTab == tab
                    FloatingDockTabItem(
                        selected = selected,
                        label = label,
                        icon = icon,
                        badgeCount = 0,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }

                FloatingDockTabItem(
                    selected = isHubSectionActive,
                    label = if (s.isEnglish) "More" else "Más",
                    icon = Icons.Default.Apps,
                    badgeCount = activeDownloadsCount,
                    onClick = onOpenHub,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_tab_hub_more")
                )
            }
        }
    }
}

@Composable
private fun FloatingDockTabItem(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    val pillColor by animateColorAsState(
        targetValue = if (selected) kuro.accentSubtle else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) kuro.accent else kuro.textMuted,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_pill_fg"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(pillColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge(
                        containerColor = kuro.accent,
                        contentColor = Color.White
                    ) {
                        Text(badgeCount.toString())
                    }
                }
            }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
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
                            .padding(top = 10.dp, bottom = 8.dp)
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary)))
                            .clickable { onSelectTab(NavTab.HOME) }
                    ) {
                        Text(
                            text = "讀",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.ExtraBold,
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
                    selected = currentTab == NavTab.LIBRARY && currentShelf == "books",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    label = if (s.isEnglish) "Books" else "Libros",
                    onClick = { onSelectShelf("books") },
                    tag = "rail_shelf_books"
                )
                RailItem(
                    selected = currentTab == NavTab.LIBRARY && currentShelf == "manga",
                    icon = Icons.Default.Image,
                    label = "Manga",
                    onClick = { onSelectShelf("manga") },
                    tag = "rail_shelf_manga"
                )
                RailItem(
                    selected = currentTab == NavTab.VIDEOS,
                    icon = Icons.Default.VideoLibrary,
                    label = s.tabVideos,
                    onClick = { onSelectTab(NavTab.VIDEOS) },
                    tag = "rail_tab_videos"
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
                RailItem(
                    selected = currentTab == NavTab.PRIVATE,
                    icon = Icons.Default.Lock,
                    label = s.tabPrivate,
                    onClick = { onSelectTab(NavTab.PRIVATE) },
                    tag = "rail_tab_private"
                )
                HorizontalDivider(
                    color = kuro.borderSubtle,
                    modifier = Modifier
                        .width(44.dp)
                        .padding(vertical = 4.dp)
                )
                RailItem(
                    selected = currentTab == NavTab.WEB,
                    icon = Icons.Default.Public,
                    label = if (s.isEnglish) "Web" else "Zona web",
                    onClick = { onSelectTab(NavTab.WEB) },
                    tag = "rail_tab_web"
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
                    selected = currentTab == NavTab.HISTORY,
                    icon = Icons.Default.History,
                    label = s.tabHistory,
                    onClick = { onSelectTab(NavTab.HISTORY) },
                    tag = "rail_tab_history"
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
                    .width(1.dp)
                    .background(kuro.borderSubtle)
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KuroNavigationHubSheet(
    currentTab: NavTab,
    currentShelf: String,
    booksCount: Int,
    mangaCount: Int,
    videosCount: Int,
    vaultUnlocked: Boolean,
    activeDownloadsCount: Int,
    onSelectTab: (NavTab) -> Unit,
    onSelectShelf: (String) -> Unit,
    onTranslateExternalBook: () -> Unit,
    onDismiss: () -> Unit
) {
    val kuro = LocalKuroColors.current
    val s = LocalKuroStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = kuro.bgCard,
        dragHandle = null
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .testTag("navigation_hub_sheet")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(kuro.accent, kuro.accentSecondary)))
                    ) {
                        Text("讀", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    }
                    Column {
                        Text(
                            text = if (s.isEnglish) "Kuro Studio Hub" else "Centro de Kuro",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = if (s.isEnglish) "Quick access to all spaces" else "Acceso rápido a todo tu espacio",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar menú", tint = kuro.textMuted)
                }
            }

            HubGroupLabel(if (s.isEnglish) "READING & MEDIA" else "LECTURA Y MEDIOS")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2,
                modifier = Modifier.fillMaxWidth()
            ) {
                HubSectionTile(
                    title = if (s.isEnglish) "Books" else "Libros",
                    subtitle = "$booksCount libros",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    accent = kuro.infoAccent,
                    selected = currentTab == NavTab.LIBRARY && currentShelf == "books",
                    onClick = { onDismiss(); onSelectShelf("books") },
                    modifier = Modifier.weight(1f).testTag("hub_shelf_books")
                )
                HubSectionTile(
                    title = "Manga",
                    subtitle = "$mangaCount obras",
                    icon = Icons.Default.Image,
                    accent = kuro.accent,
                    selected = currentTab == NavTab.LIBRARY && currentShelf == "manga",
                    onClick = { onDismiss(); onSelectShelf("manga") },
                    modifier = Modifier.weight(1f).testTag("hub_shelf_manga")
                )
                HubSectionTile(
                    title = s.tabVideos,
                    subtitle = "$videosCount vídeos",
                    icon = Icons.Default.VideoLibrary,
                    accent = kuro.accentSecondary,
                    selected = currentTab == NavTab.VIDEOS,
                    onClick = { onDismiss(); onSelectTab(NavTab.VIDEOS) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_videos_hub")
                )
                if (KuroFeatureFlags.ENABLE_VIDEO_EDITOR) {
                    HubSectionTile(
                        title = s.tabEditor,
                        subtitle = "Línea de tiempo, FX",
                        icon = Icons.Default.MovieFilter,
                        accent = kuro.accent,
                        selected = currentTab == NavTab.EDITOR,
                        onClick = { onDismiss(); onSelectTab(NavTab.EDITOR) },
                        modifier = Modifier.weight(1f).testTag("nav_tab_editor_hub")
                    )
                }
                HubSectionTile(
                    title = s.tabPrivate,
                    subtitle = if (vaultUnlocked) "Desbloqueado" else "Cifrado",
                    icon = if (vaultUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    accent = kuro.warning,
                    selected = currentTab == NavTab.PRIVATE,
                    onClick = { onDismiss(); onSelectTab(NavTab.PRIVATE) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_private")
                )
            }

            HubGroupLabel(if (s.isEnglish) "ORGANIZATION & WEB" else "ORGANIZACIÓN Y WEB")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2,
                modifier = Modifier.fillMaxWidth()
            ) {
                HubSectionTile(
                    title = s.tabSeries,
                    subtitle = "Sagas y tomos",
                    icon = Icons.Default.CollectionsBookmark,
                    accent = kuro.accent,
                    selected = currentTab == NavTab.SERIES,
                    onClick = { onDismiss(); onSelectTab(NavTab.SERIES) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_series")
                )
                HubSectionTile(
                    title = s.tabCollections,
                    subtitle = "Estanterías",
                    icon = Icons.Default.FolderSpecial,
                    accent = kuro.accentSecondary,
                    selected = currentTab == NavTab.COLLECTIONS,
                    onClick = { onDismiss(); onSelectTab(NavTab.COLLECTIONS) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_collections")
                )
                HubSectionTile(
                    title = s.tabHistory,
                    subtitle = "Actividad reciente",
                    icon = Icons.Default.History,
                    accent = kuro.infoAccent,
                    selected = currentTab == NavTab.HISTORY,
                    onClick = { onDismiss(); onSelectTab(NavTab.HISTORY) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_history")
                )
                HubSectionTile(
                    title = if (s.isEnglish) "Web Zone" else "Zona web",
                    subtitle = "Pestañas y enlaces",
                    icon = Icons.Default.Public,
                    accent = kuro.success,
                    selected = currentTab == NavTab.WEB,
                    onClick = { onDismiss(); onSelectTab(NavTab.WEB) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_web_hub")
                )
            }

            HubGroupLabel(if (s.isEnglish) "DOWNLOADS & SYSTEM" else "DESCARGAS Y SISTEMA")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2,
                modifier = Modifier.fillMaxWidth()
            ) {
                HubSectionTile(
                    title = if (s.isEnglish) "Downloads & Tasks" else "Descargas y tareas",
                    subtitle = if (activeDownloadsCount > 0) "$activeDownloadsCount activa(s)" else "Cola y enlaces",
                    icon = Icons.Default.CloudDownload,
                    accent = kuro.accent,
                    selected = currentTab == NavTab.DOWNLOADS,
                    badgeCount = activeDownloadsCount,
                    onClick = { onDismiss(); onSelectTab(NavTab.DOWNLOADS) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_downloads")
                )
                HubSectionTile(
                    title = s.tabSettings,
                    subtitle = "Tema, copias, sistema",
                    icon = Icons.Default.Settings,
                    accent = kuro.textSecondary,
                    selected = currentTab == NavTab.SETTINGS,
                    onClick = { onDismiss(); onSelectTab(NavTab.SETTINGS) },
                    modifier = Modifier.weight(1f).testTag("nav_tab_settings")
                )
            }

            Surface(
                color = kuro.accentSubtle.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .border(1.dp, kuro.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        onDismiss()
                        onTranslateExternalBook()
                    }
                    .testTag("hub_translate_external_book")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(kuro.accent)
                    ) {
                        Icon(Icons.Default.Translate, null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Traducir archivo o libro",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = kuro.textPrimary
                        )
                        Text(
                            text = "EPUB, DOCX, PDF, HTML, TXT",
                            style = MaterialTheme.typography.labelSmall,
                            color = kuro.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubGroupLabel(text: String) {
    val kuro = LocalKuroColors.current
    Text(
        text = text,
        fontFamily = KuroMonoFont,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 10.sp,
        letterSpacing = 0.9.sp,
        color = kuro.textMuted
    )
}

@Composable
private fun HubSectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    selected: Boolean,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kuro = LocalKuroColors.current
    Surface(
        color = if (selected) kuro.accentSubtle.copy(alpha = 0.55f) else kuro.bgElevated,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .heightIn(min = 74.dp)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) kuro.accent else kuro.border.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp)
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = kuro.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeCount > 0) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(kuro.accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = kuro.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
