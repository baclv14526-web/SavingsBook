package com.example.savingsbook

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val nf = NumberFormat.getInstance(Locale("vi", "VN"))
    private val df = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun money(v: Long): String = nf.format(v) + "đ"
    fun date(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(df)
}
