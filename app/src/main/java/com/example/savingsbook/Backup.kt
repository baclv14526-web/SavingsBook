package com.example.savingsbook

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object Backup {
    private const val ENTRY = "data.json"

    fun write(
        ctx: Context, uri: Uri,
        banks: List<Bank>, books: List<SavingsBook>, history: List<HistoryEntry>
    ) {
        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("banks", JSONArray().also { arr ->
                banks.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name)) }
            })
            put("history", JSONArray().also { arr ->
                history.forEach { h ->
                    arr.put(
                        JSONObject()
                            .put("id", h.id).put("time", h.time).put("type", h.type.name)
                            .put("title", h.title).put("detail", h.detail)
                    )
                }
            })
            put("books", JSONArray().also { arr ->
                books.forEach { b ->
                    arr.put(JSONObject().apply {
                        put("id", b.id)
                        put("bankId", b.bankId)
                        put("name", b.name)
                        put("type", b.type.name)
                        put("accountNumber", b.accountNumber)
                        put("principal", b.principal)
                        put("interestRate", b.interestRate)
                        put("termMonths", b.termMonths)
                        put("startDate", b.startDate)
                        put("maturityDate", b.maturityDate)
                        put("note", b.note)
                        put("settled", b.settled)
                        put("deletedAt", b.deletedAt ?: JSONObject.NULL)
                        put("notifiedPre", b.notifiedPre)
                        put("notifiedDue", b.notifiedDue)
                        put("autoRenew", b.autoRenew)
                        put("renewCount", b.renewCount)
                        put("renewHistory", b.renewHistory)
                    })
                }
            })
        }
        val out = ctx.contentResolver.openOutputStream(uri, "w")
            ?: error("Không mở được file để ghi")
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            zip.write(root.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    fun read(ctx: Context, uri: Uri): BackupData {
        val input = ctx.contentResolver.openInputStream(uri) ?: error("Không mở được file")
        var text: String? = null
        ZipInputStream(input).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == ENTRY) {
                    text = zip.readBytes().toString(Charsets.UTF_8)
                    break
                }
                e = zip.nextEntry
            }
        }
        val json = JSONObject(text ?: error("File zip không có $ENTRY"))
        val banks = json.getJSONArray("banks").let { arr ->
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Bank(o.getLong("id"), o.getString("name"))
            }
        }
        val books = json.getJSONArray("books").let { arr ->
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                SavingsBook(
                    id = o.getLong("id"),
                    bankId = o.getLong("bankId"),
                    name = o.getString("name"),
                    type = BookType.valueOf(o.getString("type")),
                    accountNumber = o.optString("accountNumber", ""),
                    principal = o.getLong("principal"),
                    interestRate = o.getDouble("interestRate"),
                    termMonths = o.getInt("termMonths"),
                    startDate = o.getLong("startDate"),
                    maturityDate = o.getLong("maturityDate"),
                    note = o.optString("note", ""),
                    settled = o.optBoolean("settled", false),
                    deletedAt = if (o.isNull("deletedAt")) null else o.getLong("deletedAt"),
                    notifiedPre = o.optBoolean("notifiedPre", false),
                    notifiedDue = o.optBoolean("notifiedDue", false),
                    autoRenew = o.optBoolean("autoRenew", false),
                    renewCount = o.optInt("renewCount", 0),
                    renewHistory = o.optString("renewHistory", "")
                )
            }
        }
        val history = if (json.has("history")) {
            json.getJSONArray("history").let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    val t = HistoryType.from(o.optString("type")) ?: return@mapNotNull null
                    HistoryEntry(
                        id = o.getLong("id"),
                        time = o.getLong("time"),
                        type = t,
                        title = o.getString("title"),
                        detail = o.optString("detail", "")
                    )
                }
            }
        } else null
        return BackupData(banks, books, history)
    }
}
