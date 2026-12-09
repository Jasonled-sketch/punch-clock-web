package com.voicekey.app.core

/** 「確定／取消」與口說密碼的判讀。 */
object Spoken {
    private val NO = listOf(
        "取消", "不要", "不用", "不是", "不對", "不行", "算了", "否", "停", "no", "cancel",
        // 12-09 審查：「我不確定」以前被當成「確定」→ 會開門
        "不確定", "不確認", "不好", "等一下", "等等", "先不", "不太", "不知道", "不一定",
    )
    /** 開鐵門這類指令的確認：只收「整句就是一個肯定的短詞」，不收句子裡剛好有「好」「要」「對」的。 */
    private val SHORT_YES = setOf("好", "好的", "好啊", "對", "對的", "是", "是的", "確定", "確認", "可以", "要", "沒錯", "ok", "okay", "yes")
    private val FILLER = Regex("[\\s，。,.!！?？、~～啊啦喔哦吧耶]+")
    private val YES = listOf("確定", "確認", "沒錯", "沒問題", "可以", "執行", "是", "對", "好", "要", "行", "yes", "ok", "okay")
    private val YES_SOUND = listOf(listOf("que", "din"), listOf("que", "len"))

    private val NUMERAL = mapOf(
        '零' to '0', '〇' to '0', '洞' to '0',
        '一' to '1', '壹' to '1', '么' to '1', '幺' to '1',
        '二' to '2', '貳' to '2', '兩' to '2', '两' to '2',
        '三' to '3', '參' to '3', '叁' to '3',
        '四' to '4', '肆' to '4',
        '五' to '5', '伍' to '5',
        '六' to '6', '陸' to '6',
        '七' to '7', '柒' to '7',
        '八' to '8', '捌' to '8',
        '九' to '9', '玖' to '9',
    )

    fun isNo(candidates: List<String>): Boolean =
        candidates.any { c -> NO.any { c.lowercase().contains(it) } }

    fun isYes(candidates: List<String>): Boolean {
        if (isNo(candidates)) return false
        return candidates.any { c ->
            val low = c.lowercase()
            if (YES.any { low.contains(it) }) return@any true
            val canon = Phonetic.tokens(c).map(Phonetic::canon)
            YES_SOUND.any { containsRun(canon, it) }
        }
    }

    /**
     * 開鐵門這類指令的「要不要做」：比一般的「好／對」嚴格。
     * word 有設（確認詞模式）＝整句只能是確認詞本身（聽成同音字也算）；沒設＝整句只能是一個肯定的短詞。
     * 只看前兩個候選；有任何否定的字就是不要。
     */
    fun gateYes(candidates: List<String>, word: String): Boolean {
        if (candidates.isEmpty() || isNo(candidates)) return false
        return candidates.take(2).any { c ->
            val t = FILLER.replace(c.lowercase(), "")
            if (t.isEmpty()) return@any false
            if (word.isNotBlank()) {
                if (Confirm.isWord(t, word)) return@any true
                val (rest, hit) = Confirm.strip(t, word)
                hit && FILLER.replace(rest, "").let { it.isEmpty() || it in SHORT_YES || Confirm.isWord(it, word) }
            } else {
                t in SHORT_YES
            }
        }
    }

    /**
     * 要送去雲端（問答、行事曆）或寫進紀錄的文字：把口說密碼拿掉。
     * 除了跟設定一模一樣的字，數字密碼聽成「一二三四」「1 2 3 4」這類寫法也要認得出來。
     */
    fun stripSecret(text: String, secret: String): String {
        val s = secret.trim()
        if (s.isEmpty()) return text
        var t = text.replace(s, "")
        val want = digits(s)
        if (want.length >= 3) t = DIGIT_RUN.replace(t) { m -> if (digits(m.value).contains(want)) "" else m.value }
        return t.replace(Regex("\\s{2,}"), " ").trim()
    }

    /** 從一句話裡挑出數字，例如「密碼是一二三四」→ "1234"。 */
    fun digits(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            when {
                ch in '0'..'9' -> sb.append(ch)
                ch in '０'..'９' -> sb.append('0' + (ch - '０'))
                else -> NUMERAL[ch]?.let(sb::append)
            }
        }
        return sb.toString()
    }

    fun secretMatches(candidates: List<String>, secret: String): Boolean {
        val s = secret.trim()
        if (s.isEmpty()) return false
        val want = Phonetic.tokens(s).map(Phonetic::canon)
        if (want.isEmpty()) return false
        val numeric = s.all { it in '0'..'9' }
        return candidates.any { c ->
            if (numeric && digits(c) == s) return@any true
            val got = Phonetic.tokens(c).map(Phonetic::canon)
            if (numeric) got == want else containsRun(got, want)
        }
    }

    enum class Inline { NONE, MATCH, WRONG }

    /**
     * 指令和密碼一口氣說完（「開A館鐵門一二三四」）時，檢查句尾有沒有帶對的密碼。
     * WRONG＝句子裡有一串數字但不對，要算一次說錯，免得有人用這個方式無限猜。
     */
    fun inlineSecret(candidates: List<String>, secret: String): Inline {
        val s = secret.trim()
        if (s.isEmpty()) return Inline.NONE
        if (!s.all { it in '0'..'9' }) {
            return if (secretMatches(candidates, s)) Inline.MATCH else Inline.NONE
        }
        val all = candidates.map(::digits)
        return when {
            all.any { it.endsWith(s) } -> Inline.MATCH
            all.any { it.length >= 3 } -> Inline.WRONG
            else -> Inline.NONE
        }
    }

    private val DIGIT_RUN = Regex("(?:[0-9０-９零〇一二三四五六七八九兩两壹貳參肆伍陸柒捌玖幺么洞]\\s*){3,}")

    /** 顯示在畫面或寫進紀錄前，把密碼和成串數字遮掉。 */
    fun redact(text: String, secret: String): String {
        var t = text
        if (secret.isNotBlank()) t = t.replace(secret.trim(), "●●●●")
        return DIGIT_RUN.replace(t, "●●●●")
    }

    private fun containsRun(hay: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || hay.size < needle.size) return false
        for (i in 0..hay.size - needle.size) {
            var ok = true
            for (j in needle.indices) if (hay[i + j] != needle[j]) { ok = false; break }
            if (ok) return true
        }
        return false
    }
}
