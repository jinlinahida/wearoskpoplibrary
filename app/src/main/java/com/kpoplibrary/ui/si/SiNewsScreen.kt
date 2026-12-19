package com.kpoplibrary.ui.si

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiNewsDigest
import com.kpoplibrary.si.SiNewsFeed
import com.kpoplibrary.si.SiNewsFeedResult
import com.kpoplibrary.si.SiNewsItem
import com.kpoplibrary.si.SiNewsParagraph
import com.kpoplibrary.si.SiNewsStage
import com.kpoplibrary.si.SiNewsStatus
import com.kpoplibrary.si.SiNewsTime
import com.kpoplibrary.ui.DaysMatterClock
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.WearList
import java.net.URI
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private val hours = DateTimeFormatter.ofPattern("HH:mm")
private val day = DateTimeFormatter.ofPattern("M月d日")
private val fullDay = DateTimeFormatter.ofPattern("yyyy年M月d日")

@Composable
private fun WatchNewsTime(vm: SiNewsViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, vm) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            DaysMatterClock().observe(context) { vm.revalidate() }
        }
    }
}

@Composable
fun SiNewsScreen(
    vm: SiNewsViewModel,
    openSiSettings: () -> Unit,
    openDetail: (String) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    WatchNewsTime(vm)
    DisposableEffect(vm) { onDispose { vm.cancel() } }
    SiNewsList(
        state, vm.currentFilter, vm.official, vm::refresh, vm::cancel, openSiSettings,
        openDetail = {
            vm.revalidate()
            openDetail(it)
        },
    )
}

@Composable
internal fun SiNewsList(
    state: SiNewsUiState,
    filter: String?,
    official: Boolean,
    refresh: () -> Unit,
    cancel: () -> Unit,
    openSiSettings: () -> Unit,
    openDetail: (String) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf<SiNewsFeed?>(null) }
    val positions = rememberSaveableStateHolder()
    val digest = state.digestOrNull()
    val zone = digest?.zone ?: ZoneId.systemDefault()
    val stories = digest?.sorted(tab).orEmpty()
    positions.SaveableStateProvider(tab?.name ?: "ALL") {
        WearList {
            item(key = "header") { ListHeader { Text(stringResource(R.string.si_news_title)) } }
            when (state) {
                SiNewsUiState.Loading -> item { Text(stringResource(R.string.si_loading)) }
                SiNewsUiState.NoProfile -> item {
                    SiGuideCard(
                        stringResource(R.string.si_settings_empty_title),
                        stringResource(R.string.si_no_profile_body), openSiSettings,
                    )
                }
                SiNewsUiState.NeedsRepair -> item {
                    SiGuideCard(
                        stringResource(R.string.si_needs_repair),
                        stringResource(R.string.si_needs_repair_body), openSiSettings,
                    )
                }
                SiNewsUiState.SearchUnsupported -> item {
                    SiGuideCard(
                        stringResource(R.string.si_news_no_search_title),
                        stringResource(R.string.si_news_no_search_body), openSiSettings,
                    )
                }
                else -> {
                    item(key = "tabs") { FeedTabs(tab) { tab = it } }
                    item(key = "scope") {
                        val scope = stringResource(when (filter) {
                            "GIRL" -> R.string.si_news_girls
                            "BOY" -> R.string.si_news_boys
                            else -> R.string.si_news_all
                        })
                        val updated = if (tab == null) digest?.generatedAt else digest?.groups?.get(tab)?.updatedAt
                        val label = when {
                            updated == null -> stringResource(R.string.si_news_not_updated, scope)
                            tab == null -> stringResource(R.string.si_news_last_refresh, scope, hours.format(updated.atZone(zone)))
                            else -> stringResource(R.string.si_news_updated, scope, hours.format(updated.atZone(zone)))
                        }
                        Caption(label)
                    }
                    if (state is SiNewsUiState.Refreshing) {
                        item(key = "progress") {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Caption(stringResource(when (state.stage) {
                                    SiNewsStage.SEARCHING -> R.string.si_news_searching
                                    SiNewsStage.CHECKING -> R.string.si_news_checking
                                    SiNewsStage.SUMMARIZING -> R.string.si_news_summarizing
                                }))
                                KPopCardButton(onClick = cancel, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.si_cancel))
                                }
                            }
                        }
                    } else {
                        if (state == SiNewsUiState.Empty) item(key = "empty") {
                            Caption(stringResource(R.string.si_news_empty_title))
                        }
                        if (state is SiNewsUiState.Error) item(key = "error") {
                            Caption(state.error.message, MaterialTheme.colorScheme.error)
                        }
                        item(key = "cost") {
                            Caption(stringResource(if (official) R.string.si_news_official_hint else R.string.si_news_refresh_hint))
                        }
                        item(key = "refresh") {
                            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = refresh) {
                                Text(stringResource(if (state is SiNewsUiState.Error) R.string.si_retry else R.string.si_news_refresh))
                            }
                        }
                        digest?.groups?.forEach { (feed, group) ->
                            if (tab == null || tab == feed) {
                                val hasStories = stories.any { feed in it.feeds }
                                if (group.failure != null) item(key = "failure-$feed") {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        val label = if (group.result == SiNewsFeedResult.UNVERIFIED)
                                            R.string.si_news_unverified else R.string.si_news_failed
                                        Caption(stringResource(label, feed.label(), group.failure), MaterialTheme.colorScheme.error)
                                        if (hasStories) group.updatedAt?.let {
                                            Caption(stringResource(R.string.si_news_previous, hours.format(it.atZone(zone))))
                                        }
                                    }
                                } else if (!hasStories) item(key = "empty-$feed") {
                                    Caption(stringResource(if (feed == SiNewsFeed.NEWS) R.string.si_news_no_news
                                        else R.string.si_news_no_discussion))
                                } else if (group.result == SiNewsFeedResult.NO_NEW_ITEMS) item(key = "retained-$feed") {
                                    group.updatedAt?.let {
                                        Caption(stringResource(R.string.si_news_retained, feed.label(), hours.format(it.atZone(zone))))
                                    }
                                }
                            }
                        }
                        stories.forEach { story ->
                            item(key = story.eventId) {
                                KPopCard(Modifier.fillMaxWidth(), onClick = { openDetail(story.routeKey()) }) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        StatusLine(story, zone)
                                        Text(story.title, style = MaterialTheme.typography.labelMedium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiNewsFeed?.label(): String = stringResource(when (this) {
    null -> R.string.si_news_all
    SiNewsFeed.NEWS -> R.string.si_news_news
    SiNewsFeed.DISCUSSION -> R.string.si_news_gossip
})

@Composable
internal fun FeedTabs(current: SiNewsFeed?, select: (SiNewsFeed?) -> Unit) {
    val feeds = listOf(null, SiNewsFeed.NEWS, SiNewsFeed.DISCUSSION)
    val labels = feeds.map { it.label() }
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val width = with(LocalDensity.current) {
        // Allow two full-width CJK characters even when the system is still resolving fallback fonts.
        maxOf((style.fontSize * 2f).toDp(), labels.maxOf { measurer.measure(it, style).size.width }.toDp())
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if ((width + 14.dp) * 3 + 8.dp <= maxWidth) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                feeds.forEach { feed ->
                    FeedChoice(feed.label(), feed == current, Modifier.weight(1f)) { select(feed) }
                }
            }
        } else if (!expanded) {
            FeedChoice("${current.label()} ▾", true, Modifier.fillMaxWidth()) { expanded = true }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                feeds.forEach { feed ->
                    FeedChoice(feed.label(), feed == current, Modifier.fillMaxWidth()) {
                        expanded = false
                        select(feed)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedChoice(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    KPopCard(
        modifier.heightIn(min = 40.dp).semantics { selected = active; role = Role.Tab },
        onClick = onClick,
        backgroundColor = if (active) colors.primary else colors.surfaceContainer,
        contentAlignment = Alignment.Center,
        innerPaddingValues = PaddingValues(horizontal = 4.dp, vertical = 7.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (active) colors.onPrimary else colors.onSurface,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun Caption(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, modifier = Modifier.fillMaxWidth(.92f), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun StatusLine(story: SiNewsItem, zone: ZoneId, preview: Boolean = true) {
    val time = story.progress
    val local = time.instant.atZone(zone)
    val today = LocalDate.now(zone)
    val date = when {
        time.dateOnly -> time.dayText(zone)
        local.toLocalDate() == today -> stringResource(R.string.si_news_today) + " " + hours.format(local)
        local.toLocalDate() == today.minusDays(1) -> stringResource(R.string.si_news_yesterday) + " " + hours.format(local)
        else -> time.dayText(zone) + " " + hours.format(local)
    }
    val color = if (story.status in listOf(SiNewsStatus.RUMOR, SiNewsStatus.SPECULATION))
        MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Text("${story.statusText} · $date", style = MaterialTheme.typography.bodySmall,
        color = color, maxLines = if (preview) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
}

private fun SiNewsTime.dayText(zone: ZoneId): String {
    val local = instant.atZone(zone)
    return (if (local.year == LocalDate.now(zone).year) day else fullDay).format(local)
}

private fun SiNewsItem.routeKey() = UUID.nameUUIDFromBytes(eventId.toByteArray()).toString()

@Composable
fun SiNewsDetailScreen(vm: SiNewsViewModel, key: String, back: () -> Unit) {
    val current by vm.state.collectAsStateWithLifecycle()
    WatchNewsTime(vm)
    val digest = current.digestOrNull()
    if (current == SiNewsUiState.Loading) {
        WearList { item { Text(stringResource(R.string.si_loading)) } }
    } else {
        SiNewsDetail(digest, key, back)
    }
}

@Composable
internal fun SiNewsDetail(digest: SiNewsDigest?, key: String, back: () -> Unit) {
    val story = digest?.items?.firstOrNull { it.routeKey() == key }
    if (story == null) {
        WearList {
            item { Caption(stringResource(R.string.si_news_expired)) }
            item { KPopCardButton(onClick = back) { Text(stringResource(R.string.si_news_back)) } }
        }
        return
    }
    val zone = digest.zone
    val sources = story.sources
    fun cited(part: SiNewsParagraph): String = part.text + part.sources.joinToString("") { ref ->
        "[${sources.indexOfFirst { it.url == ref.url } + 1}]"
    }
    WearList(scaleItems = false) {
        item { StatusLine(story, zone, preview = false) }
        item { Text(story.title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
        item { Caption(story.category) }
        item { NewsParagraph(cited(story.latest)) }
        story.activity?.let { activity ->
            item { Caption(stringResource(R.string.si_news_activity, activity.dayText(zone) +
                if (activity.dateOnly) "" else " " + hours.format(activity.instant.atZone(zone)))) }
        }
        story.origin?.let { origin ->
            item {
                val whenText = story.originDate?.let { " · ${it.dayText(zone)}" }.orEmpty()
                NewsParagraph(cited(origin), stringResource(R.string.si_news_origin) + whenText)
            }
        }
        if (story.reply != null || SiNewsFeed.DISCUSSION in story.feeds && story.status != SiNewsStatus.DENIED) {
            item {
                NewsParagraph(story.reply?.let(::cited) ?: stringResource(R.string.si_news_no_reply),
                    stringResource(R.string.si_news_reply))
            }
        }
        item { ListHeader { Text(stringResource(R.string.si_news_sources)) } }
        sources.forEachIndexed { index, source ->
            item(key = source.url) {
                KPopCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("[${index + 1}] ${source.title}", style = MaterialTheme.typography.bodySmall)
                        Text("${source.domain} · ${source.published.dayText(zone)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun NewsParagraph(text: String, heading: String? = null) {
    KPopCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (heading != null) Text(heading, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SiGuideCard(title: String, body: String, onOpenSettings: () -> Unit) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onOpenSettings) {
                Text(stringResource(R.string.si_open_settings))
            }
        }
    }
}

@Composable
internal fun SiSourcesCard(citations: List<SiCitation>) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.si_news_sources), style = MaterialTheme.typography.titleSmall)
            citations.forEach { citation ->
                Column {
                    Text(citation.title ?: citation.url, style = MaterialTheme.typography.bodySmall)
                    Text(
                        hostOf(citation.url),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

internal fun hostOf(url: String): String =
    runCatching { URI(url).host }.getOrNull()?.removePrefix("www.") ?: url
