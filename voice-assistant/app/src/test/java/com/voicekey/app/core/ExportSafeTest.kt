package com.voicekey.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSafeTest {
    private val gateA = Command("a", "打開A館鐵門", listOf("打開A館鐵門"), ActionType.WEBHOOK, "https://hook.example/aaa", "POST", "{\"k\":1}", Protection.PASSWORD)
    private val gateB = Command("b", "打開B館鐵門", listOf("打開B館鐵門"), ActionType.WEBHOOK, "https://hook.example/bbb")
    private val line = Command("c", "開 LINE", listOf("開賴"), ActionType.OPEN_APP, "jp.naver.line.android")
    private val cfg = Config(listOf(gateA, gateB, line), emptyList(), emptyList())

    @Test fun exportHasNoGateUrls() {
        // Jason 12-07：鐵門網址＝鑰匙，匯出設定不能帶出去
        val out = ExportSafe.strip(cfg)
        assertTrue(ExportSafe.hasSecrets(cfg))
        assertFalse(ExportSafe.hasSecrets(out))
        out.commands.filter { it.type == ActionType.WEBHOOK }.forEach {
            assertEquals("", it.target)
            assertEquals("", it.body)
        }
        // 其他指令、名稱、說法、保護方式照舊
        assertEquals(cfg.commands.map { it.name }, out.commands.map { it.name })
        assertEquals(Protection.PASSWORD, out.commands[0].protection)
        assertEquals("jp.naver.line.android", out.commands[2].target)
    }

    @Test fun importKeepsUrlsAlreadyOnThePhone() {
        val exported = ExportSafe.strip(cfg)
        // 同 id 留原網址；換了 id 但同名稱也留；手機上沒有的就保持空的
        val renamedId = exported.copy(commands = exported.commands.map { if (it.id == "b") it.copy(id = "b2") else it } +
            Command("d", "打開岡山倉鐵門", listOf("打開岡山倉鐵門"), ActionType.WEBHOOK, ""))
        val merged = ExportSafe.mergeImport(cfg, renamedId)
        assertEquals("https://hook.example/aaa", merged.commands.first { it.id == "a" }.target)
        assertEquals("POST", merged.commands.first { it.id == "a" }.method)
        assertEquals("https://hook.example/bbb", merged.commands.first { it.id == "b2" }.target)
        assertEquals("", merged.commands.first { it.id == "d" }.target)
        // 匯入檔自己有網址（舊版匯出的）就用匯入檔的
        val withUrl = Config(listOf(gateA.copy(target = "https://hook.example/new")), emptyList(), emptyList())
        assertEquals("https://hook.example/new", ExportSafe.mergeImport(cfg, withUrl).commands[0].target)
    }

    @Test fun importCannotLowerGateProtection() {
        // 12-09 審查：匯入檔把鐵門改成「不用確認」，不能真的把保護拆掉
        val loosened = Config(listOf(gateA.copy(target = "", protection = Protection.NONE), gateB.copy(target = "", protection = Protection.NONE)), emptyList(), emptyList())
        val merged = ExportSafe.mergeImport(cfg, loosened)
        assertEquals(Protection.PASSWORD, merged.commands.first { it.id == "a" }.protection)   // 手機上原本是密碼 → 留密碼
        assertEquals(Protection.CONFIRM, merged.commands.first { it.id == "b" }.protection)    // 鐵門最少要確認
        assertEquals("https://hook.example/aaa", merged.commands.first { it.id == "a" }.target)
    }
}
