package com.example.savingsbook

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val vi = Locale("vi", "VN")
    private val nf = NumberFormat.getInstance(vi)
    private val df = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun money(v: Long): String = nf.format(v) + "đ"
    fun date(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(df)

    private val dtf = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    fun dateTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(dtf)

    private fun trim(x: Double, unit: String): String {
        var t = String.format(vi, "%.1f", x)
        if (t.endsWith(",0") || t.endsWith(".0")) t = t.dropLast(2)
        return "$t $unit"
    }

    /** Dạng ngắn gọn cho biểu đồ: 1,5 tỷ / 250 tr / 900.000đ */
    fun compact(v: Long): String = when {
        v >= 1_000_000_000L -> trim(v / 1e9, "tỷ")
        v >= 1_000_000L -> trim(v / 1e6, "tr")
        else -> money(v)
    }

    fun percent(part: Long, total: Long): String =
        if (total <= 0) "0%" else String.format(vi, "%.1f%%", part * 100.0 / total)
}
