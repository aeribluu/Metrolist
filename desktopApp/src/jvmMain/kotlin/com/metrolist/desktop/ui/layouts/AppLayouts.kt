/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(
    ExperimentalMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.metrolist.desktop.ui.layouts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.desktop.state.app.DesktopNavigation
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.content.HomeState
import com.metrolist.desktop.state.content.LibraryContentState
import com.metrolist.desktop.state.content.LibraryState
import com.metrolist.desktop.state.content.SearchState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.ui.components.AddToPlaylistDialog
import com.metrolist.desktop.ui.components.CustomTitleBar
import com.metrolist.desktop.ui.components.DesktopLyricsContent
import com.metrolist.desktop.ui.components.DesktopPlayerVisibility
import com.metrolist.desktop.ui.components.DesktopQueueContent
import com.metrolist.desktop.ui.components.DeviceConnectModalSideSheet
import com.metrolist.desktop.ui.components.DeviceConnectSideSheet
import com.metrolist.desktop.ui.components.StandardBottomPlayer
import com.metrolist.desktop.ui.components.TopBarWithPlayer
import com.metrolist.desktop.ui.components.VideoMiniViewer
import com.metrolist.desktop.ui.components.deviceConnectSideSheetWidth
import com.metrolist.desktop.window.DesktopContentVisibility
import com.metrolist.desktop.window.DesktopWindowScope
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.desktop_navigation_together
import com.metrolist.shared.generated.resources.done
import com.metrolist.shared.generated.resources.edit_sidebar
import com.metrolist.shared.generated.resources.filter_library
import com.metrolist.shared.generated.resources.home
import com.metrolist.shared.generated.resources.menu_history
import com.metrolist.shared.generated.resources.statistics
import com.metrolist.shared.settings.NavItem
import com.metrolist.shared.settings.NavigationId
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.defaultOpenTabRoot
import com.metrolist.shared.settings.desktopDefaultOpenTab
import com.metrolist.shared.ui.components.PlayerControlColors
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.AdaptiveFormFactor
import com.metrolist.shared.ui.navigation.AdaptiveLayout
import com.metrolist.shared.ui.navigation.AdaptiveNavigationItem
import com.metrolist.shared.ui.navigation.AdaptiveNavigationScaffold
import com.metrolist.shared.ui.navigation.AdaptiveWidthBreakpoint
import com.metrolist.shared.ui.navigation.LocalNavigator
import com.metrolist.shared.ui.navigation.Screen
import com.metrolist.shared.ui.navigation.currentAdaptiveLayout
import com.metrolist.shared.ui.navigation.isNavigationBar
import com.metrolist.shared.ui.navigation.navigationId
import com.metrolist.shared.ui.navigation.screenForNavigationId
import org.jetbrains.compose.resources.stringResource
import kotlin.reflect.KMutableProperty0

data class LayoutState(
    val searchText: String,
    val onSearchChange: (String) -> Unit,
    val isSearchFocused: Boolean,
    val onSearchFocusChange: (Boolean) -> Unit,
    val requestBackgroundFocus: () -> Unit,
    val selectedNavIndex: Int,
)

private var searchText by mutableStateOf("")
private var isSearchFocused by mutableStateOf(false)
private var selectedNavId by
    mutableStateOf(
        if (defaultOpenTabRoot(Settings.shared.desktopDefaultOpenTab()) == "LIBRARY") NavigationId.LIBRARY else NavigationId.HOME,
    )
private var isSidebarExpanded by mutableStateOf(false)
private var pageCollapsed by mutableStateOf(false)

private fun currentSelectedNavIndex(
    visibleItems: List<NavItem>,
    navigationId: String?,
): Int = visibleItems.indexOfFirst { it.id == navigationId }.coerceAtLeast(0)

private fun refreshActionFor(route: Screen): (() -> Unit)? =
    when (route) {
        Screen.Home -> {
            HomeState::refresh
        }

        Screen.Library -> {
            { LibraryContentState.fetchLibraryData(force = true) }
        }

        Screen.History,
        Screen.Statistics,
        -> {
            { LayoutUtils.refreshCurrentPage(route) }
        }

        else -> {
            null
        }
    }

private fun navIcons(navId: String): Pair<ImageVector, ImageVector> =
    when (navId) {
        NavigationId.HOME -> MetrolistIcons.Outlined.Home to MetrolistIcons.Default.Home
        NavigationId.LIBRARY -> MetrolistIcons.Outlined.LibraryMusic to MetrolistIcons.Default.LibraryMusic
        NavigationId.HISTORY -> MetrolistIcons.Outlined.MusicHistory to MetrolistIcons.Filled.MusicHistory
        NavigationId.STATISTICS -> MetrolistIcons.Outlined.SsidChart to MetrolistIcons.Filled.SsidChart
        NavigationId.LISTEN_TOGETHER -> MetrolistIcons.Outlined.Group to MetrolistIcons.Filled.Groups
        else -> MetrolistIcons.Default.QuestionMark to MetrolistIcons.Default.QuestionMark
    }

internal fun reorderSidebarNavItems(
    items: List<NavItem>,
    orderedIds: List<String>,
): List<NavItem> {
    val ids = orderedIds.toSet()
    val reordered = orderedIds.mapNotNull { id -> items.firstOrNull { it.id == id } }.iterator()
    return items.map { item ->
        if (item.id in ids && reordered.hasNext()) reordered.next() else item
    }
}

@Composable
private fun DesktopNavigationScaffold(
    layoutState: LayoutState,
    adaptiveLayout: AdaptiveLayout,
    colorScheme: ColorScheme,
    onLibraryReselect: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (isNavigationRail: Boolean) -> Unit,
) {
    val isNavigationRail = !adaptiveLayout.navigationSuiteType.isNavigationBar
    val allItems =
        LibraryState.sidebarNavItems.mapNotNull { item ->
            if (item.id == NavigationId.LISTEN_TOGETHER && !Settings.shared.listenTogetherEnabled) return@mapNotNull null
            val icons = navIcons(item.id)
            val labelResource =
                when (item.id) {
                    NavigationId.HOME -> Res.string.home
                    NavigationId.LIBRARY -> Res.string.filter_library
                    NavigationId.HISTORY -> Res.string.menu_history
                    NavigationId.STATISTICS -> Res.string.statistics
                    NavigationId.LISTEN_TOGETHER -> Res.string.desktop_navigation_together
                    else -> return@mapNotNull null
                }
            AdaptiveNavigationItem(
                key = item.id,
                label = stringResource(labelResource),
                icon = icons.first,
                selectedIcon = icons.second,
                visible = item.visible,
            )
        }

    AdaptiveNavigationScaffold(
        layout = adaptiveLayout,
        items = allItems,
        selectedKey = selectedNavId,
        onSelect = { id ->
            val destination = screenForNavigationId(id) ?: return@AdaptiveNavigationScaffold
            pageCollapsed = false
            val reselectLibrary =
                destination == Screen.Library && DesktopNavigation.navigator.state.topLevelRoute == Screen.Library
            selectedNavId = id
            searchText = ""
            DesktopNavigation.navigate(destination)
            if (reselectLibrary) onLibraryReselect()
        },
        modifier = modifier.fillMaxSize(),
        navigationSuiteColors =
            NavigationSuiteDefaults.colors(
                wideNavigationRailColors =
                    WideNavigationRailDefaults.colors(
                        containerColor = colorScheme.surfaceContainer,
                    ),
            ),
        containerColor = colorScheme.background,
        itemModifier = {
            if (isNavigationRail) {
                Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            } else {
                Modifier
            }
        },
        isSidebarExpanded = isSidebarExpanded || LibraryState.isEditingSidebar,
        isSidebarExpandable = true,
        onToggleSidebar = {
            if (LibraryState.isEditingSidebar) {
                LibraryState.isEditingSidebar = false
            }
            isSidebarExpanded = !isSidebarExpanded
        },
        navigationHeader = { type ->
            if (type == NavigationSuiteType.WideNavigationRailExpanded) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = {
                            if (LibraryState.isEditingSidebar) {
                                LibraryState.isEditingSidebar = false
                            }
                            isSidebarExpanded = false
                        },
                        modifier = Modifier.size(48.dp),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.AutoMirrored.Filled.MenuOpen,
                            contentDescription = stringResource(Res.string.close),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    IconButton(
                        onClick = { LibraryState.isEditingSidebar = !LibraryState.isEditingSidebar },
                        modifier = Modifier.size(36.dp),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = if (LibraryState.isEditingSidebar) MetrolistIcons.Default.Check else MetrolistIcons.Default.Edit,
                            contentDescription =
                                stringResource(
                                    if (LibraryState.isEditingSidebar) Res.string.done else Res.string.edit_sidebar,
                                ),
                            tint = if (LibraryState.isEditingSidebar) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(
                        onClick = {
                            LibraryState.isEditingSidebar = !LibraryState.isEditingSidebar
                            if (LibraryState.isEditingSidebar) {
                                isSidebarExpanded = true
                            }
                        },
                        modifier = Modifier.size(36.dp),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = if (LibraryState.isEditingSidebar) MetrolistIcons.Default.Check else MetrolistIcons.Default.Edit,
                            contentDescription =
                                stringResource(
                                    if (LibraryState.isEditingSidebar) Res.string.done else Res.string.edit_sidebar,
                                ),
                            tint = if (LibraryState.isEditingSidebar) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        isEditing = LibraryState.isEditingSidebar,
        onReorderFinished = { order ->
            LibraryState.saveSidebarNavItems(reorderSidebarNavItems(LibraryState.sidebarNavItems, order))
        },
        onToggleVisibility = { id ->
            val newList =
                LibraryState.sidebarNavItems.map {
                    if (it.id == id) it.copy(visible = !it.visible) else it
                }
            LibraryState.saveSidebarNavItems(newList)
        },
    ) {
        content(isNavigationRail)
    }
}

@Composable
fun DesktopWindowScope.ExpressLayout(
    onMaximized: () -> Unit,
    toggleWindowFullscreen: () -> Unit,
    requestBackgroundFocus: () -> Unit,
) {
    AdaptiveDesktopLayout(
        onMaximized = onMaximized,
        toggleWindowFullscreen = toggleWindowFullscreen,
        requestBackgroundFocus = requestBackgroundFocus,
        playerInTopBar = false,
    )
}

@Composable
fun DesktopWindowScope.FocusedLayout(
    onMaximized: () -> Unit,
    toggleWindowFullscreen: () -> Unit,
    requestBackgroundFocus: () -> Unit,
) {
    AdaptiveDesktopLayout(
        onMaximized = onMaximized,
        toggleWindowFullscreen = toggleWindowFullscreen,
        requestBackgroundFocus = requestBackgroundFocus,
        playerInTopBar = true,
    )
}

@Composable
private fun DesktopWindowScope.AdaptiveDesktopLayout(
    onMaximized: () -> Unit,
    toggleWindowFullscreen: () -> Unit,
    requestBackgroundFocus: () -> Unit,
    playerInTopBar: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    val visibleItems by LayoutUtils.rememberVisibleNavItems()
    val navigator = LocalNavigator.current
    val libraryGridState = rememberLazyGridState()
    var activeLibraryGridState by remember { mutableStateOf(libraryGridState) }
    val route = navigator.state.currentRoute
    val routeNavigationId = route.navigationId
    val currentNavIndex = currentSelectedNavIndex(visibleItems, routeNavigationId ?: selectedNavId)
    val currentTitle by LayoutUtils.rememberCurrentTitle(route, visibleItems, currentNavIndex)
    val adaptiveLayout = currentAdaptiveLayout(AdaptiveFormFactor.DESKTOP, Settings.shared.forceBottomNavBar)

    LaunchedEffect(route) {
        pageCollapsed = false
        routeNavigationId?.let { selectedNavId = it }
        if ((routeNavigationId != null) && (route != Screen.Search)) searchText = ""
    }

    val layoutState =
        LayoutState(
            searchText = searchText,
            onSearchChange = { value ->
                searchText = value
                SearchState.onQueryChange(value)
                if (value.isNotEmpty() && navigator.state.currentRoute != Screen.Search) {
                    navigator.navigate(Screen.Search)
                }
            },
            isSearchFocused = isSearchFocused,
            onSearchFocusChange = {
                isSearchFocused = it
                UiState.isSearchFocused = it
            },
            requestBackgroundFocus = requestBackgroundFocus,
            selectedNavIndex = currentNavIndex,
        )

    Column(Modifier.fillMaxSize()) {
        if (playerInTopBar) {
            TopBarWithPlayer(
                colorScheme = colorScheme,
                searchText = layoutState.searchText,
                onSearchChange = layoutState.onSearchChange,
                onSearchFocusChange = layoutState.onSearchFocusChange,
                onMaximized = onMaximized,
                toggleWindowFullscreen = toggleWindowFullscreen,
                showSearchInTopBar = true,
                onRefresh = refreshActionFor(route),
                canGoBack = navigator.canGoBack,
                canGoForward = navigator.canGoForward,
                onBack = { navigator.goBack() },
                onForward = { navigator.goForward() },
            )
        } else {
            CustomTitleBar(
                requestBackgroundFocus = requestBackgroundFocus,
                title = currentTitle,
                colorScheme = colorScheme,
                searchText = layoutState.searchText,
                onSearchChange = layoutState.onSearchChange,
                onSearchFocusChange = layoutState.onSearchFocusChange,
                onMaximize = onMaximized,
                selectedNavIndex = layoutState.selectedNavIndex,
                hideSearch = adaptiveLayout.widthBreakpoint < AdaptiveWidthBreakpoint.MEDIUM,
                onRefresh = refreshActionFor(route),
                canGoBack = navigator.canGoBack,
                canGoForward = navigator.canGoForward,
                onBack = { navigator.goBack() },
                onForward = { navigator.goForward() },
            )
        }

        DesktopNavigationScaffold(
            layoutState = layoutState,
            adaptiveLayout = adaptiveLayout,
            colorScheme = colorScheme,
            onLibraryReselect = { activeLibraryGridState.requestScrollToItem(0) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { _ ->
            Column(Modifier.fillMaxSize()) {
                MainLayoutContent(
                    layoutState = layoutState,
                    colorScheme = colorScheme,
                    route = route,
                    libraryGridState = libraryGridState,
                    onLibraryScrollStateChange = { activeLibraryGridState = it },
                )

                AddToPlaylistDialog()
            }
        }

        if (!playerInTopBar && PlayerState.currentTrack != null) {
            DesktopPlayerVisibility(visible = !PlayerState.isExpanded) {
                PlayerControlColors {
                    StandardBottomPlayer(MaterialTheme.colorScheme, toggleWindowFullscreen)
                }
            }
        }
    }
}

private val MainContentPadding = 8.dp

private fun KMutableProperty0<Float>.preferredPaneWidth(): Dp {
    val width = get().dp
    return if (width.value.isFinite() && width >= MinimumPlayerPaneWidth) width else Settings.shared.defaultValue(this).dp
}

// The queue can give its width to either neighbor when all three panes are open.
private enum class FoldedPane { QUEUE_INTO_PAGE, QUEUE_INTO_LYRICS, LYRICS }

@Composable
private fun PlayerPane(
    visible: Boolean,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter =
            expandHorizontally(
                expandFrom = Alignment.End,
                animationSpec =
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
            ) + fadeIn(animationSpec = tween(200)),
        exit =
            shrinkHorizontally(
                shrinkTowards = Alignment.End,
                animationSpec =
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
            ) + fadeOut(animationSpec = tween(150)),
    ) {
        Row(Modifier.fillMaxHeight()) { content() }
    }
}

@Composable
private fun ColumnScope.MainLayoutContent(
    layoutState: LayoutState,
    colorScheme: ColorScheme,
    route: Screen,
    libraryGridState: LazyGridState,
    onLibraryScrollStateChange: (LazyGridState) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxSize()) {
        val isQueueOpen = UiState.showPersistentPlayerDrawer && PlayerState.currentTrack != null
        val isLyricsOpen = UiState.showLyricsDrawer && PlayerState.currentTrack != null
        val collapsed = pageCollapsed && (isQueueOpen || isLyricsOpen)
        val contentWidth = (maxWidth - MainContentPadding * 2).coerceAtLeast(0.dp)
        val sheetMinimum = MinimumPlayerPaneWidth + ResizeHandleWidth
        val available = contentWidth - if (collapsed) 0.dp else LayoutConstants.MinimumPrimaryPaneWidth
        val canShowBoth = available >= sheetMinimum * 2
        val deviceConnectWidth = deviceConnectSideSheetWidth(maxWidth)
        val deviceConnectOverlaysContent = maxWidth - deviceConnectWidth < LayoutConstants.MinimumPrimaryPaneWidth

        // Only a drawer closed with the divider leaves a handle at the edge.
        val queueWidthPreference = Settings.shared::desktopQueuePaneWidth
        val lyricsWidthPreference = Settings.shared::desktopLyricsPaneWidth
        var folded by remember { mutableStateOf<FoldedPane?>(null) }
        val queueFolded =
            !isQueueOpen && (folded == FoldedPane.QUEUE_INTO_PAGE || folded == FoldedPane.QUEUE_INTO_LYRICS) &&
                (!isLyricsOpen || canShowBoth)
        val lyricsFolded = !isLyricsOpen && folded == FoldedPane.LYRICS && (!isQueueOpen || canShowBoth)
        val hasQueue = isQueueOpen || queueFolded
        val hasLyrics = isLyricsOpen || lyricsFolded
        val split = hasQueue && hasLyrics
        val queueIntoPage = queueFolded && isLyricsOpen && folded == FoldedPane.QUEUE_INTO_PAGE && !collapsed
        val overlay = !split && contentWidth < LayoutConstants.MinimumPrimaryPaneWidth + sheetMinimum

        SideEffect {
            if (!isQueueOpen && !isLyricsOpen) pageCollapsed = false
            if ((!queueFolded && !lyricsFolded) || PlayerState.currentTrack == null) folded = null
            if (!PlayerState.isExpanded) {
                UiState.playerPanels.canShowBoth = canShowBoth
            }
            UiState.isDeviceConnectPanelModal = deviceConnectOverlaysContent
        }

        val space = (contentWidth - ResizeHandleWidth * (if (split) 2 else 1)).coerceAtLeast(1.dp)
        val minimum = paneMinimum(space)
        val queueResize = remember(minimum) { PaneResizeState(minimum) }
        val lyricsResize = remember(minimum) { PaneResizeState(minimum) }
        val preferredQueue = queueWidthPreference.preferredPaneWidth().coerceIn(minimum, space - minimum)
        val preferredLyrics = lyricsWidthPreference.preferredPaneWidth().coerceIn(minimum, space - minimum)

        // Each divider moves only its two neighbors. The third pane keeps its width.
        val pairSpace = if (collapsed) space else minOf(preferredQueue + preferredLyrics, space - minimum)
        val normalLyrics =
            if (split && !collapsed) {
                minOf(preferredLyrics, maxOf(pairSpace / 2, pairSpace - preferredQueue))
            } else {
                preferredLyrics
            }
        val lyricsBase =
            when {
                !isLyricsOpen -> 0.dp
                !split -> if (collapsed) space else preferredLyrics
                queueFolded && !queueIntoPage -> pairSpace
                else -> normalLyrics
            }
        val queueSpace = space - lyricsBase
        val queueBase =
            when {
                !isQueueOpen -> 0.dp
                !split -> if (collapsed) space else preferredQueue
                else -> pairSpace - lyricsBase
            }
        val lyricsSpace = if (split) pairSpace else space
        val lyricsWidth = lyricsResize.width(lyricsBase, lyricsSpace)
        val queueWidth = queueResize.width(queueBase, queueSpace) + if (split) lyricsBase - lyricsWidth else 0.dp
        val pageHidden = (hasQueue || hasLyrics) && queueWidth + lyricsWidth >= space
        val dragging = queueResize.dragging || lyricsResize.dragging
        // When the queue folds between two panes, its two gutters form one draggable gap.
        val sharedGap = split && queueFolded && queueWidth == 0.dp
        val pageDivider =
            when {
                sharedGap && !queueIntoPage -> lyricsResize
                hasQueue -> queueResize
                hasLyrics -> lyricsResize
                else -> null
            }

        Box(Modifier.fillMaxSize()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(colorScheme.surfaceContainer)
                        .padding(start = MainContentPadding, end = MainContentPadding, bottom = MainContentPadding),
            ) {
                DesktopContentVisibility(obscured = pageHidden) {
                    StandardContentSurface(
                        route = route,
                        layoutState = layoutState,
                        colorScheme = colorScheme,
                        libraryGridState = libraryGridState,
                        onLibraryScrollStateChange = onLibraryScrollStateChange,
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .panePreview(
                                    dragging,
                                    queueResize.closingStart || (!split && lyricsResize.closingStart),
                                    end = pageDivider,
                                    radius = PaneCornerRadius,
                                ).paneViewport(minimum, if (overlay) contentWidth else 0.dp),
                    )
                }

                PlayerPane(hasQueue) {
                    if (split && queueFolded && !queueIntoPage) {
                        if (!sharedGap) Spacer(Modifier.width(ResizeHandleWidth))
                    } else {
                        queueResize.Handle(
                            width = queueBase,
                            space = queueSpace,
                            preferred = preferredQueue.coerceAtMost((queueSpace - minimum).coerceAtLeast(queueSpace / 2)),
                            onReset = { queueWidthPreference.set(Settings.shared.defaultValue(queueWidthPreference)) },
                            foldedQueue = sharedGap,
                        ) { width ->
                            pageCollapsed = width == queueSpace
                            if (width == 0.dp) folded = FoldedPane.QUEUE_INTO_PAGE
                            UiState.showPersistentPlayerDrawer = width > 0.dp
                            if (!pageCollapsed && width > 0.dp) queueWidthPreference.set(width.value)
                        }
                    }
                    if (queueWidth > 0.dp || !hasQueue) {
                        DesktopQueueContent(
                            onDismiss = { UiState.showPersistentPlayerDrawer = false },
                            colorScheme = colorScheme,
                            modifier =
                                Modifier
                                    .width(
                                        if (hasQueue) queueWidth else preferredQueue,
                                    ).fillMaxHeight()
                                    .panePreview(
                                        dragging,
                                        queueResize.closingEnd || (split && lyricsResize.closingStart),
                                        start = queueResize,
                                        end = if (split) lyricsResize else null,
                                        radius = PaneCornerRadius,
                                    ).paneViewport(minimum),
                        )
                    }
                }

                PlayerPane(hasLyrics) {
                    if (queueIntoPage) {
                        if (!sharedGap) Spacer(Modifier.width(ResizeHandleWidth))
                    } else {
                        lyricsResize.Handle(
                            width = lyricsBase,
                            space = lyricsSpace,
                            preferred = normalLyrics,
                            onReset = { lyricsWidthPreference.set(Settings.shared.defaultValue(lyricsWidthPreference)) },
                            foldedQueue = sharedGap,
                        ) { width ->
                            if (split) {
                                if (width == lyricsSpace) folded = FoldedPane.QUEUE_INTO_LYRICS
                                UiState.showPersistentPlayerDrawer = width < lyricsSpace
                                if (!collapsed && width > 0.dp && width < lyricsSpace) {
                                    queueWidthPreference.set((lyricsSpace - width).value)
                                }
                            } else {
                                pageCollapsed = width == lyricsSpace
                            }
                            if (width == 0.dp) folded = FoldedPane.LYRICS
                            UiState.showLyricsDrawer = width > 0.dp
                            if (width > 0.dp && width < lyricsSpace) lyricsWidthPreference.set(width.value)
                        }
                    }
                    if (lyricsWidth > 0.dp || !hasLyrics) {
                        DesktopLyricsContent(
                            onClose = { UiState.showLyricsDrawer = false },
                            colorScheme = colorScheme,
                            modifier =
                                Modifier
                                    .width(
                                        if (hasLyrics) lyricsWidth else preferredLyrics,
                                    ).fillMaxHeight()
                                    .panePreview(
                                        dragging,
                                        lyricsResize.closingEnd,
                                        start = if (sharedGap && queueIntoPage) queueResize else lyricsResize,
                                        radius = PaneCornerRadius,
                                    ).paneViewport(minimum),
                            isVisible = !PlayerState.isExpanded && !UiState.videoFullscreenObscuresPlayer,
                        )
                    }
                }

                if (!deviceConnectOverlaysContent) {
                    DeviceConnectSideSheet(panelWidth = deviceConnectWidth)
                }
            }

            if (deviceConnectOverlaysContent) {
                DeviceConnectModalSideSheet(panelWidth = deviceConnectWidth)
            }
        }
    }
}

@Composable
private fun StandardContentSurface(
    route: Screen,
    layoutState: LayoutState,
    colorScheme: ColorScheme,
    libraryGridState: LazyGridState,
    onLibraryScrollStateChange: (LazyGridState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(PaneCornerRadius),
        color = colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AppContentHost(
                requestBackgroundFocus = layoutState.requestBackgroundFocus,
                route = route,
                onSearchChange = layoutState.onSearchChange,
                colorScheme = colorScheme,
                libraryGridState = libraryGridState,
                onLibraryScrollStateChange = onLibraryScrollStateChange,
                modifier = Modifier.fillMaxSize(),
            )
            VideoMiniViewer(
                colorScheme = colorScheme,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp),
            )
        }
    }
}
