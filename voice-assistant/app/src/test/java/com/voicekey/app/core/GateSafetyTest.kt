package com.voicekey.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12-09 AI 團隊審查：開鐵門這類指令的確認要嚴格；密碼不能跟著文字送出去。 */
class GateSafetyTest {
    @Test fun notSureIsNotYes() {
        // 以前「我不確定」「是嗎」「要等一下」都被當成「是」→ 會開門
        for (h in listOf("我不確定", "不確定", "是嗎", "要等一下", "好像不太對", "等等", "先不要", "不知道")) {
            assertFalse(h, Spoken.gateYes(listOf(h), "確定"))
            assertFalse(h, Spoken.gateYes(listOf(h), ""))
        }
        assertTrue(Spoken.isNo(listOf("我不確定")))
        assertFalse(Spoken.isYes(listOf("我不確定")))
    }

    @Test fun gateNeedsTheConfirmWordItself() {
        assertTrue(Spoken.gateYes(listOf("確定"), "確定"))
        assertTrue(Spoken.gateYes(listOf("卻定"), "確定"))          // 聽成同音字
        assertTrue(Spoken.gateYes(listOf("確定。"), "確定"))
        assertTrue(Spoken.gateYes(listOf("好確定"), "確定"))
        assertTrue(Spoken.gateYes(listOf("呼叫"), "呼叫"))
        // 確認詞模式下，一般的「好」「對」不算（電視、旁邊的人隨口一句就會開門）
        assertFalse(Spoken.gateYes(listOf("好"), "確定"))
        assertFalse(Spoken.gateYes(listOf("對啊"), "呼叫"))
        // 句子裡剛好有確認詞也不算：整句要就是確認詞
        assertFalse(Spoken.gateYes(listOf("我確定要去吃飯了"), "確定"))
        assertFalse(Spoken.gateYes(listOf("要開鐵門嗎要的話請說確定"), "確定"))   // 聽到自己唸的問題
        // 沒設確認詞（密碼模式下的確認）：整句是一個肯定短詞才算
        assertTrue(Spoken.gateYes(listOf("好"), ""))
        assertTrue(Spoken.gateYes(listOf("對的"), ""))
        assertFalse(Spoken.gateYes(listOf("好像是吧我也不知道"), ""))
        assertFalse(Spoken.gateYes(emptyList(), "確定"))
    }

    @Test fun passwordNeverLeavesInText() {
        assertEquals("請幫我查金價", Spoken.stripSecret("請幫我查金價", "1234"))
        assertEquals("開鐵門", Spoken.stripSecret("開鐵門 1234", "1234"))
        assertEquals("開鐵門", Spoken.stripSecret("開鐵門一二三四", "1234"))
        assertEquals("開鐵門", Spoken.stripSecret("開鐵門 1 2 3 4", "1234"))
        assertFalse(Spoken.stripSecret("明天跟王董吃飯 密碼是一二三四", "1234").contains("一二三四"))
        // 不相干的數字留著（例如電話、金額）
        assertEquals("打給0912-888-777", Spoken.stripSecret("打給0912-888-777", "1234"))
        assertEquals("芝麻開門以後", Spoken.stripSecret("芝麻開門以後", ""))
        assertEquals("以後", Spoken.stripSecret("芝麻開門以後", "芝麻開門"))
    }
}
