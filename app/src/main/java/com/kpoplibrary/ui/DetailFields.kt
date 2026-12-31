package com.kpoplibrary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

/** 资料字段和作品预览在详情、随机发现中按同一顺序渲染。 */
internal sealed interface DetailEntry

internal fun ScalingLazyListScope.detailEntries(entries: List<DetailEntry>, open: (String) -> Unit) {
    entries.forEach { entry ->
        when (entry) {
            is DetailField -> if (entry.value.isNotBlank()) {
                item(key = "field-${entry.label}") { DetailFieldCard(entry) }
            }
            is AlbumSection -> if (entry.catalog?.isEmpty == false) {
                item(key = entry.route) {
                    AlbumPreview(entry.catalog, onDirectory = { open(entry.route) }, state = entry.pager) {
                        open("album/$it")
                    }
                }
            }
        }
    }
}

/**
 * 详情页的一条字段。
 *
 * 短字段（生日、国籍、MBTI 等）按「标签 + 值」同行排布；长文本（简介、趣闻）
 * 声明 [block] = true，独占一张卡片整宽折行。两种布局都**不截断内容**：
 * 值放不下时只会多占一行高度，靠表冠上下滚即可读完。
 */
@Immutable
data class DetailField(
    val label: String,
    val value: String,
    val block: Boolean = false,
) : DetailEntry

/** 详情页标签胶囊：点击跳转 tag/{id} */
@Immutable
data class DetailTag(val id: Long, val label: String)

/**
 * 超过此长度的值自动升级为整卡折行布局，避免在窄列里被挤成一串竖排。
 * 调用方显式声明 block = true 时不受此限制。
 */
internal const val INLINE_MAX_VALUE_LENGTH = 14

/** 纯函数：决定一条字段用同行布局还是整卡折行布局。 */
internal fun usesInlineLayout(field: DetailField): Boolean =
    !field.block &&
        field.label.isNotBlank() &&
        field.value.length <= INLINE_MAX_VALUE_LENGTH &&
        '\n' !in field.value

/**
 * 单条详情字段卡片。
 */
@Composable
fun DetailFieldCard(field: DetailField, modifier: Modifier = Modifier) {
    KPopCard(modifier = modifier.fillMaxWidth()) {
        if (usesInlineLayout(field)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = field.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = field.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (field.label.isNotBlank()) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = field.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * 标签区：所有标签收进一段，用 FlowRow 自动换行的胶囊排布，
 * 不再一个标签占一张卡片。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailTagSection(
    tags: List<DetailTag>,
    onTagClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tags.isEmpty()) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "标签",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tags.forEach { tag ->
                KPopCard(
                    onClick = { onTagClick(tag.id) },
                    shape = RoundedCornerShape(50),
                    innerPaddingValues = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = tag.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
