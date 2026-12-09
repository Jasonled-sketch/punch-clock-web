package com.voicekey.app.core

/**
 * 確認詞（取代密碼）：重要指令（開鐵門）在句子頭或尾加上確認詞，例如「打開A館鐵門確定」「確定打開A館鐵門確定」，
 * 代表這句話是講清楚、講完的，不用再問、也不用再等。比對時用讀音，語音把「確定」聽成「卻定」也認得。
 */
object Confirm {
    private fun sounds(s: String): List<String> = s.map { ch ->
        Phonetic.tokens(ch.toString()).firstOrNull()?.takeIf { !it.startsWith("@") }?.let(Phonetic::canon) ?: ch.toString()
    }

    private fun same(a: String, word: String): Boolean = a == word || sounds(a) == sounds(word)

    /** 句子頭或尾帶了確認詞 → (拿掉確認詞的句子, true)；沒帶 → (原句, false)。 */
    fun strip(text: String, word: String): Pair<String, Boolean> {
        val w = Sound.clean(word)
        if (w.isEmpty()) return text to false
        var t = Sound.clean(text)
        var hit = false
        repeat(2) {
            if (t.length > w.length && same(t.takeLast(w.length), w)) { t = t.dropLast(w.length); hit = true }
            if (t.length > w.length && same(t.take(w.length), w)) { t = t.drop(w.length); hit = true }
        }
        return if (hit) t to true else text to false
    }

    /** 整句就是確認詞本身（聽成同音字也算），例如被問「要開鐵門嗎」時回「確定」。 */
    fun isWord(text: String, word: String): Boolean {
        val w = Sound.clean(word)
        val t = Sound.clean(text)
        return w.isNotEmpty() && t.length == w.length && same(t, w)
    }

    /** 一邊聽一邊看：句尾已經出現確認詞＝講完了，可以馬上收工，不用等辨識引擎判斷安靜。 */
    fun endsWithWord(partial: String, word: String): Boolean {
        val w = Sound.clean(word)
        val t = Sound.clean(partial)
        return w.isNotEmpty() && t.length >= w.length + 2 && same(t.takeLast(w.length), w)
    }
}
