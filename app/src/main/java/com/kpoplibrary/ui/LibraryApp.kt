package com.kpoplibrary.ui
import android.app.Application
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.HierarchicalFocusCoordinator
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import com.kpoplibrary.BuildConfig
import com.kpoplibrary.R
import com.kpoplibrary.data.Artist
import com.kpoplibrary.data.Group
import com.kpoplibrary.data.GroupSearchItem
import com.kpoplibrary.data.GroupType
import com.kpoplibrary.data.FavoriteListItem
import com.kpoplibrary.data.FavoriteTransferAction
import com.kpoplibrary.data.LibraryStartupState
import com.kpoplibrary.data.RandomTarget
import com.kpoplibrary.data.fandomDisplayName
import com.kpoplibrary.ui.home.GreetingHero
import com.kpoplibrary.ui.home.HERO_KEY
import com.kpoplibrary.ui.home.ObserveHomeVisits
import com.kpoplibrary.ui.home.homeSettings
import com.kpoplibrary.ui.si.SiAskScreen
import com.kpoplibrary.ui.si.SiAskViewModel
import com.kpoplibrary.ui.si.SiNewsDetailScreen
import com.kpoplibrary.ui.si.SiNewsScreen
import com.kpoplibrary.ui.si.SiNewsViewModel
import com.kpoplibrary.ui.si.SiPairingScreen
import com.kpoplibrary.ui.si.SiSettingsScreen
import com.kpoplibrary.ui.si.SiSettingsViewModel
import com.kpoplibrary.ui.si.SiUsageScreen
import java.util.UUID
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun LibraryApp(
    vm: LibraryViewModel, startup: LibraryStartupState.Ready, retryStartup: () -> Unit
) {
    val latestStartup by rememberUpdatedState(startup)
    val nav = rememberSwipeDismissableNavController()
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val density = LocalDensity.current
    val scale = when (prefs.scale) {
        "小" -> .9f
        "大" -> 1.1f
        else -> 1f
    }
    val replacements by vm.replacementCount.collectAsStateWithLifecycle()
    var lastReplacement by rememberSaveable { mutableStateOf(replacements) }
    LaunchedEffect(replacements) {
        if (replacements != lastReplacement) {
            lastReplacement = replacements
            if (nav.currentDestination?.route in
                setOf("artist/{id}", "group/{id}", "company/{id}", "browse_company/{id}")) {
                nav.popBackStack("home", inclusive = false)
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, vm, context) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.daysMatterClock.observe(context, vm::refreshDaysMatterDate)
        }
    }
    val calendar by vm.daysMatterCalendar.collectAsStateWithLifecycle()
    ObserveHomeVisits(vm, prefs, calendar.today)
    val pendingAlert by vm.favoriteAlert.collectAsStateWithLifecycle()
    val favoriteAlert = pendingAlert?.takeIf {
        it.date == calendar.today && it.date == vm.daysMatterClock.read().date &&
            prefs.shouldShowAnniversaryAlert(it.date.toString())
    }
    val homeUncovered by rememberUpdatedState(favoriteAlert == null)

    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale * scale),
        LocalRoundMode provides prefs.roundMode,
        LocalRotaryEnabled provides prefs.rotaryEnabled,
        LocalHapticEnabled provides prefs.hapticEnabled,
        LocalHapticIntensity provides prefs.hapticIntensity,
        LocalThemeColor provides prefs.themeColor,
        LocalAnimationsEnabled provides prefs.animations,
    ) {
        KPopTheme(prefs.themeColor) {
            AppScaffold {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    HierarchicalFocusCoordinator(requiresFocus = { favoriteAlert == null }) {
                        SwipeDismissableNavHost(
                            navController = nav,
                            startDestination = "home",
                        ) {
                            composable("home") {
                                HomePagerScreen(vm, prefs, nav, latestStartup, retryStartup, homeUncovered)
                            }
                            composable("tags") { TagLibraryScreen(vm, nav) }
                            composable("tag/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                TagDetailScreen(vm, it.arguments!!.getLong("id"), nav)
                            }
                            composable("search") { SearchScreen(vm, prefs) { nav.navigate(it) } }
                            composable("favorites") { FavoritesScreen(vm) { nav.navigate(it) } }
                            composable("days_matter") { DaysMatterScreen(vm, nav) }
                            composable("artist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                val id = it.arguments!!.getLong("id")
                                FilteredDetail(remember(id) { vm.artistVisible(id) }, nav) { ArtistScreen(vm, id, nav) }
                            }
                            composable("group/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                val id = it.arguments!!.getLong("id")
                                FilteredDetail(remember(id) { vm.groupVisible(id) }, nav) { GroupScreen(vm, id, nav) }
                            }
                            composable(
                                "timeline/{ownerType}/{ownerId}",
                                arguments = listOf(
                                    navArgument("ownerType") { type = NavType.StringType },
                                    navArgument("ownerId") { type = NavType.LongType }
                                )
                            ) {
                                TimelineScreen(
                                    vm,
                                    it.arguments!!.getString("ownerType")!!,
                                    it.arguments!!.getLong("ownerId"),
                                    nav
                                )
                            }
                            composable("company/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                CompanyScreen(vm, it.arguments!!.getLong("id"), nav)
                            }
                            composable("browse_company/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                BrowseCompanyScreen(vm, it.arguments!!.getLong("id"), nav)
                            }
                            composable("generations") { GenerationSelectionScreen(prefs, nav) }
                            composable(
                                "generation/{value}",
                                arguments = listOf(navArgument("value") { type = NavType.StringType })
                            ) {
                                GenerationGroupsScreen(
                                    vm,
                                    it.arguments!!.getString("value")!!,
                                    prefs.generationInternational,
                                    nav
                                )
                            }
                            composable("random") { RandomDiscoveryScreen(vm, nav) }
                            composable(
                                "browse_category/{companyId}/{type}",
                                arguments = listOf(
                                    navArgument("companyId") { type = NavType.LongType },
                                    navArgument("type") { type = NavType.StringType }
                                )
                            ) {
                                BrowseCategoryScreen(vm, it.arguments!!.getLong("companyId"), it.arguments!!.getString("type")!!, nav)
                            }
                            composable("settings") {
                                val filter by vm.contentGroupType.collectAsStateWithLifecycle()
                                SettingsScreen(
                                    prefs = prefs,
                                    groupType = filter,
                                    onThemeColorChange = prefs::persistThemeColor,
                                    close = { nav.popBackStack() },
                                    openAbout = { nav.navigate("about") },
                                    openDatabaseManagement = { nav.navigate("database_management") },
                                    openSiSettings = { nav.navigate("si_settings") }
                                )
                            }
                            composable("si_settings") {
                                val siVm: SiSettingsViewModel = viewModel()
                                SiSettingsScreen(
                                    siVm,
                                    openPairing = { profileId ->
                                        if (profileId == null) {
                                            nav.navigate("si_pairing")
                                        } else {
                                            nav.navigate("si_pairing?profileId=$profileId")
                                        }
                                    },
                                    openUsage = { nav.navigate("si_usage") },
                                )
                            }
                            composable("si_usage") {
                                val siVm: SiSettingsViewModel = viewModel()
                                SiUsageScreen(siVm)
                            }
                            composable(
                                "si_pairing?profileId={profileId}",
                                arguments = listOf(
                                    navArgument("profileId") {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    }
                                ),
                            ) {
                                val profileId = it.arguments?.getString("profileId")?.let(UUID::fromString)
                                val siVm: SiSettingsViewModel = viewModel()
                                SiPairingScreen(siVm, profileId) { nav.popBackStack() }
                            }
                            composable("si_news") {
                                val siNewsVm: SiNewsViewModel = viewModel(factory = viewModelFactory {
                                    initializer { SiNewsViewModel(context.applicationContext as Application, vm.contentGroupType) }
                                })
                                SiNewsScreen(
                                    siNewsVm,
                                    openSiSettings = { nav.navigate("si_settings") },
                                    openDetail = { nav.navigate("si_news_detail/$it") },
                                )
                            }
                            composable("si_news_detail/{story}") { entry ->
                                val owner = remember(entry) { nav.getBackStackEntry("si_news") }
                                val siNewsVm: SiNewsViewModel = viewModel(owner, factory = viewModelFactory {
                                    initializer { SiNewsViewModel(context.applicationContext as Application, vm.contentGroupType) }
                                })
                                SiNewsDetailScreen(siNewsVm, entry.arguments?.getString("story").orEmpty()) {
                                    nav.popBackStack()
                                }
                            }
                            composable(
                                "si_ask?artistId={artistId}",
                                arguments = listOf(
                                    navArgument("artistId") {
                                        type = NavType.StringType
                                        nullable = true
                                        defaultValue = null
                                    }
                                ),
                            ) {
                                val artistId = it.arguments?.getString("artistId")?.toLongOrNull()
                                val content: @Composable () -> Unit = {
                                    val app = LocalContext.current.applicationContext as Application
                                    val siAskVm: SiAskViewModel = viewModel(
                                        factory = viewModelFactory {
                                            initializer { SiAskViewModel(app, artistId) }
                                        }
                                    )
                                    SiAskScreen(siAskVm, openSiSettings = { nav.navigate("si_settings") })
                                }
                                if (artistId == null) content()
                                else FilteredDetail(remember(artistId) { vm.artistVisible(artistId) }, nav, content)
                            }
                            composable("database_management") {
                                DatabaseManagementScreen(vm) {
                                    vm.cancelDatabaseTransfer()
                                    nav.popBackStack()
                                }
                            }
                            composable("about") { AboutScreen { nav.popBackStack() } }
                        }
                    }

                    favoriteAlert?.let { alert ->
                        HierarchicalFocusCoordinator(requiresFocus = { true }) {
                            FavoriteAnniversaryDialog(
                                alert = alert,
                                onGoToDaysMatter = {
                                    vm.dismissFavoriteAlert(alert, prefs)
                                    vm.resetDaysMatterDateToToday()
                                    nav.navigate("days_matter")
                                },
                                onDismiss = {
                                    vm.dismissFavoriteAlert(alert, prefs)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilteredDetail(visible: kotlinx.coroutines.flow.Flow<Boolean>, nav: NavHostController, content: @Composable () -> Unit) {
    val allowed by visible.collectAsStateWithLifecycle(initialValue = false)
    if (allowed) content() else WearList {
        item { Text("当前内容被筛选隐藏") }
        item { NavButton("返回") { nav.popBackStack() } }
    }
}

@Composable
private fun HomePagerScreen(
    vm: LibraryViewModel, prefs: AppPreferences, nav: NavHostController,
    startup: LibraryStartupState.Ready, retryStartup: () -> Unit, uncovered: Boolean
) {
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        HierarchicalFocusCoordinator(requiresFocus = { page == pagerState.currentPage }) {
            when (page) {
                0 -> TagLibraryScreen(vm, nav)
                1 -> HomeScreen(
                    vm,
                    prefs,
                    pageActive = uncovered && pagerState.currentPage == 1 && !pagerState.isScrollInProgress,
                    onSearch = { nav.navigate("search") },
                    onDaysMatter = { nav.navigate("days_matter") },
                    onFavorites = { nav.navigate("favorites") },
                    onSettings = { nav.navigate("settings") },
                    onSiNews = { nav.navigate("si_news") },
                    onSiAsk = { nav.navigate("si_ask") },
                    databaseNotice = {
                        val update = startup.update
                        if (update != null) {
                            NavButton("资料更新需要确认", "查看收藏影响") {
                                vm.openBundledUpdate(update)
                                nav.navigate("database_management")
                            }
                        } else if (startup.retrying) {
                            Text("正在重试更新…")
                        } else if (startup.updateFailed) {
                            NavButton("更新失败，正在使用原资料", "重试", retryStartup)
                        }
                    }
                )
                else -> BrowseCompaniesScreen(
                    vm = vm,
                    openCompany = { nav.navigate("browse_company/$it") },
                    openGenerations = { nav.navigate("generations") },
                    openRandom = { nav.navigate("random") }
                )
            }
        }
    }
}

@Stable
class AppPreferences(private val context: Context) {
    private val store = context.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
    var scale by mutableStateOf(store.getString("scale", "标准") ?: "标准")
        private set
    var roundMode by mutableStateOf(store.getBoolean("round", true))
        private set
    /** CN = 中国粉圈六代（默认）；INTL = 国际五代。 */
    var generationStandard by mutableStateOf(store.getString("generation_standard", "CN") ?: "CN")
        private set
    val generationInternational: Boolean get() = generationStandard == "INTL"
    var animations by mutableStateOf(store.getBoolean("animations", true))
        private set
    var homeGreeting by mutableStateOf(store.getBoolean("home_greeting", true))
        private set
    var homeMotion by mutableStateOf(store.getBoolean("home_motion", true))
        private set
    var homeNames by mutableStateOf(store.getBoolean("home_names", true))
        private set
    var homeEmoji by mutableStateOf(store.getBoolean("home_emoji", true))
        private set
    var rotaryEnabled by mutableStateOf(store.getBoolean("rotary", true))
        private set
    var hapticEnabled by mutableStateOf(store.getBoolean("haptic_enabled", true))
        private set
    var hapticIntensity by mutableStateOf(HapticIntensity.fromName(store.getString("haptic_intensity", HapticIntensity.STANDARD.name)))
        private set
    var themeColor by mutableStateOf(getStoredThemeColor(context))
        private set
    var lastAnniversaryAlertDate by mutableStateOf(store.getString("last_anniversary_alert_date", "") ?: "")
        private set
    var searchHistory by mutableStateOf(loadSearchHistory())
        private set

    private fun loadSearchHistory(): List<String> {
        val raw = store.getString("search_history", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return try {
            val jsonArray = org.json.JSONArray(raw)
            List(jsonArray.length()) { jsonArray.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val updated = listOf(trimmed) + searchHistory.filterNot { it.equals(trimmed, ignoreCase = true) }
        val limited = updated.take(8)
        searchHistory = limited
        val jsonArray = org.json.JSONArray()
        limited.forEach { jsonArray.put(it) }
        store.edit().putString("search_history", jsonArray.toString()).apply()
    }

    fun clearSearchHistory() {
        searchHistory = emptyList()
        store.edit().remove("search_history").apply()
    }

    fun persistScale(value: String) { scale = value; store.edit().putString("scale", value).apply() }
    fun persistRoundMode(value: Boolean) { roundMode = value; store.edit().putBoolean("round", value).apply() }
    fun persistFilter(value: String) { store.edit().putString("filter", value).apply() }
    fun persistGenerationStandard(value: String) {
        generationStandard = value
        store.edit().putString("generation_standard", value).apply()
    }
    fun persistAnimations(value: Boolean) { animations = value; store.edit().putBoolean("animations", value).apply() }
    fun persistHomeGreeting(value: Boolean) { homeGreeting = value; store.edit().putBoolean("home_greeting", value).apply() }
    fun persistHomeMotion(value: Boolean) { homeMotion = value; store.edit().putBoolean("home_motion", value).apply() }
    fun persistHomeNames(value: Boolean) { homeNames = value; store.edit().putBoolean("home_names", value).apply() }
    fun persistHomeEmoji(value: Boolean) { homeEmoji = value; store.edit().putBoolean("home_emoji", value).apply() }
    fun persistRotaryEnabled(value: Boolean) { rotaryEnabled = value; store.edit().putBoolean("rotary", value).apply() }
    fun persistHapticEnabled(value: Boolean) { hapticEnabled = value; store.edit().putBoolean("haptic_enabled", value).apply() }
    fun persistHapticIntensity(value: HapticIntensity) { hapticIntensity = value; store.edit().putString("haptic_intensity", value.name).apply() }
    fun persistThemeColor(value: ThemeColor) {
        themeColor = value
        saveStoredThemeColor(context, value)
    }
    fun persistLastAnniversaryAlertDate(value: String) {
        lastAnniversaryAlertDate = value
        store.edit().putString("last_anniversary_alert_date", value).apply()
    }
    fun shouldShowAnniversaryAlert(todayStr: String): Boolean = lastAnniversaryAlertDate != todayStr
}

internal val LocalRoundMode = staticCompositionLocalOf { true }
internal val LocalRotaryEnabled = staticCompositionLocalOf { true }
internal val LocalThemeColor = staticCompositionLocalOf { ThemeColor.PURPLE }
internal val LocalAnimationsEnabled = staticCompositionLocalOf { true }

@Composable
internal fun WearList(
    scaleItems: Boolean = true,
    state: ScalingLazyListState = rememberScalingLazyListState(),
    fullHeightHeader: Boolean = false,
    content: ScalingLazyListScope.() -> Unit
) {
    val rotaryEnabled = LocalRotaryEnabled.current
    val hapticEnabled = LocalHapticEnabled.current
    val themeColor = LocalThemeColor.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val rotaryBehavior = if (rotaryEnabled) {
        RotaryScrollableDefaults.behavior(
            scrollableState = state,
            flingBehavior = null,
            hapticFeedbackEnabled = hapticEnabled,
        )
    } else {
        null
    }
    ScreenScaffold(
        scrollState = state,
        timeText = { TimeText() },
        scrollIndicator = { ScrollIndicator(state) }
    ) {
        TopSpotlightBackground(
            themeColor = themeColor,
            animationsEnabled = animationsEnabled,
        ) {
            ScalingLazyColumn(
                state = state,
                scalingParams = if (scaleItems && !fullHeightHeader) ScalingLazyColumnDefaults.scalingParams()
                    else ScalingLazyColumnDefaults.scalingParams(edgeScale = 1f, edgeAlpha = 1f),
                rotaryScrollableBehavior = rotaryBehavior,
                // The implicit centering spacer adds a 4dp gap when dragging a tall first item
                // back to the very top. A full-height header already centers itself.
                autoCentering = if (fullHeightHeader) null else AutoCenteringParams(itemIndex = 0),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = if (fullHeightHeader) 0.dp else 20.dp),
                modifier = Modifier.fillMaxSize(),
                content = content
            )
        }
    }
}

@Composable
fun HomeScreen(
    vm: LibraryViewModel,
    prefs: AppPreferences,
    onSearch: () -> Unit,
    onDaysMatter: () -> Unit,
    onFavorites: () -> Unit,
    onSettings: () -> Unit,
    onSiNews: () -> Unit = {},
    onSiAsk: () -> Unit = {},
    pageActive: Boolean = true,
    databaseNotice: @Composable () -> Unit = {}
) {
    val info by vm.databaseInfo.collectAsStateWithLifecycle()
    val welcome = prefs.homeGreeting
    // The two layouts have different first-item heights. Keep their saved anchors separate.
    val state = key(welcome) {
        if (welcome) rememberScalingLazyListState(initialCenterItemIndex = 0)
        else rememberScalingLazyListState()
    }
    WearList(state = state, fullHeightHeader = welcome) {
        if (welcome) item(key = HERO_KEY) {
            GreetingHero(
                visit = vm.homeGreeting.visit,
                onShown = vm.homeGreeting::shown,
                list = state,
                pageActive = pageActive,
                animate = prefs.homeMotion,
                modifier = Modifier.fillMaxWidth().fillParentMaxHeight()
            )
        } else item(key = "home-header") {
            ListHeader {
                Text(
                    "K-POP Library",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
        item(key = "home-database-notice") { databaseNotice() }
        item(key = "home-search") {
            NavButton("搜索", "团体、艺人或公司", onSearch)
        }
        item(key = "home-si-news") {
            NavButton(
                stringResource(R.string.si_news_title),
                stringResource(R.string.si_news_entry_subtitle),
                onSiNews
            )
        }
        item(key = "home-si-ask") {
            NavButton(
                stringResource(R.string.si_ask_title),
                stringResource(R.string.si_ask_entry_subtitle),
                onSiAsk
            )
        }
        item(key = "home-daysmatter") {
            NavButton("纪念日", "艺人生日与出道日", onDaysMatter)
        }
        item(key = "home-favorites") {
            NavButton("收藏夹", "本命与收藏", onFavorites)
        }
        item(key = "home-info") {
            KPopCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "数据更新至：${info?.lastUpdateDate ?: "读取中…"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item(key = "home-settings") {
            // Reserve room below the last button without reducing fillParentMaxHeight above.
            val inset = if (welcome) Modifier.fillParentMaxHeight(.27f) else Modifier
            Column {
                NavButton("设置", "显示、筛选与主题", onSettings)
                if (welcome) Spacer(inset)
            }
        }
    }
}

@Composable
private fun BrowseCard(title: String, subtitle: String, onClick: () -> Unit) {
    KPopCardButton(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.wearMarquee()
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.wearMarquee()
                )
            }
        }
    }
}

@Composable
fun BrowseCompaniesScreen(
    vm: LibraryViewModel,
    openCompany: (Long) -> Unit,
    openGenerations: () -> Unit,
    openRandom: () -> Unit
) {
    val companies by vm.pagedCompanies.collectAsStateWithLifecycle(emptyList())
    WearList {
        item(key = "browse-header") {
            ListHeader { Text("K-POP 浏览", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "browse-generations") {
            NavButton("按世代浏览", "中国六代 / 国际五代", openGenerations)
        }
        item(key = "browse-random") {
            NavButton("随机发现", "团体 · 艺人 · 公司", openRandom)
        }
        item(key = "browse-companies-header") {
            ListHeader { Text("公司", style = MaterialTheme.typography.titleSmall) }
        }
        if (companies.isEmpty()) {
            item(key = "browse-empty") { Text("暂无公司数据", style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(
                count = companies.size,
                key = { index -> "company-${companies[index].id}" }
            ) { index ->
                val company = companies[index]
                BrowseCard(company.name, "旗下团体 ${company.groupCount} 个") { openCompany(company.id) }
            }
        }
    }
}

@Composable
fun BrowseCompanyScreen(vm: LibraryViewModel, companyId: Long, nav: NavHostController) {
    val filter by vm.contentGroupType.collectAsStateWithLifecycle()
    val companyFlow = remember(companyId) { vm.company(companyId) }
    val countsFlow = remember(companyId) { vm.companyCategoryCounts(companyId) }
    val company by companyFlow.collectAsStateWithLifecycle(null)
    val counts by countsFlow.collectAsStateWithLifecycle(null)
    WearList {
        item(key = "company-header") {
            ListHeader { Text(company?.name ?: "公司分类", style = MaterialTheme.typography.titleMedium) }
        }
        if (filter == null || filter == "BOY") item(key = "company-boy") {
            BrowseCard("男团", "${counts?.boyGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/BOY")
            }
        }
        if (filter == null || filter == "GIRL") item(key = "company-girl") {
            BrowseCard("女团", "${counts?.girlGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/GIRL")
            }
        }
        if (filter == null) item(key = "company-solo") {
            BrowseCard("Solo 艺人", "${counts?.soloCount ?: 0} 位艺人") {
                nav.navigate("browse_category/$companyId/SOLO")
            }
        }
        item(key = "company-details") {
            NavButton("公司详情", "介绍与旗下团体") { nav.navigate("company/$companyId") }
        }
    }
}

@Composable
fun BrowseCategoryScreen(vm: LibraryViewModel, companyId: Long, type: String, nav: NavHostController) {
    val isSolo = type == "SOLO"
    if (isSolo) {
        val flow = remember(companyId) { vm.pagedSoloArtists(companyId) }
        val artists by flow.collectAsStateWithLifecycle(emptyList())
        WearList {
            item(key = "category-header") {
                ListHeader { Text("Solo 艺人", style = MaterialTheme.typography.titleMedium) }
            }
            if (artists.isEmpty()) {
                item(key = "category-empty") { Text("暂无 Solo 艺人", style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(
                    count = artists.size,
                    key = { index -> "solo-${artists[index].id}" }
                ) { index ->
                    val artist = artists[index]
                    BrowseCard(artist.name, "Solo 艺人") { nav.navigate("artist/${artist.id}") }
                }
            }
        }
    } else {
        val flow = remember(companyId, type) { vm.pagedGroups(companyId, type) }
        val groups by flow.collectAsStateWithLifecycle(emptyList())
        WearList {
            item(key = "category-header") {
                ListHeader { Text(if (type == "BOY") "男团" else "女团", style = MaterialTheme.typography.titleMedium) }
            }
            if (groups.isEmpty()) {
                item(key = "category-empty") { Text("暂无团体", style = MaterialTheme.typography.bodyMedium) }
            } else {
                items(
                    count = groups.size,
                    key = { index -> "group-${groups[index].id}" }
                ) { index ->
                    val group = groups[index]
                    val year = group.debutDate.take(4).ifBlank { "未知" }
                    BrowseCard(group.name, "出道 $year · ${group.memberCount} 位成员") {
                        nav.navigate("group/${group.id}")
                    }
                }
            }
        }
    }
}

@Composable
fun GenerationSelectionScreen(prefs: AppPreferences, nav: NavHostController) {
    val international = prefs.generationInternational
    val maxGeneration = if (international) 5 else 6
    val standardLabel = if (international) "国际五代" else "中国粉圈六代"
    WearList {
        item(key = "generations-header") {
            ListHeader { Text("K-pop 世代 · $standardLabel", style = MaterialTheme.typography.titleMedium) }
        }
        (1..maxGeneration).forEach { generation ->
            item(key = "generation-$generation") {
                NavButton("第 $generation 代", "查看该世代团体") {
                    nav.navigate("generation/$generation")
                }
            }
        }
        item(key = "generations-settings") {
            NavButton("切换世代口径", "当前：$standardLabel") {
                prefs.persistGenerationStandard(if (international) "CN" else "INTL")
            }
        }
    }
}

@Composable
fun GenerationGroupsScreen(
    vm: LibraryViewModel,
    generation: String,
    international: Boolean,
    nav: NavHostController
) {
    val groupsFlow = remember(generation, international) { vm.groupsByGeneration(generation, international) }
    val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
    val boyGroups = remember(groups) { groups.filter { it.type == GroupType.BOY } }
    val girlGroups = remember(groups) { groups.filter { it.type == GroupType.GIRL } }
    val mixedGroups = remember(groups) { groups.filter { it.type == GroupType.MIXED } }
    val standardLabel = if (international) "国际" else "中国粉圈"
    WearList {
        item(key = "gen-header") {
            ListHeader { Text("第 $generation 代 · $standardLabel", style = MaterialTheme.typography.titleMedium) }
        }
        generationSection("女团", generation, standardLabel, girlGroups, nav)
        generationSection("男团", generation, standardLabel, boyGroups, nav)
        generationSection("混合团体", generation, standardLabel, mixedGroups, nav)
        if (groups.isEmpty()) item(key = "gen-empty") { Text("该世代暂无团体", style = MaterialTheme.typography.bodyMedium) }
    }
}

private fun ScalingLazyListScope.generationSection(
    title: String,
    generation: String,
    standardLabel: String,
    groups: List<GroupSearchItem>,
    nav: NavHostController
) {
    if (groups.isEmpty()) return
    item(key = "generation-section-$title") {
        ListHeader { Text(title, style = MaterialTheme.typography.titleSmall) }
    }
    groups.forEach { group ->
        item(key = "generation-group-${group.id}") {
            BrowseCard(group.name, "第 $generation 代 · $standardLabel · $title") {
                nav.navigate("group/${group.id}")
            }
        }
    }
}

@Composable
fun RandomDiscoveryScreen(vm: LibraryViewModel, nav: NavHostController) {
    val target by vm.randomTarget.collectAsStateWithLifecycle()
    val loading by vm.randomLoading.collectAsStateWithLifecycle()
    val error by vm.randomError.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (target == null && !loading) vm.discoverRandom()
    }
    when (val current = target) {
        is RandomTarget.GroupTarget -> {
            val companyFlow = remember(current.item.companyId) { vm.company(current.item.companyId) }
            val company by companyFlow.collectAsStateWithLifecycle(null)
            RandomPreview(
                kind = "团体",
                name = current.item.name,
                subtitle = current.item.koreanName,
                fields = listOf(
                    DetailField("所属公司", company?.name.orEmpty()),
                    DetailField("出道日期", current.item.debutDate),
                    DetailField("世代", formatGenerationDual(current.item.generation, current.item.generationIntl)),
                    DetailField("代表作", current.item.representativeWorks, block = true),
                    DetailField("简介", current.item.description, block = true),
                ),
                open = { nav.navigate("group/${current.item.id}") },
                reroll = vm::discoverRandom
            )
        }
        is RandomTarget.ArtistTarget -> {
            val groupFlow = remember(current.item.groupId) {
                current.item.groupId?.let(vm::group) ?: flowOf(null)
            }
            val companyFlow = remember(current.item.companyId) { vm.company(current.item.companyId) }
            val group by groupFlow.collectAsStateWithLifecycle(null)
            val company by companyFlow.collectAsStateWithLifecycle(null)
            RandomPreview(
                kind = "艺人",
                name = current.item.name,
                subtitle = current.item.koreanName,
                fields = listOf(
                    DetailField("生日", current.item.birthday),
                    DetailField("所属团体", group?.name ?: "Solo"),
                    DetailField("所属公司", company?.name.orEmpty()),
                    DetailField("出道日期", current.item.debutDate),
                    DetailField("代表作", current.item.representativeWorks, block = true),
                    DetailField("简介", current.item.description, block = true),
                ),
                open = { nav.navigate("artist/${current.item.id}") },
                reroll = vm::discoverRandom
            )
        }
        is RandomTarget.CompanyTarget -> {
            val groupsFlow = remember(current.item.id) { vm.companyGroups(current.item.id) }
            val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
            RandomPreview(
                kind = "公司",
                name = current.item.name,
                subtitle = "旗下团体 ${groups.size} 个",
                fields = listOf(
                    DetailField("旗下团体", groups.joinToString("、") { it.name }.ifBlank { "暂无" }, block = true),
                    DetailField("简介", current.item.description, block = true),
                ),
                open = { nav.navigate("company/${current.item.id}") },
                reroll = vm::discoverRandom
            )
        }
        null -> WearList {
            item(key = "random-header") {
                ListHeader { Text("随机发现", style = MaterialTheme.typography.titleMedium) }
            }
            if (loading) {
                item(key = "random-loading") {
                    WearLoadingIndicator("正在寻找灵感…")
                }
            } else {
                item(key = "random-status") {
                    Text(
                        error?.let { "发现失败：$it" } ?: "暂无可用数据",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                item(key = "random-retry") { NavButton("再试一次", onClick = vm::discoverRandom) }
            }
        }
    }
}

@Composable
private fun RandomPreview(
    kind: String,
    name: String,
    subtitle: String,
    fields: List<DetailField>,
    open: () -> Unit,
    reroll: () -> Unit
) {
    val visibleFields = remember(fields) { fields.filter { it.value.isNotBlank() } }
    WearList {
        item(key = "random-title") {
            ListHeader { Text("随机发现 · $kind", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "random-card") { BrowseCard(name, subtitle.ifBlank { kind }, open) }
        items(
            count = visibleFields.size,
            key = { index -> "random-field-$index-${visibleFields[index].label}" }
        ) { index ->
            DetailFieldCard(field = visibleFields[index])
        }
        item(key = "random-again") { NavButton("换一个", "重新随机发现", reroll) }
    }
}

@Composable
private fun NavButton(label: String, secondary: String? = null, onClick: () -> Unit) {
    KPopCardButton(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.wearMarquee()
            )
            if (!secondary.isNullOrBlank()) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.wearMarquee()
                )
            }
        }
    }
}

@Composable
fun SearchScreen(vm: LibraryViewModel, prefs: AppPreferences, open: (String) -> Unit) {
    val results by vm.results.collectAsStateWithLifecycle()
    val visibleGroups = results?.groups.orEmpty()
    WearList {
        item(key = "search-header") {
            ListHeader { Text("搜索资料库", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "search-field") {
            SearchField(
                vm = vm,
                prefs = prefs,
                onSearchSubmitted = {
                    prefs.addSearchHistory(it)
                }
            )
        }
        if (results == null) {
            if (prefs.searchHistory.isNotEmpty()) {
                item(key = "search-history-header") {
                    ListHeader { Text("历史搜索", style = MaterialTheme.typography.titleSmall) }
                }
                items(
                    count = prefs.searchHistory.size,
                    key = { index -> "history-${prefs.searchHistory[index]}" }
                ) { index ->
                    val keyword = prefs.searchHistory[index]
                    NavButton(
                        label = keyword,
                        secondary = "点击快速搜索"
                    ) {
                        vm.query.value = keyword
                    }
                }
                item(key = "search-clear-history") {
                    NavButton("清空历史记录", "删除所有搜索历史") {
                        prefs.clearSearchHistory()
                    }
                }
            } else {
                item(key = "search-prompt") {
                    Text(
                        "请输入搜索内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            if (results!!.artists.isNotEmpty()) {
                item(key = "search-artists-header") { ListHeader { Text("艺人", style = MaterialTheme.typography.titleSmall) } }
                items(
                    count = results!!.artists.size,
                    key = { index -> "artist-${results!!.artists[index].id}" }
                ) { index ->
                    val artist = results!!.artists[index]
                    NavButton(artist.name, "艺人") {
                        prefs.addSearchHistory(vm.query.value)
                        open("artist/${artist.id}")
                    }
                }
            }
            if (visibleGroups.isNotEmpty()) {
                item(key = "search-groups-header") { ListHeader { Text("团体", style = MaterialTheme.typography.titleSmall) } }
                items(
                    count = visibleGroups.size,
                    key = { index -> "group-${visibleGroups[index].id}" }
                ) { index ->
                    val group = visibleGroups[index]
                    NavButton(group.name, group.type.name) {
                        prefs.addSearchHistory(vm.query.value)
                        open("group/${group.id}")
                    }
                }
            }
            if (results!!.companies.isNotEmpty()) {
                item(key = "search-companies-header") { ListHeader { Text("公司", style = MaterialTheme.typography.titleSmall) } }
                items(
                    count = results!!.companies.size,
                    key = { index -> "company-${results!!.companies[index].id}" }
                ) { index ->
                    val company = results!!.companies[index]
                    NavButton(company.name) {
                        prefs.addSearchHistory(vm.query.value)
                        open("company/${company.id}")
                    }
                }
            }
            if (results!!.artists.isEmpty() && visibleGroups.isEmpty() && results!!.companies.isEmpty()) {
                item(key = "search-empty") {
                    Text(
                        "未找到相关内容",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    vm: LibraryViewModel,
    prefs: AppPreferences,
    onSearchSubmitted: (String) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf(vm.query.value) }

    LaunchedEffect(vm.query.value) {
        if (query != vm.query.value) {
            query = vm.query.value
        }
    }

    WearTextField(
        value = query,
        onValueChange = {
            query = it
            vm.query.value = it
        },
        placeholder = "输入艺人/团体/公司",
        leadingIcon = {
            SearchIcon(
                tint = LocalThemeColor.current.primary.copy(alpha = 0.9f),
                modifier = Modifier.size(18.dp)
            )
        },
        onSubmit = {
            if (query.isNotBlank()) {
                prefs.addSearchHistory(query)
                onSearchSubmitted(query)
            }
        },
    )
}

@Composable
fun ArtistScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val artistFlow = remember(id) { vm.artist(id) }
    val item by artistFlow.collectAsStateWithLifecycle(null)
    val tags by remember(id) { vm.artistTags(id) }.collectAsStateWithLifecycle(emptyList())
    val aliases by remember(id) { vm.artistAliases(id) }.collectAsStateWithLifecycle(emptyList())
    val timeline by remember(id) { vm.timelineEvents("ARTIST", id) }.collectAsStateWithLifecycle(emptyList())
    val chineseNames = remember(item, aliases) {
        val aliasNames = aliases
            .filter {
                it.verified && it.language == "zh" &&
                    it.kind in setOf("OFFICIAL_HANJA", "OFFICIAL_CN", "STAGE_CN", "FAN_TRANSLIT")
            }
            .map { it.name }
        (listOfNotNull(item?.chineseName) + aliasNames).distinct()
    }
    val fields = remember(item, chineseNames) {
        item?.let { artist ->
            listOfNotNull(
                chineseNames.takeIf { it.isNotEmpty() }?.let { DetailField("中文名", it.joinToString(" / ")) },
                DetailField("韩文名", artist.koreanName),
                artist.birthName?.let { DetailField("本名", it) },
                artist.nationality?.let { DetailField("国籍", it) },
                DetailField("生日", artist.birthday),
                artist.zodiac?.let { DetailField("星座", it) },
                artist.chineseZodiac?.let { DetailField("生肖", it) },
                artist.height?.let { DetailField("身高", it) },
                artist.weight?.let { DetailField("体重", it) },
                artist.bloodType?.let { DetailField("血型", it) },
                DetailField("出道", artist.debutDate),
                artist.fandomDisplayName.takeIf { it.isNotBlank() }?.let { DetailField("粉丝名", it) },
                formatArtistStatus(artist)?.let { DetailField("状态", it, block = true) },
                artist.mbti?.let { DetailField("MBTI", it) },
                artist.emoji?.let { DetailField("代表 Emoji", it) },
                artist.position?.let { DetailField("定位", it) },
                artist.favoriteFood?.let { DetailField("喜欢的食物", it) },
                artist.favoriteFruit?.let { DetailField("喜欢的水果", it) },
                artist.favoriteSnack?.let { DetailField("喜欢的零食", it) },
                artist.favoriteColor?.let { DetailField("喜欢的颜色", it) },
                artist.animalSymbol?.let { DetailField("动物塑", it) },
                DetailField("代表作品", artist.representativeWorks, block = true),
                artist.funFacts?.let { DetailField("趣闻", it, block = true) },
                DetailField("简介", artist.description, block = true),
            )
        }.orEmpty()
    }
    val tagItems = remember(tags) {
        tags.map { DetailTag(it.id, formatTag(it.emoji, it.name)) }
    }
    val links = remember(item?.groupId, item?.companyId) {
        listOfNotNull(
            item?.groupId?.let { DetailLink("所属团体", "group/$it", "查看团体详情") },
            item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }
        )
    }
    val images = key(item) {
        val loaded by produceState(emptyList<String>()) {
            value = item?.let { vm.artistImages(it) }.orEmpty()
        }
        loaded
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "artist") },
        item?.name ?: "艺人",
        fields,
        links,
        nav,
        images,
        tagItems,
        loading = item == null,
        siAskArtistId = id,
        timelineRoute = "timeline/ARTIST/$id",
        timelineCount = timeline.size
    )
}

private fun formatTag(emoji: String?, name: String): String =
    if (emoji.isNullOrBlank()) "#$name" else "$emoji $name"

private fun formatGroupStatus(group: Group): String? {
    if (group.careerStatus == "ACTIVE") return null
    val label = when (group.careerStatus) {
        "DISBANDED" -> "已解散"
        "HIATUS" -> "暂停活动"
        else -> group.careerStatus
    }
    return listOfNotNull(label, group.statusDate?.takeIf { it.isNotBlank() }, group.statusNote?.takeIf { it.isNotBlank() })
        .joinToString(" · ")
}

private fun formatArtistStatus(artist: Artist): String? {
    val labels = buildList {
        if (artist.memberStatus == "FORMER") add("已退团")
        if (artist.lifeStatus == "DECEASED") add("已故")
    }
    if (labels.isEmpty()) return null
    return (labels + listOfNotNull(artist.statusDate?.takeIf { it.isNotBlank() }, artist.statusNote?.takeIf { it.isNotBlank() }))
        .joinToString(" · ")
}

/** 数据库里世代存的是纯数字字符串；非数字时原样展示，避免出现「第 三代 代」。 */
private fun formatGeneration(value: String): String =
    if (value.isNotBlank() && value.all { it.isDigit() }) "第 $value 代" else value

private fun formatGenerationDual(cn: String, intl: String): String {
    val cnText = if (cn.isNotBlank()) "${formatGeneration(cn)}（中国粉圈）" else ""
    val intlText = if (intl.isNotBlank()) "${formatGeneration(intl)}（国际）" else ""
    return listOf(cnText, intlText).filter { it.isNotBlank() }.joinToString(" / ")
}

@Composable
fun TagLibraryScreen(vm: LibraryViewModel, nav: NavHostController) {
    val tags by remember { vm.tags() }.collectAsStateWithLifecycle(emptyList())
    WearList {
        item(key = "tags-header") {
            ListHeader { Text("标签探索库", style = MaterialTheme.typography.titleMedium) }
        }
        if (tags.isEmpty()) {
            item(key = "tags-empty") { Text("暂无标签数据", style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(
                count = (tags.size + 1) / 2,
                key = { row -> "tag-row-${tags[row * 2].id}" }
            ) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val first = tags[row * 2]
                    TagChip(first.emoji, first.name) { nav.navigate("tag/${first.id}") }
                    if (row * 2 + 1 < tags.size) {
                        val second = tags[row * 2 + 1]
                        TagChip(second.emoji, second.name) { nav.navigate("tag/${second.id}") }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TagChip(emoji: String?, name: String, onClick: () -> Unit) {
    KPopCardButton(
        modifier = Modifier.weight(1f),
        onClick = onClick,
    ) {
        Text(
            text = if (emoji.isNullOrBlank()) "#$name" else "$emoji $name",
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .wearMarquee()
        )
    }
}

@Composable
fun TagDetailScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val tag by remember(id) { vm.tag(id) }.collectAsStateWithLifecycle(null)
    val artists by remember(id) { vm.artistsByTag(id) }.collectAsStateWithLifecycle(emptyList())
    WearList {
        item(key = "tag-header") {
            ListHeader { Text(tag?.let { formatTag(it.emoji, it.name) } ?: "标签", style = MaterialTheme.typography.titleMedium) }
        }
        if (artists.isEmpty()) {
            item(key = "tag-empty") { Text("暂无艺人", style = MaterialTheme.typography.bodyMedium) }
        } else {
            items(
                count = artists.size,
                key = { index -> "tag-artist-${artists[index].id}" }
            ) { index ->
                val artist = artists[index]
                BrowseCard(artist.name, "艺人") { nav.navigate("artist/${artist.id}") }
            }
        }
    }
}

@Composable
fun GroupScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val groupFlow = remember(id) { vm.group(id) }
    val membersFlow = remember(id) { vm.members(id) }
    val item by groupFlow.collectAsStateWithLifecycle(null)
    val members by membersFlow.collectAsStateWithLifecycle(emptyList())
    val timeline by remember(id) { vm.timelineEvents("GROUP", id) }.collectAsStateWithLifecycle(emptyList())
    val fields = remember(item) {
        item?.let { group ->
            listOfNotNull(
                DetailField("韩文名", group.koreanName),
                DetailField("出道", group.debutDate),
                DetailField("世代", formatGenerationDual(group.generation, group.generationIntl)),
                group.fandomDisplayName.takeIf { it.isNotBlank() }?.let { DetailField("粉丝名", it) },
                formatGroupStatus(group)?.let { DetailField("状态", it, block = true) },
                DetailField("代表作品", group.representativeWorks, block = true),
                DetailField("简介", group.description, block = true),
            )
        }.orEmpty()
    }
    val links = remember(item?.companyId, item?.name, members) {
        listOfNotNull(
            item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }
        ) + members.map {
            DetailLink(it.name, "artist/${it.id}", "所属团体：${item?.name.orEmpty()}")
        }
    }
    val images = key(item) {
        val loaded by produceState(emptyList<String>()) {
            value = item?.let { vm.groupImages(it) }.orEmpty()
        }
        loaded
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "group") },
        item?.name ?: "团体",
        fields,
        links,
        nav,
        images,
        loading = item == null,
        timelineRoute = "timeline/GROUP/$id",
        timelineCount = timeline.size
    )
}

@Composable
fun CompanyScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val companyFlow = remember(id) { vm.company(id) }
    val groupsFlow = remember(id) { vm.companyGroups(id) }
    val item by companyFlow.collectAsStateWithLifecycle(null)
    val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
    val fields = remember(item) {
        item?.let { listOf(DetailField("简介", it.description, block = true)) }.orEmpty()
    }
    val links = remember(groups) {
        groups.map { DetailLink(it.name, "group/${it.id}", "旗下团体") }
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "company") },
        item?.name ?: "公司",
        fields,
        links,
        nav,
        loading = item == null
    )
}

@Immutable
private data class FavoriteTarget(val id: Long, val type: String)

@Immutable
private data class DetailLink(val label: String, val route: String, val subtitle: String)

@Composable
private fun DetailList(
    vm: LibraryViewModel,
    target: FavoriteTarget,
    title: String,
    fields: List<DetailField>,
    links: List<DetailLink>,
    nav: NavHostController,
    images: List<String> = emptyList(),
    tags: List<DetailTag> = emptyList(),
    loading: Boolean = false,
    siAskArtistId: Long? = null,
    timelineRoute: String? = null,
    timelineCount: Int = 0,
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val favoriteFlow = remember(vm, target) { vm.favoriteState(target.id, target.type) }
    val favoriteState by favoriteFlow.collectAsStateWithLifecycle(null)
    val visibleFields = remember(fields) { fields.filter { it.value.isNotBlank() } }
    WearList {
        if (images.isNotEmpty()) {
            item(key = "detail-hero-image") {
                HeroImageHeader(
                    images = images,
                    contentDescription = title
                )
            }
        }
        item(key = "detail-header") {
            ListHeader { Text(title, style = MaterialTheme.typography.titleMedium) }
        }
        favoriteControls(
            title = title,
            type = target.type,
            state = favoriteState.takeUnless { loading },
            onAdd = { vm.setFavorite(target.id, target.type, true) },
            onRemove = { confirmed -> vm.setFavorite(target.id, target.type, false, confirmed) },
            onBiasChange = { vm.setBias(target.id, target.type, it) }
        )
        if (siAskArtistId != null) {
            item(key = "detail-si-ask") {
                KPopCardButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { nav.navigate("si_ask?artistId=$siAskArtistId") }
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = stringResource(R.string.si_ask_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.wearMarquee()
                        )
                        Text(
                            text = stringResource(R.string.si_ask_artist_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.wearMarquee()
                        )
                    }
                }
            }
        }
        if (loading && visibleFields.isEmpty()) {
            item(key = "detail-loading") {
                WearLoadingIndicator("正在加载…", animationsEnabled = animationsEnabled)
            }
        }
        items(
            count = visibleFields.size,
            key = { index -> "detail-field-$index-${visibleFields[index].label}" }
        ) { index ->
            DetailFieldCard(field = visibleFields[index])
        }
        if (timelineRoute != null && timelineCount > 0) {
            item(key = "detail-timeline") {
                BrowseCard("时间线", "$timelineCount 条记录") { nav.navigate(timelineRoute) }
            }
        }
        if (tags.isNotEmpty()) {
            item(key = "detail-tags") {
                DetailTagSection(tags = tags, onTagClick = { id -> nav.navigate("tag/$id") })
            }
        }
        items(
            count = links.size,
            key = { index -> links[index].route }
        ) { index ->
            val link = links[index]
            BrowseCard(link.label, link.subtitle) { nav.navigate(link.route) }
        }
    }
}

@Composable
fun FavoritesScreen(vm: LibraryViewModel, open: (String) -> Unit) {
    val favorites by vm.favorites.collectAsStateWithLifecycle(null)
    FavoritesList(favorites, open)
}

@Composable
internal fun FavoritesList(favorites: List<FavoriteListItem>?, open: (String) -> Unit) {
    val sections = remember(favorites) {
        favorites.orEmpty().groupBy { if (it.isBias) "bias" else it.targetType }
    }
    WearList {
        item(key = "fav-header") {
            ListHeader { Text("收藏夹", style = MaterialTheme.typography.titleMedium) }
        }
        fun section(type: String, title: String) {
            val entries = sections[type] ?: return
            val bias = type == "bias"
            item(key = "fav-$type-header") {
                ListHeader {
                    Text(title, style = MaterialTheme.typography.titleSmall,
                        color = if (bias) ThemeColor.PINK.primary else MaterialTheme.colorScheme.primary)
                }
            }
            items(
                count = entries.size,
                key = { index -> "favorite-${entries[index].targetType}-${entries[index].targetId}" }
            ) { index ->
                val entry = entries[index]
                val subtitle = when {
                    !bias -> null
                    entry.targetType == "artist" -> "艺人"
                    else -> "团体"
                }
                NavButton(if (bias) "♥ ${entry.targetName}" else entry.targetName, subtitle) {
                    open("${entry.targetType}/${entry.targetId}")
                }
            }
        }
        section("bias", "♥ 我的本命")
        section("artist", "收藏艺人")
        section("group", "收藏团体")
        section("company", "收藏公司")
        if (favorites == null) {
            item(key = "fav-loading") { WearLoadingIndicator("正在加载…") }
        } else if (favorites.isEmpty()) {
            item(key = "fav-empty") { Text("还没有收藏内容", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun eventTitle(name: String, isFavorite: Boolean, isBias: Boolean) = when {
    isBias -> "♥ $name"
    isFavorite -> "⭐ $name"
    else -> name
}

@Composable
fun DaysMatterScreen(vm: LibraryViewModel, nav: NavHostController) {
    val state by vm.daysMatterState.collectAsStateWithLifecycle()
    val calendar by vm.daysMatterCalendar.collectAsStateWithLifecycle()
    val selectedDate = calendar.selected
    val viewingMonth = calendar.month
    val monthEvents by vm.monthEventDays.collectAsStateWithLifecycle()
    val eventDays = monthEvents?.takeIf { it.first == viewingMonth }?.second.orEmpty()

    var showCalendar by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        HierarchicalFocusCoordinator(requiresFocus = { !showCalendar }) {
            WearList {
                item(key = "days-matter-header") {
                ListHeader {
                    Text(
                        text = "纪念日",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }

            item(key = "days-matter-date-card") {
                KPopCardButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showCalendar = true }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.dateText.ifBlank { "选择日期" },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.wearMarquee()
                            )
                            Text(
                                text = if (state.isToday) "今日 (点击展开月历)" else "点击展开月历",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "📅",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }

            if (!calendar.followsToday) {
                item(key = "days-matter-reset-today") {
                    NavButton("回到今天", secondary = "查看今日纪念日") {
                        vm.resetDaysMatterDateToToday()
                    }
                }
            }

            val birthdayTitle = if (state.isToday) "今日寿星" else "当日寿星"
            if (state.birthdays.isNotEmpty()) {
                item(key = "birthdays-header") {
                    ListHeader {
                        Text(
                            text = "$birthdayTitle (${state.birthdays.size})",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
                items(
                    count = state.birthdays.size,
                    key = { "birthday-${state.birthdays[it].id}" }
                ) { index ->
                    val item = state.birthdays[index]
                    val groupStr = item.groupName?.let { "$it · " } ?: ""
                    val leapStr = if (item.isLeapDaySpecial) " (闰年2.29)" else ""
                    val subtitle = "${groupStr}${item.age}岁 (${item.birthday.take(4)}年)$leapStr"
                    val title = eventTitle(item.name, item.isFavorite, item.isBias)
                    val secondaryText = if (item.koreanName.isNotBlank()) "${item.koreanName} · $subtitle" else subtitle

                    NavButton(
                        label = title,
                        secondary = secondaryText
                    ) {
                        nav.navigate("artist/${item.id}")
                    }
                }
            }

            val debutTitle = if (state.isToday) "今日出道" else "当日出道"
            if (state.debuts.isNotEmpty()) {
                item(key = "debuts-header") {
                    ListHeader {
                        Text(
                            text = "$debutTitle (${state.debuts.size})",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
                items(
                    count = state.debuts.size,
                    key = { "debut-${state.debuts[it].id}" }
                ) { index ->
                    val item = state.debuts[index]
                    val leapStr = if (item.isLeapDaySpecial) " (闰年2.29)" else ""
                    val subtitle = "出道 ${item.anniversaryYears} 周年 (${item.debutDate.take(4)}年)$leapStr"
                    val title = eventTitle(item.name, item.isFavorite, item.isBias)
                    val secondaryText = if (item.koreanName.isNotBlank()) "${item.koreanName} · $subtitle" else subtitle

                    NavButton(
                        label = title,
                        secondary = secondaryText
                    ) {
                        nav.navigate("group/${item.id}")
                    }
                }
            }

            if (state.isLoaded && state.isEmpty) {
                item(key = "days-matter-empty") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (state.isToday) "今日暂无爱豆生日或出道纪念日" else "该日暂无爱豆生日或出道纪念日",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item(key = "days-matter-back") {
                NavButton("返回", onClick = { nav.popBackStack() })
            }
        }
    }

    if (showCalendar) {
            HierarchicalFocusCoordinator(requiresFocus = { true }) {
                WearMiniCalendar(
                    viewingMonth = viewingMonth,
                    selectedDate = selectedDate,
                    eventDays = eventDays,
                    onSelectDate = { pickedDate ->
                        vm.selectDaysMatterDate(pickedDate)
                        showCalendar = false
                    },
                    onPreviousMonth = { vm.previousCalendarMonth() },
                    onNextMonth = { vm.nextCalendarMonth() },
                    onResetToday = {
                        vm.resetDaysMatterDateToToday()
                        showCalendar = false
                    },
                    onDismiss = { showCalendar = false }
                )
            }
        }
    }
}

@Composable
internal fun FavoriteAnniversaryDialog(
    alert: FavoriteAlertInfo,
    onGoToDaysMatter: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val biasSummary = remember(alert) { alert.summary(isBias = true) }
    val favoriteSummary = remember(alert) { alert.summary(isBias = false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
    ) {
        WearList {
            item(key = "alert-title") {
                ListHeader {
                    Text(
                        text = if (biasSummary.isNotEmpty()) "♥ 本命纪念日" else "🎂 今日特别纪念",
                        color = if (biasSummary.isNotEmpty()) ThemeColor.PINK.primary else Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            if (biasSummary.isNotEmpty()) {
                item(key = "alert-bias") {
                    KPopCard(modifier = Modifier.fillMaxWidth(), backgroundColor = ThemeColor.PINK.primaryContainer) {
                        Text(biasSummary, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
                            color = ThemeColor.PINK.onPrimaryContainer, textAlign = TextAlign.Center)
                    }
                }
            }
            if (favoriteSummary.isNotEmpty()) {
                item(key = "alert-summary") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        Text(favoriteSummary, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
                            color = Color.White, textAlign = TextAlign.Center)
                    }
                }
            }
            item(key = "alert-confirm") {
                NavButton("去看看", secondary = "查看今日纪念日", onClick = onGoToDaysMatter)
            }
            item(key = "alert-dismiss") {
                NavButton("知道了", onClick = onDismiss)
            }
        }
    }
}


@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    groupType: String?,
    onThemeColorChange: (ThemeColor) -> Unit,
    close: () -> Unit,
    openAbout: () -> Unit,
    openDatabaseManagement: () -> Unit,
    openSiSettings: () -> Unit
) {
    val context = LocalContext.current
    WearList {
        item(key = "set-header") {
            ListHeader { Text("设置", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "set-display-header") {
            ListHeader { Text("显示设置", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-dpi") {
            NavButton("DPI：${prefs.scale}") {
                prefs.persistScale(when (prefs.scale) {
                    "小" -> "标准"
                    "标准" -> "大"
                    else -> "小"
                })
            }
        }
        item(key = "set-round") {
            NavButton(if (prefs.roundMode) "圆屏模式" else "方屏模式") {
                prefs.persistRoundMode(!prefs.roundMode)
            }
        }
        item(key = "set-theme") {
            NavButton("主题颜色：${prefs.themeColor.label}") {
                val next = ThemeColor.entries[(prefs.themeColor.ordinal + 1) % ThemeColor.entries.size]
                onThemeColorChange(next)
            }
        }
        homeSettings(prefs)
        item(key = "set-filter-header") {
            ListHeader { Text("内容筛选", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-filter") {
            NavButton(when (groupType) { "GIRL" -> "仅女团"; "BOY" -> "仅男团"; else -> "全部" }) {
                prefs.persistFilter(when (groupType) {
                    null -> "仅女团"
                    "GIRL" -> "仅男团"
                    else -> "全部"
                })
            }
        }
        item(key = "set-filter-note") {
            Text("按所属团体筛选，仅看男团或女团时隐藏混团及无团艺人", style = MaterialTheme.typography.bodySmall)
        }
        item(key = "set-generation") {
            NavButton(
                if (prefs.generationInternational) "世代划分：国际（五代）" else "世代划分：中国粉圈（六代）"
            ) {
                prefs.persistGenerationStandard(if (prefs.generationInternational) "CN" else "INTL")
            }
        }
        item(key = "set-interaction-header") {
            ListHeader { Text("交互设置", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-anim") {
            SwitchButton(
                checked = prefs.animations,
                onCheckedChange = { next ->
                    AppHaptics.toggle(context, next, prefs.hapticIntensity, prefs.hapticEnabled)
                    prefs.persistAnimations(next)
                },
                label = { Text("启用动画") }
            )
        }
        item(key = "set-rotary") {
            SwitchButton(
                checked = prefs.rotaryEnabled,
                onCheckedChange = { next ->
                    AppHaptics.toggle(context, next, prefs.hapticIntensity, prefs.hapticEnabled)
                    prefs.persistRotaryEnabled(next)
                },
                label = { Text("旋转表冠滚动") }
            )
        }
        item(key = "set-haptic-toggle") {
            SwitchButton(
                checked = prefs.hapticEnabled,
                onCheckedChange = { next ->
                    if (next) {
                        AppHaptics.toggle(context, true, prefs.hapticIntensity, enabled = true)
                    }
                    prefs.persistHapticEnabled(next)
                },
                label = { Text("触觉反馈") }
            )
        }
        if (prefs.hapticEnabled) {
            item(key = "set-haptic-intensity") {
                NavButton("触觉强度：${prefs.hapticIntensity.displayName}") {
                    val next = when (prefs.hapticIntensity) {
                        HapticIntensity.LIGHT -> HapticIntensity.STANDARD
                        HapticIntensity.STANDARD -> HapticIntensity.STRONG
                        HapticIntensity.STRONG -> HapticIntensity.LIGHT
                    }
                    prefs.persistHapticIntensity(next)
                    AppHaptics.preview(context, next)
                }
            }
        }
        item(key = "set-si-header") {
            ListHeader { Text("SI", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-si-nav") {
            NavButton(
                stringResource(R.string.si_settings_title),
                stringResource(R.string.si_settings_subtitle),
                openSiSettings
            )
        }
        item(key = "set-db-header") {
            ListHeader { Text("数据库管理", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-db-nav") {
            NavButton("导入或导出数据库", "使用 kpop_data.json", openDatabaseManagement)
        }
        item(key = "set-about") {
            NavButton("关于 K-POP Library", "查看项目与许可信息", openAbout)
        }
    }
}

@Composable
internal fun LibraryStartupScreen(error: String?, retry: () -> Unit) {
    KPopTheme(getStoredThemeColor(LocalContext.current)) {
        AppScaffold {
            WearList {
                item {
                    if (error == null) WearLoadingIndicator("正在加载资料库")
                    else Text(error)
                }
                if (error != null) item { NavButton("重试", onClick = retry) }
            }
        }
    }
}

@Composable
fun DatabaseManagementScreen(vm: LibraryViewModel, close: () -> Unit) {
    val state by vm.databaseTransferState.collectAsStateWithLifecycle()
    DisposableEffect(vm) { onDispose { vm.cancelDatabaseTransfer() } }
    var expanded by remember(state) { mutableStateOf(false) }
    var removeConfirmed by remember(state) { mutableStateOf(false) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let(vm::exportDatabase)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(vm::inspectImport)
    }

    WearList {
        item(key = "database-title") {
            ListHeader { Text("数据库管理", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "database-export") {
            NavButton("导出数据库", "资料 JSON 不含收藏和本命") {
                exportLauncher.launch("kpop_data.json")
            }
        }
        item(key = "database-import") {
            NavButton("导入数据库", "选择并校验 JSON 文件") {
                importLauncher.launch(arrayOf("application/json", "text/json", "text/plain"))
            }
        }
        when (val current = state) {
            DatabaseTransferUiState.Idle -> Unit
            is DatabaseTransferUiState.Working -> {
                item(key = "database-working") {
                    WearLoadingIndicator(current.message)
                }
            }
            is DatabaseTransferUiState.ImportPreview -> {
                item(key = "database-preview") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "发现：\n" +
                                "${current.counts.companies} 个公司\n" +
                                "${current.counts.groups} 个团体\n" +
                                "${current.counts.artists} 个艺人\n" +
                                "${current.counts.tags} 个标签\n" +
                                "${current.counts.artistTags} 个标签关系",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }
                }
                val kept = current.decisions.count { it.action == FavoriteTransferAction.KEEP }
                val moved = current.decisions.count { it.action == FavoriteTransferAction.MOVE }
                val removed = current.decisions.size - kept - moved
                item(key = "database-favorite-impact") {
                    NavButton(if (expanded) "收起收藏明细" else "展开收藏明细",
                        "保留 ${kept}，迁移 ${moved}，待确认 ${removed}") { expanded = !expanded }
                }
                if (expanded) {
                    current.decisions.forEach { decision ->
                        item(key = "database-favorite-${decision.favorite.id}") {
                            val id = decision.favorite.targetId
                            val type = when (decision.favorite.targetType) {
                                "artist" -> "艺人"
                                "group" -> "团体"
                                "company" -> "公司"
                                else -> decision.favorite.targetType
                            }
                            val detail = when (decision.action) {
                                FavoriteTransferAction.KEEP -> "保留 #${id}"
                                FavoriteTransferAction.MOVE -> "#${id} → #${decision.newId}"
                                FavoriteTransferAction.REMOVE_ON_CONFIRMATION ->
                                    decision.reason.orEmpty() +
                                        (decision.sameIdName?.let { "，同 ID 新资料为 ${it}" } ?: "")
                            }
                            val mark = if (decision.favorite.isBias) "♥ 本命" else ""
                            Text("$mark$type · ${decision.oldName}：$detail")
                        }
                    }
                }
                if (removed > 0) {
                    val removedBiases = current.decisions.count {
                        it.action == FavoriteTransferAction.REMOVE_ON_CONFIRMATION && it.favorite.isBias
                    }
                    if (removedBiases > 0) {
                        item(key = "database-bias-warning") {
                            Text("将同时移除 ${removedBiases} 项本命", color = ThemeColor.PINK.primary)
                        }
                    }
                    item(key = "database-confirm-removal") {
                        SwitchButton(checked = removeConfirmed, onCheckedChange = { removeConfirmed = it },
                            label = { Text("同意移除 ${removed} 项收藏") })
                    }
                }
                item(key = "database-confirm") {
                    if (removed == 0 || removeConfirmed) {
                        NavButton(if (removed == 0) "确认应用" else "应用并移除 ${removed} 项收藏",
                            "替换资料数据") { vm.confirmImport(removeConfirmed) }
                    }
                }
                item(key = "database-cancel") {
                    if (current.bundled) NavButton("稍后") { vm.postponeBundledUpdate(); close() }
                    else NavButton("取消导入", onClick = vm::cancelDatabaseTransfer)
                }
            }
            is DatabaseTransferUiState.Success -> {
                item(key = "database-success") { Text(current.message, style = MaterialTheme.typography.bodyMedium) }
                item(key = "database-dismiss-success") {
                    NavButton("完成", onClick = vm::cancelDatabaseTransfer)
                }
            }
            is DatabaseTransferUiState.Failure -> {
                item(key = "database-failure") { Text(current.message, style = MaterialTheme.typography.bodyMedium) }
                item(key = "database-dismiss-failure") {
                    NavButton("返回", onClick = vm::cancelDatabaseTransfer)
                }
            }
        }
        item(key = "database-back") { NavButton("返回设置", onClick = close) }
    }
}

@Composable
fun AboutScreen(close: () -> Unit) {
    WearList {
        item(key = "about-title") {
            ListHeader { Text("关于", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "about-app") {
            KPopCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("K-POP Library", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Text("当前版本：${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("作者：Glorious Aster", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("开源许可：Apache 2.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item(key = "about-disclaimer") {
            KPopCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "本应用为非官方粉丝制作的 K-pop 资料库项目。所有艺人名称、团体名称、公司名称、商标及相关资料归其各自权利方所有。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item(key = "about-data-note") {
            KPopCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "资料说明：艺人资料与时间线整理自公开百科及粉丝 wiki，部分内容（如 MBTI、身高、体重等）可能随本人更新或活动变化。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item(key = "about-back") { NavButton("返回设置", onClick = close) }
    }
}
