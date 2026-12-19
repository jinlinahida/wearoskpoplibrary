package com.kpoplibrary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.data.TimelineEvent
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@Composable
fun TimelineScreen(vm: LibraryViewModel, ownerType: String, ownerId: Long, nav: NavHostController) {
    val events by remember(ownerType, ownerId) {
        vm.timelineEvents(ownerType, ownerId)
    }.collectAsStateWithLifecycle(emptyList())
    val ownerNameFlow = remember(ownerType, ownerId) {
        when (ownerType) {
            "ARTIST" -> vm.artist(ownerId).map { it?.name }
            "GROUP" -> vm.group(ownerId).map { it?.name }
            else -> flowOf(null)
        }
    }
    val ownerName by ownerNameFlow.collectAsStateWithLifecycle(null)
    WearList {
        item(key = "timeline-header") {
            ListHeader {
                Text(
                    text = listOfNotNull(ownerName, "时间线").joinToString(" · "),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        if (events.isEmpty()) {
            item(key = "timeline-empty") {
                Text("暂无时间线记录", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            items(
                count = events.size,
                key = { index -> "timeline-${ownerType}-${ownerId}-${events[index].dateText}-${events[index].title}-$index" }
            ) { index ->
                TimelineEventCard(events[index])
            }
        }
        item(key = "timeline-back") {
            KPopCardButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { nav.popBackStack() }
            ) {
                Text(
                    text = "返回",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TimelineEventCard(event: TimelineEvent, modifier: Modifier = Modifier) {
    KPopCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = event.dateText,
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalThemeColor.current.primary,
                    maxLines = 1
                )
                if (event.category.isNotBlank()) {
                    Text(
                        text = event.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            Text(
                text = event.title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
            if (event.description.isNotBlank()) {
                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
