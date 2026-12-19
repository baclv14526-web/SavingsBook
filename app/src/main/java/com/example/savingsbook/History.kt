@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.savingsbook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun HistoryScreen(vm: MainViewModel) {
    var page by rememberSaveable { mutableStateOf(0) }            // trang hiện tại (từ 0)
    var newestFirst by rememberSaveable { mutableStateOf(true) }  // mới nhất lên trước
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = HistoryType.from(filterName)

    var rows by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val pages = maxOf(1, (total + HISTORY_PAGE_SIZE - 1) / HISTORY_PAGE_SIZE)

    LaunchedEffect(page, newestFirst, filterName) {
        val (list, count) = vm.historyPage(filter, newestFirst, page)
        if (list.isEmpty() && count > 0 && page > 0) {
            // trang hiện tại vượt quá số trang còn lại -> lùi về trang cuối
            page = (count - 1) / HISTORY_PAGE_SIZE
        } else {
            rows = list
            total = count
            loaded = true
            listState.scrollToItem(0)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lịch sử") },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(painterResource(R.drawable.ic_sort), contentDescription = "Sắp xếp")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(true to "Mới nhất trước", false to "Cũ nhất trước").forEach { (v, label) ->
                                DropdownMenuItem(
                                    text = { Text((if (newestFirst == v) "✓  " else "     ") + label) },
                                    onClick = { sortMenu = false; newestFirst = v; page = 0 }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // lọc theo loại + tổng số mục
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    OutlinedButton(onClick = { filterMenu = true }) {
                        Text("Loại: ${filter?.label ?: "Tất cả"}")
                    }
                    DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                        DropdownMenuItem(
                            text = { Text((if (filter == null) "✓  " else "     ") + "Tất cả") },
                            onClick = { filterMenu = false; filterName = null; page = 0 }
                        )
                        HistoryType.values().forEach { t ->
                            DropdownMenuItem(
                                text = { Text((if (filter == t) "✓  " else "     ") + t.label) },
                                onClick = { filterMenu = false; filterName = t.name; page = 0 }
                            )
                        }
                    }
                }
                Text(
                    "$total mục",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (loaded && rows.isEmpty()) {
                    item {
                        Text(
                            if (filter == null) "Chưa có hoạt động nào được ghi lại."
                            else "Không có hoạt động thuộc loại này.",
                            Modifier.padding(8.dp)
                        )
                    }
                }
                items(rows, key = { it.id }) { h -> HistoryRow(h) }
            }

            // phân trang Trước / Sau (20 mục mỗi trang)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(enabled = page > 0, onClick = { page -= 1 }) { Text("‹ Trước") }
                Text(
                    "Trang ${page + 1} / $pages",
                    style = MaterialTheme.typography.titleSmall
                )
                OutlinedButton(enabled = page < pages - 1, onClick = { page += 1 }) { Text("Sau ›") }
            }
        }
    }
}

@Composable
private fun HistoryRow(h: HistoryEntry) {
    val accent: Color = when (h.type) {
        HistoryType.TRASH, HistoryType.DELETE_FOREVER, HistoryType.AUTO_PURGE,
        HistoryType.DELETE_BANK -> MaterialTheme.colorScheme.error
        HistoryType.AUTO_RENEW, HistoryType.SETTLE -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    h.type.label,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(Fmt.dateTime(h.time), style = MaterialTheme.typography.bodySmall)
            }
            Text(h.title, style = MaterialTheme.typography.titleMedium)
            if (h.detail.isNotBlank()) {
                Text(h.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
