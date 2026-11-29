package com.kpoplibrary.ui
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.HierarchicalFocusCoordinator
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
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
import com.kpoplibrary.data.RandomTarget
import com.kpoplibrary.ui.si.SiPairingScreen
import com.kpoplibrary.ui.si.SiSettingsScreen
import com.kpoplibrary.ui.si.SiSettingsViewModel
import com.kpoplibrary.ui.si.SiUsageScreen
import java.util.UUID
import kotlinx.coroutines.flow.flowOf

@Composable
fun LibraryApp(vm: LibraryViewModel) {
    val nav = rememberSwipeDismissableNavController()
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val density = LocalDensity.current
    val scale = when (prefs.scale) {
        "小" -> .9f
        "大" -> 1.1f
        else -> 1f
    }
    val daysMatterState by vm.daysMatterState.collectAsStateWithLifecycle()
    val favoriteAlert by vm.favoriteAlert.collectAsStateWithLifecycle()

    LaunchedEffect(daysMatterState, prefs.lastAnniversaryAlertDate) {
        vm.checkFavoriteAlertIfNeeded(prefs)
    }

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
                            composable("home") { HomePagerScreen(vm, prefs, nav) }
                            composable("tags") { TagLibraryScreen(vm, nav) }
                            composable("tag/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                TagDetailScreen(vm, it.arguments!!.getLong("id"), nav)
                            }
                            composable("search") { SearchScreen(vm, prefs) { nav.navigate(it) } }
                            composable("favorites") { FavoritesScreen(vm) { nav.navigate(it) } }
                            composable("days_matter") { DaysMatterScreen(vm, nav) }
                            composable("artist/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                ArtistScreen(vm, it.arguments!!.getLong("id"), nav)
                            }
                            composable("group/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                                GroupScreen(vm, it.arguments!!.getLong("id"), nav)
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
                                SettingsScreen(
                                    prefs = prefs,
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
                                    vm.dismissFavoriteAlert(prefs)
                                    nav.navigate("days_matter")
                                },
                                onDismiss = {
                                    vm.dismissFavoriteAlert(prefs)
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
private fun HomePagerScreen(vm: LibraryViewModel, prefs: AppPreferences, nav: NavHostController) {
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        HierarchicalFocusCoordinator(requiresFocus = { page == pagerState.currentPage }) {
            when (page) {
                0 -> TagLibraryScreen(vm, nav)
                1 -> HomeScreen(
                    vm,
                    prefs,
                    onSearch = { nav.navigate("search") },
                    onDaysMatter = { nav.navigate("days_matter") },
                    onFavorites = { nav.navigate("favorites") },
                    onSettings = { nav.navigate("settings") }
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
    var filter by mutableStateOf(store.getString("filter", "全部") ?: "全部")
        private set
    /** CN = 中国粉圈六代（默认）；INTL = 国际五代。 */
    var generationStandard by mutableStateOf(store.getString("generation_standard", "CN") ?: "CN")
        private set
    val generationInternational: Boolean get() = generationStandard == "INTL"
    var animations by mutableStateOf(store.getBoolean("animations", true))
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
    fun persistFilter(value: String) { filter = value; store.edit().putString("filter", value).apply() }
    fun persistGenerationStandard(value: String) {
        generationStandard = value
        store.edit().putString("generation_standard", value).apply()
    }
    fun persistAnimations(value: Boolean) { animations = value; store.edit().putBoolean("animations", value).apply() }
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
    content: ScalingLazyListScope.() -> Unit
) {
    val state = rememberScalingLazyListState()
    val focusRequester = remember { FocusRequester() }
    val rotaryEnabled = LocalRotaryEnabled.current
    val hapticEnabled = LocalHapticEnabled.current
    val themeColor = LocalThemeColor.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val rotaryBehavior = if (rotaryEnabled) {
        RotaryScrollableDefaults.behavior(
            scrollableState = state,
            hapticFeedbackEnabled = hapticEnabled,
        )
    } else {
        null
    }
    val rotaryModifier = remember(rotaryEnabled, rotaryBehavior, focusRequester) {
        if (rotaryEnabled && rotaryBehavior != null) {
            Modifier
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(rotaryBehavior, focusRequester)
        } else {
            Modifier
        }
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
                autoCentering = AutoCenteringParams(itemIndex = 0),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 20.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .then(rotaryModifier),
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
    onSettings: () -> Unit
) {
    val info by vm.databaseInfo.collectAsStateWithLifecycle()
    WearList {
        item(key = "home-header") {
            ListHeader {
                Text(
                    "K-POP Library",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
        item(key = "home-search") {
            NavButton("搜索", "团体、艺人或公司", onSearch)
        }
        item(key = "home-daysmatter") {
            NavButton("纪念日", "艺人生日与出道日", onDaysMatter)
        }
        item(key = "home-favorites") {
            NavButton("收藏夹", "查看已收藏内容", onFavorites)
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
            NavButton("设置", "显示、筛选与主题", onSettings)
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
    val companyFlow = remember(companyId) { vm.company(companyId) }
    val countsFlow = remember(companyId) { vm.companyCategoryCounts(companyId) }
    val company by companyFlow.collectAsStateWithLifecycle(null)
    val counts by countsFlow.collectAsStateWithLifecycle(null)
    WearList {
        item(key = "company-header") {
            ListHeader { Text(company?.name ?: "公司分类", style = MaterialTheme.typography.titleMedium) }
        }
        item(key = "company-boy") {
            BrowseCard("男团", "${counts?.boyGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/BOY")
            }
        }
        item(key = "company-girl") {
            BrowseCard("女团", "${counts?.girlGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/GIRL")
            }
        }
        item(key = "company-solo") {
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
    val visibleGroups = remember(results, prefs.filter) {
        results?.groups?.filter {
            prefs.filter == "全部" ||
                (prefs.filter == "仅女团" && it.type == GroupType.GIRL) ||
                (prefs.filter == "仅男团" && it.type == GroupType.BOY)
        }.orEmpty()
    }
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
private fun SearchIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        val radius = size.minDimension * 0.32f
        val centerOffset = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = tint,
            radius = radius,
            center = centerOffset,
            style = Stroke(width = stroke)
        )
        val handleStart = Offset(
            centerOffset.x + radius * 0.707f,
            centerOffset.y + radius * 0.707f
        )
        val handleEnd = Offset(size.width * 0.88f, size.height * 0.88f)
        drawLine(
            color = tint,
            start = handleStart,
            end = handleEnd,
            strokeWidth = stroke
        )
    }
}

@Composable
private fun ClearIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        val pad = size.minDimension * 0.22f
        drawLine(
            color = tint,
            start = Offset(pad, pad),
            end = Offset(size.width - pad, size.height - pad),
            strokeWidth = stroke
        )
        drawLine(
            color = tint,
            start = Offset(size.width - pad, pad),
            end = Offset(pad, size.height - pad),
            strokeWidth = stroke
        )
    }
}

@Composable
private fun SearchField(
    vm: LibraryViewModel,
    prefs: AppPreferences,
    onSearchSubmitted: (String) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf(vm.query.value) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(vm.query.value) {
        if (query != vm.query.value) {
            query = vm.query.value
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF242424))
            .border(
                width = 0.8.dp,
                brush = Brush.horizontalGradient(
                    listOf(
                        LocalThemeColor.current.primary.copy(alpha = 0.6f),
                        Color(0xFF444444)
                    )
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                focus.requestFocus()
                keyboard?.show()
            }
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchIcon(
                tint = LocalThemeColor.current.primary.copy(alpha = 0.9f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = {
                    query = it
                    vm.query.value = it
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        if (query.isNotBlank()) {
                            prefs.addSearchHistory(query)
                            onSearchSubmitted(query)
                        }
                    }
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White)
            ) { inner ->
                if (query.isBlank()) {
                    Text(
                        text = "输入艺人/团体/公司",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.45f)
                    )
                } else {
                    inner()
                }
            }
            if (query.isNotEmpty()) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF383838))
                        .clickable {
                            query = ""
                            vm.query.value = ""
                        },
                    contentAlignment = Alignment.Center
                ) {
                    ClearIcon(
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val artistFlow = remember(id) { vm.artist(id) }
    val item by artistFlow.collectAsStateWithLifecycle(null)
    val tags by remember(id) { vm.artistTags(id) }.collectAsStateWithLifecycle(emptyList())
    val aliases by remember(id) { vm.artistAliases(id) }.collectAsStateWithLifecycle(emptyList())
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
                artist.nationality?.let { DetailField("国籍", it) },
                DetailField("生日", artist.birthday),
                DetailField("出道", artist.debutDate),
                formatArtistStatus(artist)?.let { DetailField("状态", it, block = true) },
                artist.mbti?.let { DetailField("MBTI", it) },
                artist.emoji?.let { DetailField("代表 Emoji", it) },
                artist.position?.let { DetailField("定位", it) },
                artist.favoriteFood?.let { DetailField("喜欢的食物", it) },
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
    val images = remember(id) { vm.artistImages(id) }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "artist") },
        item?.name ?: "艺人",
        fields,
        links,
        nav,
        images,
        tagItems,
        loading = item == null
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
    val fields = remember(item) {
        item?.let { group ->
            listOfNotNull(
                DetailField("韩文名", group.koreanName),
                DetailField("出道", group.debutDate),
                DetailField("世代", formatGenerationDual(group.generation, group.generationIntl)),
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
    val images = remember(id) { vm.groupImages(id) }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "group") },
        item?.name ?: "团体",
        fields,
        links,
        nav,
        images,
        loading = item == null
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
) {
    val context = LocalContext.current
    val animationsEnabled = LocalAnimationsEnabled.current
    val favoriteFlow = remember(target.id, target.type) { vm.isFavorite(target.id, target.type) }
    val isFavorite by favoriteFlow.collectAsStateWithLifecycle(false)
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
        item(key = "detail-fav-btn") {
            val hapticEnabled = LocalHapticEnabled.current
            val hapticIntensity = LocalHapticIntensity.current
            KPopCardButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val nextState = !isFavorite
                    if (nextState) {
                        AppHaptics.confirm(context, intensity = hapticIntensity, enabled = hapticEnabled)
                    } else {
                        AppHaptics.toggle(context, false, intensity = hapticIntensity, enabled = hapticEnabled)
                    }
                    vm.toggleFavorite(target.id, target.type, nextState)
                }
            ) {
                Text(
                    text = if (isFavorite) "★ 已收藏" else "☆ 收藏",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isFavorite) MaterialTheme.colorScheme.primary else Color.White
                )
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
    val artistFavorites = remember { vm.favorites("artist") }
    val groupFavorites = remember { vm.favorites("group") }
    val companyFavorites = remember { vm.favorites("company") }
    val artists by artistFavorites.collectAsStateWithLifecycle(emptyList())
    val groups by groupFavorites.collectAsStateWithLifecycle(emptyList())
    val companies by companyFavorites.collectAsStateWithLifecycle(emptyList())
    WearList {
        item(key = "fav-header") {
            ListHeader { Text("收藏夹", style = MaterialTheme.typography.titleMedium) }
        }
        if (artists.isNotEmpty()) {
            item(key = "fav-artists-header") { ListHeader { Text("收藏艺人", style = MaterialTheme.typography.titleSmall) } }
            items(
                count = artists.size,
                key = { index -> "favorite-artist-${artists[index].targetId}" }
            ) { index ->
                val artist = artists[index]
                NavButton(artist.targetName) { open("artist/${artist.targetId}") }
            }
        }
        if (groups.isNotEmpty()) {
            item(key = "fav-groups-header") { ListHeader { Text("收藏团体", style = MaterialTheme.typography.titleSmall) } }
            items(
                count = groups.size,
                key = { index -> "favorite-group-${groups[index].targetId}" }
            ) { index ->
                val group = groups[index]
                NavButton(group.targetName) { open("group/${group.targetId}") }
            }
        }
        if (companies.isNotEmpty()) {
            item(key = "fav-companies-header") { ListHeader { Text("收藏公司", style = MaterialTheme.typography.titleSmall) } }
            items(
                count = companies.size,
                key = { index -> "favorite-company-${companies[index].targetId}" }
            ) { index ->
                val company = companies[index]
                NavButton(company.targetName) { open("company/${company.targetId}") }
            }
        }
        if (artists.isEmpty() && groups.isEmpty() && companies.isEmpty()) {
            item(key = "fav-empty") { Text("还没有收藏内容", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
fun DaysMatterScreen(vm: LibraryViewModel, nav: NavHostController) {
    val state by vm.daysMatterState.collectAsStateWithLifecycle()
    val selectedDate by vm.selectedDaysMatterDate.collectAsStateWithLifecycle()
    val viewingMonth by vm.calendarViewingMonth.collectAsStateWithLifecycle()
    val eventDays by vm.monthEventDays.collectAsStateWithLifecycle()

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

            if (!state.isToday) {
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
                    val title = if (item.isFavorite) "⭐ ${item.name}" else item.name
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
                    val title = if (item.isFavorite) "⭐ ${item.name}" else item.name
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
private fun FavoriteAnniversaryDialog(
    alert: FavoriteAlertInfo,
    onGoToDaysMatter: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
    ) {
        WearList {
            item(key = "alert-title") {
                ListHeader {
                    Text(
                        text = "🎂 今日特别纪念",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            item(key = "alert-summary") {
                val summaryText = buildString {
                    if (alert.favoriteBirthdays.isNotEmpty()) {
                        val names = alert.favoriteBirthdays.joinToString("、") { it.name }
                        append("今天是您收藏的 ${names} 生日！")
                    }
                    if (alert.favoriteDebuts.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        val groupNames = alert.favoriteDebuts.joinToString("、") { it.name }
                        append("今天是您收藏的 ${groupNames} 出道纪念日！")
                    }
                }
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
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
        item(key = "set-filter-header") {
            ListHeader { Text("内容筛选", style = MaterialTheme.typography.titleSmall) }
        }
        item(key = "set-filter") {
            NavButton(prefs.filter) {
                prefs.persistFilter(when (prefs.filter) {
                    "全部" -> "仅女团"
                    "仅女团" -> "仅男团"
                    else -> "全部"
                })
            }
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
fun DatabaseManagementScreen(vm: LibraryViewModel, close: () -> Unit) {
    val state by vm.databaseTransferState.collectAsStateWithLifecycle()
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
            NavButton("导出数据库", "保存为 kpop_data.json") {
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
                item(key = "database-confirm") {
                    NavButton("确认应用", "替换资料数据", vm::confirmImport)
                }
                item(key = "database-cancel") {
                    NavButton("取消导入", onClick = vm::cancelDatabaseTransfer)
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
        item(key = "about-back") { NavButton("返回设置", onClick = close) }
    }
}
