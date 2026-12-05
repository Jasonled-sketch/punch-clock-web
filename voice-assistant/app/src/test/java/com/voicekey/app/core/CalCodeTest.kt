package com.voicekey.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalCodeTest {
    private val token = "vk_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8S9t0-_x"

    @Test fun parsesTheCodeFromTheCalendar() {
        val l = CalCode.parse("$token@cal.example.com")!!
        assertEquals(token, l.token)
        assertEquals("https://cal.example.com/cal/api/voice", l.base)
        // 複製時多了空白、換行、https:// 也收
        assertEquals(l, CalCode.parse("  $token @ https://cal.example.com/ \n"))
        assertEquals("cal.example.com（碼結尾 -_x）".replace("-_x", token.takeLast(4)), CalCode.describe(l))
    }

    @Test fun rejectsBrokenCodes() {
        assertNull(CalCode.parse(""))
        assertNull(CalCode.parse(token))                              // 沒有主機
        assertNull(CalCode.parse("${token.dropLast(1)}@cal.example.com"))   // 少一個字
        assertNull(CalCode.parse("$token@localhost"))                 // 不是網域
        assertNull(CalCode.parse("$token@cal.example.com/evil?x=1"))  // 帶路徑
        assertNull(CalCode.parse("sk-ant-xxxxx@cal.example.com"))     // 貼錯成別的金鑰
    }

    @Test fun cardShowsWhatWasSaved() {
        val ev = CalCode.Ev("跟王董吃飯", "2026-12-05", "2026-12-05", false, "19:00", "21:00", "岡山羊肉爐", "朋友", "跟：王董")
        assertEquals("📅 個人行事曆\n跟王董吃飯\n🕒 12/5（六）　19:00–21:00\n📍 岡山羊肉爐\n🏷 朋友\n跟：王董", CalCode.card("個人", ev))
        val allDay = CalCode.Ev("台北展覽", "2026-12-07", "2026-12-09", true, "", "", "", "", "")
        assertEquals("📅 公司行事曆\n台北展覽\n🕒 12/7（一）～12/9（三）　整天", CalCode.card("公司", allDay))
    }

    @Test fun undoWords() {
        assertTrue(CalCode.wantsUndo(listOf("取消")))
        assertTrue(CalCode.wantsUndo(listOf("不對 刪掉")))
        assertFalse(CalCode.wantsUndo(emptyList()))
        assertFalse(CalCode.wantsUndo(listOf("好")))
        // 長句子（例如電視聲）不算
        assertFalse(CalCode.wantsUndo(listOf("今天的比賽因為下雨所以取消了改到明天")))
    }

    @Test fun scheduleSentencesKeepTheDetail() {
        val a = Schedule.parse("記到個人行程 明天下午兩點看牙醫")!!
        assertEquals("個人", a.calendar)
        assertEquals("明天下午兩點看牙醫", a.detail)
        val b = Schedule.parse("記行程明天下午兩點去橋頭鳳橋宮估價")!!
        assertEquals("", b.calendar)
        assertEquals("明天下午兩點去橋頭鳳橋宮估價", b.detail)
    }

    @Test fun keyTheScreenIntoTheCalendar() {
        // Jason 12/05：「看這畫面幫我 KEY 行事曆」＝讀畫面、直接存
        for (h in listOf("看這畫面幫我KEY行事曆", "看這個畫面幫我key行事曆", "看這畫面 幫我 Key 行事曆", "幫我把這個畫面K到行事曆", "看這畫面幫我記行事曆")) {
            val a = Schedule.parse(h)
            assertTrue(h, a != null)
            assertEquals(h, "", a!!.detail)
        }
        assertEquals("公司", Schedule.parse("看這畫面幫我key到公司行事曆")!!.calendar)
        assertEquals("個人", Schedule.parse("看這個畫面 key 到我的行事曆")!!.calendar)
        // 有說內容的照舊是口述
        assertEquals("明天下午兩點看牙醫", Schedule.parse("幫我key行事曆明天下午兩點看牙醫")!!.detail)
        // 打開行事曆是開 App，不是登記
        assertNull(Schedule.parse("打開行事曆"))
    }
}
