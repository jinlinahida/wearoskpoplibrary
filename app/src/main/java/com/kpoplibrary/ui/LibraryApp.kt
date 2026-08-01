package com.kpoplibrary.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.datastore.preferences.core.emptyPreferences
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.kpoplibrary.BuildConfig
import com.kpoplibrary.data.GroupSearchItem
import com.kpoplibrary.data.GroupType
import com.kpoplibrary.data.RandomTarget
import androidx.wear.compose.material3.*
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
fun LibraryApp(vm: LibraryViewModel) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val themePreferences by context.themePreferences.collectAsStateWithLifecycle(initialValue = emptyPreferences())
    val themeColor = themePreferences.storedThemeColor()
    val themeScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val scale = when (prefs.scale) { "小" -> .9f; "大" -> 1.1f; else -> 1f }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale * scale),
        LocalRoundMode provides prefs.roundMode,
        LocalRotaryEnabled provides prefs.rotaryEnabled
    ) {
      KPopTheme(themeColor) {
        NavHost(
            navController = nav,
            startDestination = "home",
            enterTransition = { if (prefs.animations) fadeIn(tween(150)) else EnterTransition.None },
            exitTransition = { if (prefs.animations) fadeOut(tween(100)) else ExitTransition.None },
            popEnterTransition = { if (prefs.animations) fadeIn(tween(150)) else EnterTransition.None },
            popExitTransition = { if (prefs.animations) fadeOut(tween(100)) else ExitTransition.None }
        ) {
            composable("home") { HomePagerScreen(vm, prefs, nav) }
            composable("tags") { TagLibraryScreen(vm, nav) }
            composable("tag/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                TagDetailScreen(vm, it.arguments!!.getLong("id"), nav)
            }
            composable("search") { SearchScreen(vm, prefs) { nav.navigate(it) } }
            composable("favorites") { FavoritesScreen(vm) { nav.navigate(it) } }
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
            composable("generations") { GenerationSelectionScreen(nav) }
            composable(
                "generation/{value}",
                arguments = listOf(navArgument("value") { type = NavType.StringType })
            ) {
                GenerationGroupsScreen(vm, it.arguments!!.getString("value")!!, nav)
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
                    themeColor = themeColor,
                    onThemeColorChange = { selected ->
                        themeScope.launch { context.saveThemeColor(selected) }
                    },
                    close = { nav.popBackStack() },
                    openAbout = { nav.navigate("about") },
                    openDatabaseManagement = { nav.navigate("database_management") }
                )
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
    }
}

@Composable
private fun HomePagerScreen(vm: LibraryViewModel, prefs: AppPreferences, nav: NavHostController) {
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
    val browseActive by remember {
        derivedStateOf {
            pagerState.currentPage == 2 || pagerState.currentPageOffsetFraction > 0.1f
        }
    }
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        when (page) {
            0 -> TagLibraryScreen(vm, nav)
            1 -> HomeScreen(
                vm,
                prefs,
                onSearch = { nav.navigate("search") },
                onFavorites = { nav.navigate("favorites") },
                onSettings = { nav.navigate("settings") }
            )
            else -> if (browseActive) {
                BrowseCompaniesScreen(
                    vm = vm,
                    openCompany = { nav.navigate("browse_company/$it") },
                    openGenerations = { nav.navigate("generations") },
                    openRandom = { nav.navigate("random") }
                )
            } else {
                Text("K-POP 浏览", modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@Stable
class AppPreferences(context: Context) {
    private val store = context.getSharedPreferences("display_settings", Context.MODE_PRIVATE)
    var scale by mutableStateOf(store.getString("scale", "标准") ?: "标准")
        private set
    var roundMode by mutableStateOf(store.getBoolean("round", true))
        private set
    var filter by mutableStateOf(store.getString("filter", "全部") ?: "全部")
        private set
    var animations by mutableStateOf(store.getBoolean("animations", true))
        private set
    var rotaryEnabled by mutableStateOf(store.getBoolean("rotary", true))
        private set
    fun persistScale(value: String) { scale = value; store.edit().putString("scale", value).apply() }
    fun persistRoundMode(value: Boolean) { roundMode = value; store.edit().putBoolean("round", value).apply() }
    fun persistFilter(value: String) { filter = value; store.edit().putString("filter", value).apply() }
    fun persistAnimations(value: Boolean) { animations = value; store.edit().putBoolean("animations", value).apply() }
    fun persistRotaryEnabled(value: Boolean) { rotaryEnabled = value; store.edit().putBoolean("rotary", value).apply() }
}

private val LocalRoundMode = staticCompositionLocalOf { true }
private val LocalRotaryEnabled = staticCompositionLocalOf { true }

@Composable
private fun WearList(content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val rotaryBehavior = RotaryScrollableDefaults.behavior(state)
    val rotaryModifier = if (LocalRotaryEnabled.current) {
        Modifier
            .requestFocusOnHierarchyActive()
            .rotaryScrollable(rotaryBehavior, focusRequester)
    } else {
        Modifier
    }
    ScreenScaffold(
        scrollState = state,
        timeText = { TimeText() },
        scrollIndicator = { ScrollIndicator(state) }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val edgePadding = maxOf(12.dp, maxWidth * if (LocalRoundMode.current) 0.09f else 0.05f)
            LazyColumn(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .widthIn(max = 280.dp)
                    .padding(horizontal = edgePadding)
                    .then(rotaryModifier),
                state = state,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content
            )
        }
    }
}

@Composable
private fun HomeColumn(content: @Composable () -> Unit) {
    val state = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    val rotaryBehavior = RotaryScrollableDefaults.behavior(state)
    val rotaryModifier = if (LocalRotaryEnabled.current) {
        Modifier
            .requestFocusOnHierarchyActive()
            .rotaryScrollable(rotaryBehavior, focusRequester)
    } else {
        Modifier
    }
    ScreenScaffold(
        scrollState = state,
        timeText = { TimeText() },
        scrollIndicator = { ScrollIndicator(state) }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            val edgePadding = maxOf(12.dp, maxWidth * if (LocalRoundMode.current) 0.09f else 0.05f)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .widthIn(max = 280.dp)
                    .then(rotaryModifier)
                    .verticalScroll(state)
                    .padding(horizontal = edgePadding),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                content()
            }
        }
    }
}

@Composable
fun HomeScreen(vm: LibraryViewModel, prefs: AppPreferences, onSearch: () -> Unit, onFavorites: () -> Unit, onSettings: () -> Unit) {
    val info by vm.databaseInfo.collectAsStateWithLifecycle()
    HomeColumn {
        Text(
            "K-POP Library",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge
        )
        NavButton("搜索团体、艺人或公司", "离线数据库", onSearch)
        Text(
            "K-POP 数据更新至：${info?.lastUpdateDate ?: "读取中…"}",
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                .padding(10.dp)
        )
        NavButton("收藏夹", "查看已收藏的艺人、团体和公司", onFavorites)
        NavButton("设置", "显示、筛选与动画", onSettings)
    }
}

@Composable
private fun BrowseCard(title: String, subtitle: String, onClick: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        label = { Text(title) },
        secondaryLabel = { Text(subtitle) }
    )
}

@Composable
fun BrowseCompaniesScreen(
    vm: LibraryViewModel,
    openCompany: (Long) -> Unit,
    openGenerations: () -> Unit,
    openRandom: () -> Unit
) {
    val companies = vm.pagedCompanies.collectAsLazyPagingItems()
    WearList {
        item { Text("K-POP 浏览", style = MaterialTheme.typography.titleLarge) }
        item(key = "browse-generations") {
            NavButton("按世代浏览", "第 1 代至第 6 代", openGenerations)
        }
        item(key = "browse-random") {
            NavButton("随机发现", "团体 · 艺人 · 公司", openRandom)
        }
        item { Text("公司", style = MaterialTheme.typography.titleMedium) }
        items(
            count = companies.itemCount,
            key = companies.itemKey { it.id },
            contentType = companies.itemContentType { "company" }
        ) { index ->
            companies[index]?.let { company ->
                BrowseCard(company.name, "旗下团体 ${company.groupCount} 个") { openCompany(company.id) }
            }
        }
        when (companies.loadState.refresh) {
            is LoadState.Loading -> item { Text("正在加载公司…") }
            is LoadState.Error -> item { NavButton("加载失败，点击重试") { companies.retry() } }
            else -> if (companies.itemCount == 0) item { Text("暂无公司数据") }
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
        item { Text(company?.name ?: "公司分类", style = MaterialTheme.typography.titleLarge) }
        item {
            BrowseCard("男团", "${counts?.boyGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/BOY")
            }
        }
        item {
            BrowseCard("女团", "${counts?.girlGroupCount ?: 0} 个团体") {
                nav.navigate("browse_category/$companyId/GIRL")
            }
        }
        item {
            BrowseCard("Solo 艺人", "${counts?.soloCount ?: 0} 位艺人") {
                nav.navigate("browse_category/$companyId/SOLO")
            }
        }
        item { NavButton("公司详情", "介绍与旗下团体") { nav.navigate("company/$companyId") } }
    }
}

@Composable
fun BrowseCategoryScreen(vm: LibraryViewModel, companyId: Long, type: String, nav: NavHostController) {
    val isSolo = type == "SOLO"
    if (isSolo) {
        val flow = remember(companyId) { vm.pagedSoloArtists(companyId) }
        val artists = flow.collectAsLazyPagingItems()
        WearList {
            item { Text("Solo 艺人", style = MaterialTheme.typography.titleLarge) }
            items(
                count = artists.itemCount,
                key = artists.itemKey { it.id },
                contentType = artists.itemContentType { "artist" }
            ) { index ->
                artists[index]?.let { artist ->
                    BrowseCard(artist.name, "Solo 艺人") { nav.navigate("artist/${artist.id}") }
                }
            }
            PagingStatus(artists.loadState.refresh, artists.itemCount, "暂无 Solo 艺人") { artists.retry() }
        }
    } else {
        val flow = remember(companyId, type) { vm.pagedGroups(companyId, type) }
        val groups = flow.collectAsLazyPagingItems()
        WearList {
            item { Text(if (type == "BOY") "男团" else "女团", style = MaterialTheme.typography.titleLarge) }
            items(
                count = groups.itemCount,
                key = groups.itemKey { it.id },
                contentType = groups.itemContentType { "group" }
            ) { index ->
                groups[index]?.let { group ->
                    val year = group.debutDate.take(4).ifBlank { "未知" }
                    BrowseCard(group.name, "出道 $year · ${group.memberCount} 位成员") {
                        nav.navigate("group/${group.id}")
                    }
                }
            }
            PagingStatus(groups.loadState.refresh, groups.itemCount, "暂无团体") { groups.retry() }
        }
    }
}

@Composable
fun GenerationSelectionScreen(nav: NavHostController) {
    WearList {
        item { Text("K-pop 世代", style = MaterialTheme.typography.titleLarge) }
        (1..6).forEach { generation ->
            item(key = "generation-$generation") {
                NavButton("第 $generation 代", "查看该世代团体") {
                    nav.navigate("generation/$generation")
                }
            }
        }
    }
}

@Composable
fun GenerationGroupsScreen(vm: LibraryViewModel, generation: String, nav: NavHostController) {
    val groupsFlow = remember(generation) { vm.groupsByGeneration(generation) }
    val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
    val boyGroups = remember(groups) { groups.filter { it.type == GroupType.BOY } }
    val girlGroups = remember(groups) { groups.filter { it.type == GroupType.GIRL } }
    val mixedGroups = remember(groups) { groups.filter { it.type == GroupType.MIXED } }
    WearList {
        item { Text("第 $generation 代", style = MaterialTheme.typography.titleLarge) }
        generationSection("女团", generation, girlGroups, nav)
        generationSection("男团", generation, boyGroups, nav)
        generationSection("混合团体", generation, mixedGroups, nav)
        if (groups.isEmpty()) item { Text("该世代暂无团体") }
    }
}

private fun LazyListScope.generationSection(
    title: String,
    generation: String,
    groups: List<GroupSearchItem>,
    nav: NavHostController
) {
    if (groups.isEmpty()) return
    item(key = "generation-section-$title") {
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
    groups.forEach { group ->
        item(key = "generation-group-${group.id}") {
            BrowseCard(group.name, "第 $generation 代 · $title") {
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
                lines = listOf(
                    "所属公司：${company?.name.orEmpty()}",
                    "出道日期：${current.item.debutDate}",
                    "世代：第 ${current.item.generation} 代",
                    "代表作：${current.item.representativeWorks}",
                    current.item.description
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
                lines = listOf(
                    "生日：${current.item.birthday}",
                    "所属团体：${group?.name ?: "Solo"}",
                    "所属公司：${company?.name.orEmpty()}",
                    "出道日期：${current.item.debutDate}",
                    "代表作：${current.item.representativeWorks}",
                    current.item.description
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
                lines = listOf(
                    current.item.description,
                    "旗下团体：${groups.joinToString { it.name }.ifBlank { "暂无" }}"
                ),
                open = { nav.navigate("company/${current.item.id}") },
                reroll = vm::discoverRandom
            )
        }
        null -> WearList {
            item { Text("随机发现", style = MaterialTheme.typography.titleLarge) }
            item { Text(if (loading) "正在发现…" else error?.let { "发现失败：$it" } ?: "暂无可用数据") }
            if (!loading) item { NavButton("再试一次", onClick = vm::discoverRandom) }
        }
    }
}

@Composable
private fun RandomPreview(
    kind: String,
    name: String,
    subtitle: String,
    lines: List<String>,
    open: () -> Unit,
    reroll: () -> Unit
) {
    val visibleLines = remember(lines) { lines.filter(String::isNotBlank) }
    WearList {
        item { Text("随机发现 · $kind", style = MaterialTheme.typography.titleLarge) }
        item(key = "random-result") { BrowseCard(name, subtitle.ifBlank { kind }, open) }
        itemsIndexed(
            items = visibleLines,
            key = { index, line -> "random-line-$index-${line.hashCode()}" }
        ) { _, line ->
            Text(line)
        }
        item(key = "random-again") { NavButton("换一个", "重新随机发现", reroll) }
    }
}

private fun LazyListScope.PagingStatus(
    state: LoadState,
    itemCount: Int,
    emptyText: String,
    retry: () -> Unit
) {
    when (state) {
        is LoadState.Loading -> item { Text("正在加载…") }
        is LoadState.Error -> item { NavButton("加载失败，点击重试", onClick = retry) }
        else -> if (itemCount == 0) item { Text(emptyText) }
    }
}

@Composable
private fun NavButton(label: String, secondary: String? = null, onClick: () -> Unit) {
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        label = { Text(label) },
        secondaryLabel = secondary?.let { { Text(it) } }
    )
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
        item(key = "search-field") { SearchField(vm) }
        if (results == null) {
            item(key = "search-prompt") { Text("请输入搜索内容") }
        } else {
            item(key = "search-artists-title") { Text("艺人", style = MaterialTheme.typography.titleMedium) }
            items(results!!.artists, key = { "search-artist-${it.id}" }) { artist ->
                NavButton(artist.name, "艺人") { open("artist/${artist.id}") }
            }
            item(key = "search-groups-title") { Text("团体", style = MaterialTheme.typography.titleMedium) }
            items(visibleGroups, key = { "search-group-${it.id}" }) { group ->
                NavButton(group.name, group.type.name) { open("group/${group.id}") }
            }
            item(key = "search-companies-title") { Text("公司", style = MaterialTheme.typography.titleMedium) }
            items(results!!.companies, key = { "search-company-${it.id}" }) { company ->
                NavButton(company.name) { open("company/${company.id}") }
            }
        }
    }
}

@Composable
private fun SearchField(vm: LibraryViewModel) {
    var query by rememberSaveable { mutableStateOf(vm.query.value) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .clickable { focus.requestFocus(); keyboard?.show() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        BasicTextField(
            value = query,
            onValueChange = {
                query = it
                vm.query.value = it
            },
            modifier = Modifier.focusRequester(focus),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
        ) { inner -> if (query.isBlank()) Text("输入关键词") else inner() }
    }
}

@Composable
fun ArtistScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val artistFlow = remember(id) { vm.artist(id) }
    val item by artistFlow.collectAsStateWithLifecycle(null)
    val tags by remember(id) { vm.artistTags(id) }.collectAsStateWithLifecycle(emptyList())
    val lines = remember(item, tags) {
        buildList {
            item?.chineseName?.let { add("中文名：$it") }
            add("韩文名：${item?.koreanName.orEmpty()}")
            item?.nationality?.let { add("国籍：$it") }
            add("生日：${item?.birthday.orEmpty()}")
            add("出道：${item?.debutDate.orEmpty()}")
            item?.mbti?.let { add("MBTI：$it") }
            item?.emoji?.let { add("代表 Emoji：$it") }
            item?.position?.let { add("定位：$it") }
            item?.favoriteFood?.let { add("喜欢的食物：$it") }
            item?.favoriteColor?.let { add("喜欢的颜色：$it") }
            item?.animalSymbol?.let { add("动物塑：$it") }
            add("代表作品：${item?.representativeWorks.orEmpty()}")
            item?.funFacts?.let { add("趣闻：$it") }
            add(item?.description.orEmpty())
            tags.forEach { add("标签：${formatTag(it.emoji, it.name)}") }
        }
    }
    val links = remember(item?.groupId, item?.companyId) {
        listOfNotNull(
            item?.groupId?.let { DetailLink("所属团体", "group/$it", "查看团体详情") },
            item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }
        )
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "artist") },
        item?.name ?: "艺人",
        lines,
        links,
        nav
    )
}

private fun formatTag(emoji: String?, name: String): String =
    if (emoji.isNullOrBlank()) "#$name" else "$emoji $name"

@Composable
fun TagLibraryScreen(vm: LibraryViewModel, nav: NavHostController) {
    val tags by remember { vm.tags() }.collectAsStateWithLifecycle(emptyList())
    WearList {
        item { Text("标签探索库", style = MaterialTheme.typography.titleLarge) }
        if (tags.isEmpty()) {
            item(key = "tags-empty") { Text("暂无标签数据") }
        } else {
            items(
                count = (tags.size + 1) / 2,
                key = { row -> "tag-row-${tags[row * 2].id}" }
            ) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (row % 2 == 0) 0.dp else 12.dp),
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
    Button(
        modifier = Modifier.weight(1f),
        onClick = onClick,
        label = { Text(if (emoji.isNullOrBlank()) "#$name" else "$emoji $name", textAlign = TextAlign.Center) }
    )
}

@Composable
fun TagDetailScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val tag by remember(id) { vm.tag(id) }.collectAsStateWithLifecycle(null)
    val artists by remember(id) { vm.artistsByTag(id) }.collectAsStateWithLifecycle(emptyList())
    WearList {
        item { Text(tag?.let { formatTag(it.emoji, it.name) } ?: "标签", style = MaterialTheme.typography.titleLarge) }
        if (artists.isEmpty()) {
            item { Text("暂无艺人") }
        } else {
            items(artists, key = { "tag-artist-${it.id}" }) { artist ->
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
    val lines = remember(item) {
        listOf(
            "韩文名：${item?.koreanName.orEmpty()}",
            "出道：${item?.debutDate.orEmpty()}",
            "世代：${item?.generation.orEmpty()}",
            "代表作品：${item?.representativeWorks.orEmpty()}",
            item?.description.orEmpty()
        )
    }
    val links = remember(item?.companyId, item?.name, members) {
        listOfNotNull(
            item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }
        ) + members.map {
            DetailLink(it.name, "artist/${it.id}", "所属团体：${item?.name.orEmpty()}")
        }
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "group") },
        item?.name ?: "团体",
        lines,
        links,
        nav
    )
}

@Composable
fun CompanyScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val companyFlow = remember(id) { vm.company(id) }
    val groupsFlow = remember(id) { vm.companyGroups(id) }
    val item by companyFlow.collectAsStateWithLifecycle(null)
    val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
    val lines = remember(item?.description) { listOf(item?.description.orEmpty()) }
    val links = remember(groups) {
        groups.map { DetailLink(it.name, "group/${it.id}", "旗下团体") }
    }
    DetailList(
        vm,
        remember(id) { FavoriteTarget(id, "company") },
        item?.name ?: "公司",
        lines,
        links,
        nav
    )
}

@Immutable
private data class FavoriteTarget(val id: Long, val type: String)

@Immutable
private data class DetailLink(val label: String, val route: String, val subtitle: String)

@Composable
private fun DetailList(vm: LibraryViewModel, target: FavoriteTarget, title: String, lines: List<String>, links: List<DetailLink>, nav: NavHostController) {
    val favoriteFlow = remember(target.id, target.type) { vm.isFavorite(target.id, target.type) }
    val isFavorite by favoriteFlow.collectAsStateWithLifecycle(false)
    val visibleLines = remember(lines) { lines.filter(String::isNotBlank) }
    WearList {
        item { Text(title, style = MaterialTheme.typography.titleLarge) }
        item {
            NavButton(if (isFavorite) "★ 已收藏" else "☆ 收藏") {
                vm.toggleFavorite(target.id, target.type, !isFavorite)
            }
        }
        itemsIndexed(
            items = visibleLines,
            key = { index, line -> "detail-line-$index-${line.hashCode()}" }
        ) { _, line ->
            Text(line)
        }
        items(links, key = DetailLink::route) { link ->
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
        item { Text("收藏夹", style = MaterialTheme.typography.titleLarge) }
        item { Text("收藏艺人", style = MaterialTheme.typography.titleMedium) }
        items(artists, key = { "favorite-artist-${it.targetId}" }) {
            NavButton(it.targetName) { open("artist/${it.targetId}") }
        }
        item { Text("收藏团体", style = MaterialTheme.typography.titleMedium) }
        items(groups, key = { "favorite-group-${it.targetId}" }) {
            NavButton(it.targetName) { open("group/${it.targetId}") }
        }
        item { Text("收藏公司", style = MaterialTheme.typography.titleMedium) }
        items(companies, key = { "favorite-company-${it.targetId}" }) {
            NavButton(it.targetName) { open("company/${it.targetId}") }
        }
        if (artists.isEmpty() && groups.isEmpty() && companies.isEmpty()) {
            item { Text("还没有收藏内容") }
        }
    }
}

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    themeColor: ThemeColor,
    onThemeColorChange: (ThemeColor) -> Unit,
    close: () -> Unit,
    openAbout: () -> Unit,
    openDatabaseManagement: () -> Unit
) {
    WearList {
        item { Text("设置", style = MaterialTheme.typography.titleLarge) }
        item { Text("显示设置", style = MaterialTheme.typography.titleMedium) }
        item { NavButton("DPI：${prefs.scale}") { prefs.persistScale(when (prefs.scale) { "小" -> "标准"; "标准" -> "大"; else -> "小" }) } }
        item { NavButton(if (prefs.roundMode) "圆屏模式" else "方屏模式") { prefs.persistRoundMode(!prefs.roundMode) } }
        item {
            NavButton("主题颜色：${themeColor.label}") {
                val next = ThemeColor.entries[(themeColor.ordinal + 1) % ThemeColor.entries.size]
                onThemeColorChange(next)
            }
        }
        item { Text("内容筛选", style = MaterialTheme.typography.titleMedium) }
        item { NavButton(prefs.filter) { prefs.persistFilter(when (prefs.filter) { "全部" -> "仅女团"; "仅女团" -> "仅男团"; else -> "全部" }) } }
        item { SwitchButton(checked = prefs.animations, onCheckedChange = { prefs.persistAnimations(it) }, label = { Text("启用动画") }) }
        item {
            SwitchButton(
                checked = prefs.rotaryEnabled,
                onCheckedChange = prefs::persistRotaryEnabled,
                label = { Text("旋转表冠滚动") }
            )
        }
        item { Text("数据库管理", style = MaterialTheme.typography.titleMedium) }
        item { NavButton("导入或导出数据库", "使用 kpop_data.json", openDatabaseManagement) }
        item { NavButton("关于 K-POP Library", "查看项目、作者与许可信息", openAbout) }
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
            Text("数据库管理", style = MaterialTheme.typography.titleLarge)
        }
        item(key = "database-export") {
            NavButton("导出数据库", "保存为 kpop_data.json") {
                exportLauncher.launch("kpop_data.json")
            }
        }
        item(key = "database-import") {
            NavButton("导入数据库", "选择并严格校验 JSON 文件") {
                importLauncher.launch(arrayOf("application/json", "text/json", "text/plain"))
            }
        }
        when (val current = state) {
            DatabaseTransferUiState.Idle -> Unit
            is DatabaseTransferUiState.Working -> {
                item(key = "database-working") { Text(current.message) }
            }
            is DatabaseTransferUiState.ImportPreview -> {
                item(key = "database-preview") {
                    Text(
                        "发现：\n" +
                            "${current.counts.companies} 个公司\n" +
                            "${current.counts.groups} 个团体\n" +
                            "${current.counts.artists} 个艺人\n" +
                            "${current.counts.tags} 个标签\n" +
                            "${current.counts.artistTags} 个标签关系"
                    )
                }
                item(key = "database-confirm") {
                    NavButton("确认应用", "通过 Room 事务替换资料数据", vm::confirmImport)
                }
                item(key = "database-cancel") {
                    NavButton("取消导入", onClick = vm::cancelDatabaseTransfer)
                }
            }
            is DatabaseTransferUiState.Success -> {
                item(key = "database-success") { Text(current.message) }
                item(key = "database-dismiss-success") {
                    NavButton("完成", onClick = vm::cancelDatabaseTransfer)
                }
            }
            is DatabaseTransferUiState.Failure -> {
                item(key = "database-failure") { Text(current.message) }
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
        item { Text("关于", style = MaterialTheme.typography.titleLarge) }
        item { Text("K-POP Library", style = MaterialTheme.typography.titleMedium) }
        item { Text("项目地址：https://github.com/jinlinahida/wearoskpoplibrary") }
        item { Text("当前版本：${BuildConfig.VERSION_NAME}") }
        item { Text("作者：Glorious Aster") }
        item { Text("开源许可证：Apache License 2.0") }
        item { Text("Copyright © 2026 Glorious Aster. All for hearts2hearts.") }
        item { Text("本应用为非官方粉丝制作的 K-pop 资料库项目。") }
        item { Text("所有艺人名称、团体名称、公司名称、商标及相关资料归其各自权利方所有。") }
        item { Text("本项目与任何娱乐公司、艺人或官方组织没有隶属或合作关系。") }
        item { Text("This application is an unofficial fan-made K-pop database project.") }
        item { Text("All artist names, group names, company names, trademarks, and related information belong to their respective owners.") }
        item { Text("This project is not affiliated with or endorsed by any entertainment company or artist.") }
        item { NavButton("返回设置", onClick = close) }
    }
}
