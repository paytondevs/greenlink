package dev.payton.betterblue.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.HttpLogDto
import dev.payton.betterblue.ui.BetterBlueUiState
import dev.payton.betterblue.ui.LogFilter
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import dev.payton.betterblue.ui.components.VerticalLazyListScrollbar
import dev.payton.betterblue.ui.components.VerticalScrollStateBar
import dev.payton.betterblue.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsListPane(
    state: BetterBlueUiState,
    onFilterChange: (LogFilter) -> Unit,
    onSelectLog: (String) -> Unit,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val filtered = state.filteredHttpLogs

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        ) {
            Text(
                text = "Swift HTTP Logs",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TooltipIconButton(
                tooltip = "Export logs as JSON",
                icon = Icons.Outlined.Download,
                onClick = onExportLogs,
                enabled = state.httpLogs.isNotEmpty(),
            )
            TooltipIconButton(
                tooltip = "Clear logs",
                icon = Icons.Outlined.DeleteSweep,
                onClick = onClearLogs,
                enabled = state.httpLogs.isNotEmpty() || state.swiftLogs.isNotEmpty(),
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(LogFilter.entries) { filter ->
                TouchTargetFilterChip(
                    selected = state.logFilter == filter,
                    label = filter.label,
                    onClick = { onFilterChange(filter) },
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "No HTTP exchanges recorded yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Live requests executed by Swift BetterBlueKit will stream here automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(filtered, key = { it.id }) { log ->
                        LogListRow(
                            log = log,
                            selected = state.selectedLogId == log.id,
                            onClick = { onSelectLog(log.id) },
                        )
                    }
                }
                VerticalLazyListScrollbar(
                    listState = listState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

@Composable
private fun LogListRow(
    log: HttpLogDto,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${log.method} · ${log.requestTypeDisplayName}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = log.statusText.ifBlank { log.responseStatus?.toString() ?: "ERR" },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = if (log.isSuccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                )
            }
            Text(
                text = log.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${timeFormatter.format(Date(log.timestampMs))} · ${"%.2fs".format(log.duration)}",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun LogInspectorPane(
    state: BetterBlueUiState,
    modifier: Modifier = Modifier,
) {
    val log = state.httpLogs.firstOrNull { it.id == state.selectedLogId } ?: state.filteredHttpLogs.firstOrNull()
    val scrollState = rememberScrollState()

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
        ) {
            Text("Payload & Swift Diagnostics", style = MaterialTheme.typography.titleLarge)

            if (log != null) {
                SelectionContainer {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Text("${log.method} ${log.url}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Status: ${log.statusText} · Duration: ${"%.2fs".format(log.duration)}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            log.error?.let {
                                Text("Transport Error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            log.apiError?.let {
                                Text("API Error: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                            if (!log.requestBody.isNullOrBlank()) {
                                Text("Request Body", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = log.requestBody!!.take(4000),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                            if (!log.responseBody.isNullOrBlank()) {
                                Text("Response Body", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = log.responseBody!!.take(4000),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }
                    }
                }
            }

            if (state.swiftLogs.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Swift BBLogger Feed (${state.swiftLogs.size})", style = MaterialTheme.typography.titleMedium)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(12.dp),
                        ) {
                            state.swiftLogs.take(40).forEach { entry ->
                                Text(
                                    text = "[${entry.level.uppercase()}][${entry.category}] ${entry.message}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = if (entry.level == "error") {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        VerticalScrollStateBar(
            scrollState = scrollState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}
