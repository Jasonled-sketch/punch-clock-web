package com.voicekey.app.core

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 公司行事曆的「語音快捷連線碼」：行事曆頭像選單產生，長這樣 vk_<43 碼>@主機。
 * 這裡只做純邏輯（拆碼、把存好的行程整理成畫面上的幾行字），方便測試。
 */
object CalCode {
    data class Link(val token: String, val base: String)

    /** 存好的一筆（伺服器回來的欄位）。 */
    data class Ev(
        val title: String,
        val startDate: String,
        val endDate: String,
        val allDay: Boolean,
        val startTime: String,
        val endTime: String,
        val location: String,
        val category: String,
        val note: String,
    )

    private val TOKEN = Regex("^vk_[A-Za-z0-9_-]{43}$")
    private val HOST = Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(:[0-9]{1,5})?$")

    /** 貼上的連線碼 → 權杖＋主機；格式不對回 null。只接受 https。 */
    fun parse(raw: String): Link? {
        val t = raw.replace(Regex("\\s+"), "")
        val at = t.lastIndexOf('@')
        if (at <= 0) return null
        val token = t.substring(0, at)
        val host = t.substring(at + 1).removePrefix("https://").trimEnd('/')
        if (!TOKEN.matches(token) || !HOST.matches(host)) return null
        return Link(token, "https://$host/cal/api/voice")
    }

    /** 給人看的：只露出主機和碼的最後 4 個字。 */
    fun describe(link: Link): String = "${link.base.removePrefix("https://").substringBefore('/')}（碼結尾 ${link.token.takeLast(4)}）"

    private const val WEEK = "日一二三四五六"

    private fun day(ymd: String): String = try {
        val d = LocalDate.parse(ymd)
        "${d.monthValue}/${d.dayOfMonth}（${WEEK[d.dayOfWeek.value % 7]}）"
    } catch (e: DateTimeParseException) {
        ymd
    }

    /** 畫面上的確認卡：哪一本、標題、日期時間、地點、標籤、備註。 */
    fun card(which: String, e: Ev): String {
        val lines = mutableListOf("📅 ${which}行事曆", e.title)
        val end = e.endDate.ifBlank { e.startDate }
        var whenText = day(e.startDate) + if (end != e.startDate) "～${day(end)}" else ""
        whenText += when {
            e.allDay || e.startTime.isBlank() -> "　整天"
            e.endTime.isNotBlank() && end == e.startDate -> "　${e.startTime}–${e.endTime}"
            else -> "　${e.startTime}"
        }
        lines += "🕒 $whenText"
        if (e.location.isNotBlank()) lines += "📍 ${e.location}"
        if (e.category.isNotBlank()) lines += "🏷 ${e.category}"
        if (e.note.isNotBlank()) lines += e.note
        return lines.joinToString("\n")
    }

    private val UNDO = listOf("取消", "不要", "不對", "刪掉", "刪除", "撤回", "錯了", "算了")

    /** 存好之後聽到的這句是不是要撤回。 */
    fun wantsUndo(heard: List<String>): Boolean = heard.any { h -> val t = h.trim(); t.isNotEmpty() && t.length <= 12 && UNDO.any { t.contains(it) } }
}
