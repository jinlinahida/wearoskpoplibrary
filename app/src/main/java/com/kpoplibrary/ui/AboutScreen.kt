package com.kpoplibrary.ui

import android.graphics.BitmapFactory
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.BuildConfig
import com.kpoplibrary.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 沿用 WearOSzhouyi 关于页的信息层级，表冠、触感和顶光跟随本应用设置。 */
@Composable
fun AboutScreen(close: () -> Unit) {
    val round = LocalRoundMode.current
    // 原图为 1808 px。进入页面时在后台采样一次，滚动名片时无需反复读取或分配整张原图。
    val resources = LocalContext.current.resources
    val avatar by produceState<ImageBitmap?>(null, resources) {
        value = withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inSampleSize = 8 }
            BitmapFactory.decodeResource(resources, R.drawable.developer_avatar, options)?.asImageBitmap()
        }
    }
    BoxWithConstraints {
        // 锚定标题，避免首张卡随系统字号增高时把标题推到时钟后面。
        val state = rememberScalingLazyListState(
            initialCenterItemIndex = 0,
            initialCenterItemScrollOffset = with(LocalDensity.current) { (maxHeight / 2 - 40.dp).roundToPx() },
        )
        val inset = if (round) 10.dp else 6.dp
        val row = Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 2.dp)
        WearList(state = state, scaleItems = false) {
            item(key = "about-title") {
                Text(
                    stringResource(R.string.about_title), modifier = row.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = if (round) TextAlign.Center else TextAlign.Start,
                )
            }
            item(key = "about-app") {
                AboutCard(row) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    AboutText(R.string.about_description)
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            stringResource(R.string.about_version),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item(key = "about-developer") {
                AboutCard(row, R.string.about_developer) { DeveloperProfile(avatar) }
            }
            item(key = "about-disclaimer") {
                AboutCard(row, R.string.about_disclaimer) { AboutText(R.string.about_disclaimer_body) }
            }
            item(key = "about-data-note") {
                AboutCard(row, R.string.about_licenses) {
                    AboutText(R.string.about_data)
                    AboutText(R.string.about_rights)
                    AboutText(R.string.about_code_license)
                    AboutText(R.string.about_font_license)
                }
            }
            item(key = "about-back") {
                Box(row) { SettingsBackButton(stringResource(R.string.about_back), close) }
            }
        }
    }
}

@Composable
private fun AboutCard(
    modifier: Modifier,
    @StringRes title: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    KPopCard(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        innerPaddingValues = PaddingValues(horizontal = if (LocalRoundMode.current) 10.dp else 8.dp, vertical = 10.dp),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) {
                Text(
                    stringResource(title), modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                )
            }
            content()
        }
    }
}

@Composable
private fun AboutText(@StringRes text: Int) {
    Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun DeveloperProfile(avatar: ImageBitmap?) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        // 给签名中的完整单词留出空间，先缩短间距，再改为上下排列。
        val avatarSize = 44.dp
        val gap = maxWidth - avatarSize - with(LocalDensity.current) { 82.sp.toDp() }
        val compact = gap < 6.dp
        val align = if (compact) TextAlign.Center else TextAlign.Start
        @Composable
        fun Avatar() {
            val modifier = Modifier.size(avatarSize).clip(CircleShape)
            if (avatar == null) Box(modifier)
            else Image(avatar, stringResource(R.string.about_avatar), modifier)
        }
        @Composable
        fun Identity() {
            Column {
                Text(
                    stringResource(R.string.about_developer_name), modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = align,
                )
                Text(
                    stringResource(R.string.about_developer_tagline), modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall, textAlign = align,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (compact) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Avatar()
                Identity()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(minOf(gap, 10.dp))) {
                Avatar()
                Identity()
            }
        }
    }
}
