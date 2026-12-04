package com.voicekey.app.actions

import com.voicekey.app.core.CalCode
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 說一句話直接排進公司行事曆（伺服器那邊用 AI 整理、判斷放公司還是個人本、直接存）。
 * 連線碼只存在這支手機；每次請求帶在 Authorization 標頭裡。
 */
object CalVoice {
    data class Reply(val ok: Boolean, val message: String)

    data class Added(
        val ok: Boolean,
        val error: String = "",
        val say: String = "",
        val card: String = "",
        val id: String = "",
        val undoMin: Int = 15,
    )

    /** 只有測試版會設：改連模擬器上的假伺服器（例如 http://10.0.2.2:8765/cal/api/voice）。 */
    @Volatile
    var testBase: String? = null

    private class Res(val code: Int, val json: JSONObject?)

    private fun call(link: CalCode.Link, method: String, path: String, body: JSONObject?): Res {
        val conn = URL((testBase ?: link.base) + path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            // AI 整理要幾秒，給寬一點
            conn.readTimeout = 40_000
            conn.requestMethod = method
            conn.setRequestProperty("Authorization", "Bearer ${link.token}")
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val text = runCatching { (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull().orEmpty()
            return Res(code, runCatching { JSONObject(text) }.getOrNull())
        } finally {
            conn.disconnect()
        }
    }

    private fun errorOf(r: Res): String {
        val server = r.json?.optString("error").orEmpty()
        return when {
            server.isNotBlank() -> server
            r.code == 401 -> "行事曆連線碼不對或已經作廢，請到設定頁重新貼上"
            r.code == 404 -> "行事曆主機還沒有這個功能，等更新好再試"
            r.code >= 500 -> "行事曆主機暫時有狀況（${r.code}），等一下再試"
            else -> "行事曆回了錯誤（${r.code}）"
        }
    }

    /** 設定頁「檢查並儲存」：確認碼能用、連到誰的行事曆。 */
    fun ping(link: CalCode.Link): Reply = try {
        val r = call(link, "GET", "/ping", null)
        if (r.code == 200) Reply(true, "已連上 ${r.json?.optString("name").orEmpty().ifBlank { "你" }} 的行事曆")
        else Reply(false, errorOf(r))
    } catch (e: IOException) {
        Reply(false, "網路不通，連不到行事曆")
    } catch (e: Exception) {
        Reply(false, "連不到行事曆（${e.javaClass.simpleName}）")
    }

    /** calendar＝「公司」「個人」或空字串（讓 AI 判斷）。 */
    fun add(link: CalCode.Link, text: String, calendar: String): Added = try {
        val body = JSONObject().put("text", text).put("calendar", calendar)
        val r = call(link, "POST", "/event", body)
        val j = r.json
        if (r.code != 200 || j == null || !j.optBoolean("ok")) {
            Added(false, error = errorOf(r))
        } else {
            val e = j.optJSONObject("event") ?: JSONObject()
            val which = j.optString("calendar").ifBlank { "公司" }
            val ev = CalCode.Ev(
                title = e.optString("title"),
                startDate = e.optString("start_date"),
                endDate = e.optString("end_date"),
                allDay = e.optBoolean("all_day", true),
                startTime = e.optString("start_time"),
                endTime = e.optString("end_time"),
                location = e.optString("location"),
                category = e.optString("category"),
                note = e.optString("note"),
            )
            Added(
                ok = true,
                say = j.optString("say").ifBlank { "好，記好了" },
                card = CalCode.card(which, ev),
                id = e.optString("id"),
                undoMin = j.optInt("undo_min", 15),
            )
        }
    } catch (e: IOException) {
        Added(false, error = "網路不通，沒有記到行事曆")
    } catch (e: Exception) {
        Added(false, error = "記到行事曆失敗（${e.javaClass.simpleName}）")
    }

    fun undo(link: CalCode.Link, id: String): Reply = try {
        val r = call(link, "POST", "/undo", JSONObject().put("id", id))
        if (r.code == 200) Reply(true, "好，剛剛那筆取消了") else Reply(false, errorOf(r))
    } catch (e: IOException) {
        Reply(false, "網路不通，沒有取消成功，請到行事曆刪掉")
    } catch (e: Exception) {
        Reply(false, "取消失敗（${e.javaClass.simpleName}），請到行事曆刪掉")
    }
}
