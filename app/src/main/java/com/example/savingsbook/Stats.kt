@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.savingsbook

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

private data class BankTotal(val name: String, val total: Long, val count: Int)

private val chartColors = listOf(
    Color(0xFF16A68D), Color(0xFF3F7CAC), Color(0xFFF5B82E), Color(0xFFE4572E),
    Color(0xFF7B5EA7), Color(0xFF2E9CCA), Color(0xFF8AB06E), Color(0xFFD17A9B)
)

private const val HIDDEN = "******"

private val PAPER_COLOR = Color(0xFFF5B82E)
private val ONLINE_COLOR = Color(0xFF3F7CAC)

@Composable
fun StatsScreen(vm: MainViewModel) {
    val books by vm.books.collectAsState()
    val banks by vm.banks.collectAsState()
    var show by rememberSaveable { mutableStateOf(false) } // mặc định ẩn số tiền

    val active = remember(books) { books.filter { !it.settled } }
    val data = remember(active, banks) {
        banks.map { b ->
            val list = active.filter { it.bankId == b.id }
            BankTotal(b.name, list.sumOf { it.principal }, list.size)
        }.filter { it.total > 0 }.sortedByDescending { it.total }
    }
    val total = active.sumOf { it.principal }
    val interest = active.sumOf { it.expectedInterest }
    val maxV = data.maxOfOrNull { it.total } ?: 1L
    val paperBooks = active.filter { it.type == BookType.PAPER }
    val onlineBooks = active.filter { it.type == BookType.ONLINE }
    val paperTotal = paperBooks.sumOf { it.principal }
    val onlineTotal = onlineBooks.sumOf { it.principal }

    // Dự kiến nhận (gốc + lãi) theo tháng/năm đáo hạn, chỉ tính sổ đang gửi
    val now = LocalDate.now()
    val thisMonth = YearMonth.from(now)
    val nextMonth = thisMonth.plusMonths(1)
    fun matMonth(b: SavingsBook) = YearMonth.from(LocalDate.ofEpochDay(b.maturityDate))
    val monthBooks = active.filter { matMonth(it) == thisMonth }
    val nextMonthBooks = active.filter { matMonth(it) == nextMonth }
    val yearBooks = active.filter { matMonth(it).year == now.year }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Thống kê") },
                actions = {
                    IconButton(onClick = { show = !show }) {
                        Icon(
                            painterResource(
                                if (show) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                            ),
                            contentDescription = if (show) "Ẩn số tiền" else "Hiện số tiền"
                        )
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard("Tổng gốc", if (show) Fmt.compact(total) else HIDDEN, Modifier.weight(1f))
                    StatCard("Lãi dự kiến", if (show) Fmt.compact(interest) else HIDDEN, Modifier.weight(1f))
                    StatCard("Số sổ", "${active.size}", Modifier.weight(1f))
                }
            }

            if (total > 0) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Sổ giấy và sổ online",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Chỉ tính sổ đang gửi (chưa tất toán)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(12.dp))
                            // thanh tỷ lệ
                            Row(
                                Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                            ) {
                                if (paperTotal > 0) {
                                    Box(Modifier.weight(paperTotal.toFloat()).fillMaxHeight().background(PAPER_COLOR))
                                }
                                if (onlineTotal > 0) {
                                    Box(Modifier.weight(onlineTotal.toFloat()).fillMaxHeight().background(ONLINE_COLOR))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            TypeRow(
                                PAPER_COLOR, BookType.PAPER.label, paperBooks.size,
                                if (show) Fmt.money(paperTotal) else HIDDEN,
                                Fmt.percent(paperTotal, total)
                            )
                            Spacer(Modifier.height(8.dp))
                            TypeRow(
                                ONLINE_COLOR, BookType.ONLINE.label, onlineBooks.size,
                                if (show) Fmt.money(onlineTotal) else HIDDEN,
                                Fmt.percent(onlineTotal, total)
                            )
                        }
                    }
                }
            }

            if (active.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column {
                                Text(
                                    "Dự kiến nhận khi đến hạn (gốc + lãi)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Tính theo ngày đáo hạn của các sổ đang gửi",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            MaturityRow(
                                "Tháng này (${String.format("%02d/%d", thisMonth.monthValue, thisMonth.year)})",
                                monthBooks, show
                            )
                            MaturityRow(
                                "Tháng sau (${String.format("%02d/%d", nextMonth.monthValue, nextMonth.year)})",
                                nextMonthBooks, show
                            )
                            MaturityRow("Cả năm ${now.year}", yearBooks, show)

                            // Dòng tổng hợp nổi bật: toàn bộ gốc đang gửi + toàn bộ lãi dự kiến đến khi tất toán
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    "Số tiền dự kiến có được",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "= tổng gốc các sổ đang gửi + tổng lãi dự kiến đến khi tất toán",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    if (show) Fmt.money(total + interest) else HIDDEN,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (show) {
                                    Text(
                                        "Gốc ${Fmt.money(total)} + lãi ${Fmt.money(interest)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (data.isEmpty()) {
                item {
                    Text(
                        "Chưa có dữ liệu để thống kê. Hãy thêm sổ tiết kiệm đang gửi.",
                        Modifier.padding(8.dp)
                    )
                }
            } else {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Số tiền gửi theo ngân hàng",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Chỉ tính sổ đang gửi (chưa tất toán)",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(12.dp))
                            BarChart(data, maxV, show)
                        }
                    }
                }
                item {
                    Text(
                        "Chi tiết",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                itemsIndexed(data) { i, d ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(14.dp)
                                    .background(chartColors[i % chartColors.size], CircleShape)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${i + 1}. ${d.name}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${d.count} sổ • ${Fmt.percent(d.total, total)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                if (show) Fmt.money(d.total) else HIDDEN,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BarChart(data: List<BankTotal>, maxV: Long, show: Boolean) {
    val chartH = 200.dp
    val labelH = 24.dp
    val barAreaH = chartH - labelH
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Box(Modifier.fillMaxWidth()) {
        // đường kẻ ngang làm nền
        Canvas(Modifier.fillMaxWidth().height(chartH)) {
            val areaH = barAreaH.toPx()
            val bottom = size.height
            for (i in 0..4) {
                val y = bottom - areaH * i / 4f
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = if (i == 0) 2f else 1f
                )
            }
        }

        // các cột (cuộn ngang khi có nhiều ngân hàng)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            data.forEachIndexed { i, d ->
                val ratio = d.total.toFloat() / maxV.toFloat()
                val barH = (barAreaH.value * ratio).coerceAtLeast(4f).dp
                Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth().height(chartH),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (show) Fmt.compact(d.total) else "***",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            Box(
                                Modifier.width(36.dp).height(barH).background(
                                    chartColors[i % chartColors.size],
                                    RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                                )
                            )
                        }
                    }
                    Text(
                        d.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TypeRow(color: Color, label: String, count: Int, amount: String, percent: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(color, CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text("$count sổ", style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, fontWeight = FontWeight.Bold)
            Text(percent, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MaturityRow(label: String, books: List<SavingsBook>, show: Boolean) {
    val principal = books.sumOf { it.principal }
    val interest = books.sumOf { it.expectedInterest }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                "${books.size} sổ đến hạn" +
                    if (show && books.isNotEmpty())
                        " • gốc ${Fmt.money(principal)} + lãi ${Fmt.money(interest)}"
                    else "",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (show) Fmt.money(principal + interest) else HIDDEN,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
