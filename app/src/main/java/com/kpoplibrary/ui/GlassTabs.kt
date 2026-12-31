package com.kpoplibrary.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

@Composable
internal fun GlassTabsHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        ScrollingTitle(title, MaterialTheme.typography.titleMedium)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun GlassTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val gap = 4.dp
    val tabWidth = with(LocalDensity.current) {
        // 首次测量时中文字体可能尚未加载，为每个标签至少预留两个全角字。
        val textWidth = maxOf((style.fontSize * 2f).toDp(), labels.maxOf { measurer.measure(it, style).size.width }.toDp())
        maxOf(textWidth + 6.dp, (32f * fontScale).dp)
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (tabWidth * labels.size + gap * (labels.size - 1) <= maxWidth) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                labels.forEachIndexed { index, label ->
                    GlassTab(label, index == selectedIndex, Modifier.weight(1f)) { onSelect(index) }
                }
            }
        } else if (!expanded) {
            GlassTab("${labels[selectedIndex]} ▾", true, Modifier.fillMaxWidth()) { expanded = true }
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(gap)) {
                labels.forEachIndexed { index, label ->
                    GlassTab(label, index == selectedIndex, Modifier.fillMaxWidth()) {
                        expanded = false
                        onSelect(index)
                    }
                }
            }
        }
    }
}

/** 与首页、设置和艺人标签使用同一按钮。选中时只强调文字，保留原有半透明底和微光边框。 */
@Composable
private fun GlassTab(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    KPopCardButton(
        modifier = modifier.height(40.dp).semantics {
            role = Role.Tab
            selected = active
        },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 3.dp),
    ) {
        Text(
            text = label,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.primary else Color.White,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
