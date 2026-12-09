package com.voicekey.app.core

/**
 * 匯出設定時把「鑰匙」拿掉：鐵門這類呼叫網址的指令，網址（Webhook）本身就等於鑰匙，
 * 誰拿到網址誰就能開門，所以只留在這支手機，不跟著匯出走（2026-12-07 Jason）。
 */
object ExportSafe {
    /** 匯出用：呼叫網址的指令清空網址和送出內容，其他照舊。 */
    fun strip(c: Config): Config = c.copy(
        commands = c.commands.map { if (it.type == ActionType.WEBHOOK) it.copy(target = "", body = "") else it },
    )

    /** 匯出內容裡還有沒有網址（給畫面提示用）。 */
    fun hasSecrets(c: Config): Boolean = c.commands.any { it.type == ActionType.WEBHOOK && (it.target.isNotBlank() || it.body.isNotBlank()) }

    /**
     * 匯入：匯出檔裡的網址是空的，同一個指令（同 id，找不到就同名稱）手機上原本有網址就留著，
     * 免得匯入一次就把鐵門網址洗掉。
     */
    fun mergeImport(current: Config, incoming: Config): Config = incoming.copy(
        commands = incoming.commands.map { cmd ->
            if (cmd.type != ActionType.WEBHOOK) return@map cmd
            val old = current.commands.firstOrNull { it.id == cmd.id && it.type == ActionType.WEBHOOK }
                ?: current.commands.firstOrNull { it.name == cmd.name && it.type == ActionType.WEBHOOK }
            // 保護只能變嚴、不能被匯入檔放寬（12-09 審查：匯入一個「不用確認」的檔就能拆掉鐵門保護）
            val guard = listOfNotNull(cmd.protection, old?.protection, Protection.CONFIRM).maxBy { it.ordinal }
            when {
                cmd.target.isNotBlank() || old == null -> cmd.copy(protection = guard)
                else -> cmd.copy(target = old.target, method = old.method, body = old.body, protection = guard)
            }
        },
    )
}
