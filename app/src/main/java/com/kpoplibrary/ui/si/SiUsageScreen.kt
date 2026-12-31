package com.kpoplibrary.ui.si

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.kpoplibrary.R
import com.kpoplibrary.si.SiProviderPresets
import com.kpoplibrary.si.SiUsageSummary
import com.kpoplibrary.ui.KPopCard
import com.kpoplibrary.ui.KPopCardButton
import com.kpoplibrary.ui.SettingsBackButton
import com.kpoplibrary.ui.WearList

@Composable
fun SiUsageScreen(vm: SiSettingsViewModel, back: () -> Unit) {
    val state by vm.usageState.collectAsStateWithLifecycle()

    WearList {
        item(key = "si-usage-header") {
            ListHeader { Text(stringResource(R.string.si_usage_title)) }
        }
        item(key = "si-usage-range") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                KPopCardButton(
                    modifier = Modifier.weight(1f),
                    enabled = (state as? SiUsageUiState.Ready)?.days != 1,
                    onClick = { vm.setUsageDays(1) },
                ) {
                    Text(stringResource(R.string.si_usage_today))
                }
                KPopCardButton(
                    modifier = Modifier.weight(1f),
                    enabled = (state as? SiUsageUiState.Ready)?.days != 7,
                    onClick = { vm.setUsageDays(7) },
                ) {
                    Text(stringResource(R.string.si_usage_last_7_days))
                }
            }
        }
        when (val current = state) {
            SiUsageUiState.Loading -> item(key = "si-usage-loading") {
                Text(stringResource(R.string.si_pairing_starting))
            }

            is SiUsageUiState.Ready -> {
                if (current.summary.totalRequests == 0) {
                    item(key = "si-usage-empty") {
                        KPopCard(modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.si_usage_empty))
                        }
                    }
                } else {
                    item(key = "si-usage-summary") {
                        SummaryCard(current.summary)
                    }
                    item(key = "si-usage-tokens") {
                        TokenCard(current.summary)
                    }
                    item(key = "si-usage-providers") {
                        ProviderCard(current.summary)
                    }
                }
                item(key = "si-usage-disclaimer") {
                    Text(
                        stringResource(R.string.si_usage_not_bill),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SiUsageUiState.Error -> item(key = "si-usage-error") {
                KPopCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.si_usage_load_error))
                        KPopCardButton(modifier = Modifier.fillMaxWidth(), onClick = vm::retryUsage) {
                            Text(stringResource(R.string.si_retry))
                        }
                    }
                }
            }
        }
        item(key = "si-usage-back") { SettingsBackButton("返回 SI 设置", back) }
    }
}

@Composable
private fun SummaryCard(summary: SiUsageSummary) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            UsageRow(stringResource(R.string.si_usage_total_requests), summary.totalRequests.toString())
            UsageRow(stringResource(R.string.si_usage_succeeded), summary.succeeded.toString())
            UsageRow(stringResource(R.string.si_usage_failed), summary.failed.toString())
            UsageRow(stringResource(R.string.si_usage_cancelled), summary.cancelled.toString())
            UsageRow(stringResource(R.string.si_usage_unfinished), summary.unfinished.toString())
        }
    }
}

@Composable
private fun TokenCard(summary: SiUsageSummary) {
    val hasUsage = summary.recordsWithUsage > 0
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            UsageRow(
                stringResource(R.string.si_usage_input_tokens),
                if ("input" in summary.availableTokenCounts) summary.inputTokens.toString() else stringResource(R.string.si_usage_unknown),
            )
            UsageRow(
                stringResource(R.string.si_usage_output_tokens),
                if ("output" in summary.availableTokenCounts) summary.outputTokens.toString() else stringResource(R.string.si_usage_unknown),
            )
            UsageRow(
                stringResource(R.string.si_usage_cached_tokens),
                if ("cached" in summary.availableTokenCounts) summary.cachedInputTokens.toString() else stringResource(R.string.si_usage_unknown),
            )
            UsageRow(
                stringResource(R.string.si_usage_cache_write_tokens),
                if ("write" in summary.availableTokenCounts) summary.cacheWriteTokens.toString() else stringResource(R.string.si_usage_unknown),
            )
            UsageRow(
                stringResource(R.string.si_usage_reasoning_tokens),
                if ("reasoning" in summary.availableTokenCounts) summary.reasoningTokens.toString() else stringResource(R.string.si_usage_unknown),
            )
            UsageRow(
                stringResource(R.string.si_usage_independent_search),
                summary.independentSearchRequests.toString(),
            )
            UsageRow(
                stringResource(R.string.si_usage_search_requests),
                when {
                    !hasUsage -> stringResource(R.string.si_usage_unknown)
                    summary.unknownSearchRequests > 0 -> "${stringResource(R.string.si_usage_unknown)} (${summary.unknownSearchRequests})"
                    else -> summary.searchRequests.toString()
                },
            )
        }
    }
}

@Composable
private fun ProviderCard(summary: SiUsageSummary) {
    KPopCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            summary.byProvider.forEach { (provider, count) ->
                UsageRow(SiProviderPresets.find(provider).displayName, count.toString())
            }
            summary.byModel.forEach { (model, count) ->
                UsageRow(model, count.toString())
            }
        }
    }
}

@Composable
private fun UsageRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}
