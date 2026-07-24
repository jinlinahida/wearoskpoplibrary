package com.kpoplibrary.ui

import android.content.Context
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.wear.compose.material3.*

@Composable
fun LibraryApp(vm: LibraryViewModel) {
    val nav = rememberNavController()
    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val density = LocalDensity.current
    val scale = when (prefs.scale) { "小" -> .9f; "大" -> 1.1f; else -> 1f }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale * scale),
        LocalRoundMode provides prefs.roundMode
    ) {
      MaterialTheme {
        NavHost(
            navController = nav,
            startDestination = "home",
            enterTransition = { if (prefs.animations) fadeIn(tween(150)) else EnterTransition.None },
            exitTransition = { if (prefs.animations) fadeOut(tween(100)) else ExitTransition.None },
            popEnterTransition = { if (prefs.animations) fadeIn(tween(150)) else EnterTransition.None },
            popExitTransition = { if (prefs.animations) fadeOut(tween(100)) else ExitTransition.None }
        ) {
            composable("home") { HomePagerScreen(vm, prefs, nav) }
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
            composable(
                "browse_category/{companyId}/{type}",
                arguments = listOf(
                    navArgument("companyId") { type = NavType.LongType },
                    navArgument("type") { type = NavType.StringType }
                )
            ) {
                BrowseCategoryScreen(vm, it.arguments!!.getLong("companyId"), it.arguments!!.getString("type")!!, nav)
            }
            composable("settings") { SettingsScreen(prefs) { nav.popBackStack() } }
        }
      }
    }
}

@Composable
private fun HomePagerScreen(vm: LibraryViewModel, prefs: AppPreferences, nav: NavHostController) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val browseActive by remember {
        derivedStateOf {
            pagerState.currentPage == 1 || pagerState.currentPageOffsetFraction > 0.1f
        }
    }
    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
        when (page) {
            0 -> HomeScreen(
                vm,
                prefs,
                onSearch = { nav.navigate("search") },
                onFavorites = { nav.navigate("favorites") },
                onSettings = { nav.navigate("settings") }
            )
            else -> if (browseActive) {
                BrowseCompaniesScreen(vm) { nav.navigate("browse_company/$it") }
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
    fun persistScale(value: String) { scale = value; store.edit().putString("scale", value).apply() }
    fun persistRoundMode(value: Boolean) { roundMode = value; store.edit().putBoolean("round", value).apply() }
    fun persistFilter(value: String) { filter = value; store.edit().putString("filter", value).apply() }
    fun persistAnimations(value: Boolean) { animations = value; store.edit().putBoolean("animations", value).apply() }
}

private val LocalRoundMode = staticCompositionLocalOf { true }

@Composable
private fun WearList(content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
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
                    .padding(horizontal = edgePadding),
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
fun BrowseCompaniesScreen(vm: LibraryViewModel, openCompany: (Long) -> Unit) {
    val companies = vm.pagedCompanies.collectAsLazyPagingItems()
    WearList {
        item { Text("K-POP 浏览", style = MaterialTheme.typography.titleLarge) }
        items(
            count = companies.itemCount,
            key = { index -> companies.peek(index)?.id ?: index }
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
            items(count = artists.itemCount, key = { index -> artists.peek(index)?.id ?: index }) { index ->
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
            items(count = groups.itemCount, key = { index -> groups.peek(index)?.id ?: index }) { index ->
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
    WearList {
        item(key = "search-field") { SearchField(vm) }
        if (results == null) {
            item { Text("请输入搜索内容") }
        } else {
            item { Text("艺人", style = MaterialTheme.typography.titleMedium) }
            results!!.artists.forEach { artist ->
                item(key = "search-artist-${artist.id}") { NavButton(artist.name, "艺人") { open("artist/${artist.id}") } }
            }
            item { Text("团体", style = MaterialTheme.typography.titleMedium) }
            results!!.groups.filter {
                prefs.filter == "全部" ||
                    (prefs.filter == "仅女团" && it.type.name == "GIRL") ||
                    (prefs.filter == "仅男团" && it.type.name == "BOY")
            }.forEach { group ->
                item(key = "search-group-${group.id}") { NavButton(group.name, group.type.name) { open("group/${group.id}") } }
            }
            item { Text("公司", style = MaterialTheme.typography.titleMedium) }
            results!!.companies.forEach { company ->
                item(key = "search-company-${company.id}") { NavButton(company.name) { open("company/${company.id}") } }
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
    DetailList(
        vm,
        FavoriteTarget(id, "artist"),
        item?.name ?: "艺人",
        listOf("韩文名：${item?.koreanName.orEmpty()}", "生日：${item?.birthday.orEmpty()}", "出道：${item?.debutDate.orEmpty()}", "代表作品：${item?.representativeWorks.orEmpty()}", item?.description.orEmpty()),
        listOfNotNull(
            item?.groupId?.let { DetailLink("所属团体", "group/$it", "查看团体详情") },
            item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }
        ),
        nav
    )
}

@Composable
fun GroupScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val groupFlow = remember(id) { vm.group(id) }
    val membersFlow = remember(id) { vm.members(id) }
    val item by groupFlow.collectAsStateWithLifecycle(null)
    val members by membersFlow.collectAsStateWithLifecycle(emptyList())
    DetailList(
        vm,
        FavoriteTarget(id, "group"),
        item?.name ?: "团体",
        listOf("韩文名：${item?.koreanName.orEmpty()}", "出道：${item?.debutDate.orEmpty()}", "世代：${item?.generation.orEmpty()}", "代表作品：${item?.representativeWorks.orEmpty()}", item?.description.orEmpty()),
        listOfNotNull(item?.companyId?.let { DetailLink("所属公司", "company/$it", "查看公司详情") }) +
            members.map { DetailLink(it.name, "artist/${it.id}", "所属团体：${item?.name.orEmpty()}") },
        nav
    )
}

@Composable
fun CompanyScreen(vm: LibraryViewModel, id: Long, nav: NavHostController) {
    val companyFlow = remember(id) { vm.company(id) }
    val groupsFlow = remember(id) { vm.companyGroups(id) }
    val item by companyFlow.collectAsStateWithLifecycle(null)
    val groups by groupsFlow.collectAsStateWithLifecycle(emptyList())
    DetailList(
        vm,
        FavoriteTarget(id, "company"),
        item?.name ?: "公司",
        listOf(item?.description.orEmpty()),
        groups.map { DetailLink(it.name, "group/${it.id}", "旗下团体") },
        nav
    )
}

private data class FavoriteTarget(val id: Long, val type: String)
private data class DetailLink(val label: String, val route: String, val subtitle: String)

@Composable
private fun DetailList(vm: LibraryViewModel, target: FavoriteTarget, title: String, lines: List<String>, links: List<DetailLink>, nav: NavHostController) {
    val favoriteFlow = remember(target.id, target.type) { vm.isFavorite(target.id, target.type) }
    val isFavorite by favoriteFlow.collectAsStateWithLifecycle(false)
    WearList {
        item { Text(title, style = MaterialTheme.typography.titleLarge) }
        item {
            NavButton(if (isFavorite) "★ 已收藏" else "☆ 收藏") {
                vm.toggleFavorite(target.id, target.type, !isFavorite)
            }
        }
        lines.filter { it.isNotBlank() }.forEachIndexed { index, line ->
            item(key = "detail-line-$index") { Text(line) }
        }
        links.forEach { link ->
            item(key = link.route) { BrowseCard(link.label, link.subtitle) { nav.navigate(link.route) } }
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
        artists.forEach { item(key = "favorite-artist-${it.targetId}") { NavButton(it.targetName) { open("artist/${it.targetId}") } } }
        item { Text("收藏团体", style = MaterialTheme.typography.titleMedium) }
        groups.forEach { item(key = "favorite-group-${it.targetId}") { NavButton(it.targetName) { open("group/${it.targetId}") } } }
        item { Text("收藏公司", style = MaterialTheme.typography.titleMedium) }
        companies.forEach { item(key = "favorite-company-${it.targetId}") { NavButton(it.targetName) { open("company/${it.targetId}") } } }
        if (artists.isEmpty() && groups.isEmpty() && companies.isEmpty()) {
            item { Text("还没有收藏内容") }
        }
    }
}

@Composable
fun SettingsScreen(prefs: AppPreferences, close: () -> Unit) {
    WearList {
        item { Text("设置", style = MaterialTheme.typography.titleLarge) }
        item { Text("显示设置", style = MaterialTheme.typography.titleMedium) }
        item { NavButton("DPI：${prefs.scale}") { prefs.persistScale(when (prefs.scale) { "小" -> "标准"; "标准" -> "大"; else -> "小" }) } }
        item { NavButton(if (prefs.roundMode) "圆屏模式" else "方屏模式") { prefs.persistRoundMode(!prefs.roundMode) } }
        item { Text("内容筛选", style = MaterialTheme.typography.titleMedium) }
        item { NavButton(prefs.filter) { prefs.persistFilter(when (prefs.filter) { "全部" -> "仅女团"; "仅女团" -> "仅男团"; else -> "全部" }) } }
        item { SwitchButton(checked = prefs.animations, onCheckedChange = { prefs.persistAnimations(it) }, label = { Text("启用动画") }) }
        item { NavButton("关于 K-POP Library", "版本 0.1.0 · 内容 v1 · Room schema v3", close) }
    }
}
