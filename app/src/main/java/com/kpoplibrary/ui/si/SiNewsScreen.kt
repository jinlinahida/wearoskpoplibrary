package com.kpoplibrary.ui.si

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.si.SiCitation
import com.kpoplibrary.si.SiNewsItem
import com.kpoplibrary.si.SiPromptBuilder
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.WearList
import java.net.URI

@Composable
fun SiNewsScreen(vm: SiNewsViewModel, openSiSettings: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    DisposableEffect(vm) {
        onDispose { vm.cancel() }
    }

    WearList {
        item(key = "si-news-header") {
            ListHeader { Text(stringResource(R.string.si_news_title)) }
        }
        when (val current = state) {
            SiNewsUiState.Loading -> item(key = "si-news-loading") {
                Text(stringResource(R.string.si_loading))
            }

            SiNewsUiState.Empty -> item(key = "si-news-empty") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.si_news_empty_title))
                        Text(
                            stringResource(R.string.si_news_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SiNewsRefreshButton(vm::refresh)
                    }
                }
            }

            SiNewsUiState.Refreshing -> item(key = "si-news-refreshing") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.si_news_refreshing))
                }
            }

            is SiNewsUiState.Ready -> {
                val digest = current.digest
                if (digest.items.isEmpty()) {
                    item(key = "si-news-raw") {
                        KPopCard(modifier = Modifier.fillMaxWidth()) {
                            Text(digest.rawText)
                        }
                    }
                } else {
                    SiPromptBuilder.NEWS_CATEGORIES.forEach { category ->
                        val items = digest.items.filter { it.category == category }
                        if (items.isNotEmpty()) {
                            item(key = "si-news-category-$category") {
                                SiNewsCategoryCard(category, items)
                            }
                        }
                    }
                }
                if (digest.citations.isNotEmpty()) {
                    item(key = "si-news-sources") { SiSourcesCard(digest.citations) }
                }
                item(key = "si-news-refresh") {
                    KPopCard(modifier = Modifier.fillMaxWidth()) {
                        SiNewsRefreshButton(vm::refresh)
                    }
                }
            }

            is SiNewsUiState.Error -> item(key = "si-news-error") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            current.error.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = vm::refresh) {
                            Text(stringResource(R.string.si_retry))
                        }
                    }
                }
            }

            SiNewsUiState.NoProfile -> item(key = "si-news-no-profile") {
                SiGuideCard(
                    title = stringResource(R.string.si_settings_empty_title),
                    body = stringResource(R.string.si_no_profile_body),
                    onOpenSettings = openSiSettings,
                )
            }

            SiNewsUiState.NeedsRepair -> item(key = "si-news-needs-repair") {
                SiGuideCard(
                    title = stringResource(R.string.si_needs_repair),
                    body = stringResource(R.string.si_needs_repair_body),
                    onOpenSettings = openSiSettings,
                )
            }

            SiNewsUiState.SearchUnsupported -> item(key = "si-news-no-search") {
                SiGuideCard(
                    title = stringResource(R.string.si_news_no_search_title),
                    body = stringResource(R.string.si_news_no_search_body),
                    onOpenSettings = openSiSettings,
                )
            }
        }
    }
}

@Composable
private fun SiNewsCategoryCard(category: String, items: List<SiNewsItem>) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(category, style = MaterialTheme.typography.titleSmall)
            items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.title, style = MaterialTheme.typography.labelMedium)
                    if (item.detail.isNotBlank()) {
                        Text(
                            item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (item.date != null || item.isRumor) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item.date?.let { date ->
                                Text(
                                    date,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (item.isRumor) {
                                Text(
                                    stringResource(R.string.si_news_unverified),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiNewsRefreshButton(onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = onRefresh) {
            Text(stringResource(R.string.si_news_refresh))
        }
        Text(
            stringResource(R.string.si_news_refresh_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
