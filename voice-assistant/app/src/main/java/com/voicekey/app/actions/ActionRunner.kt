package com.voicekey.app.actions

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.ClipData
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import com.voicekey.app.core.ActionType
import com.voicekey.app.core.Channel
import com.voicekey.app.core.Command
import com.voicekey.app.core.Generic
import com.voicekey.app.core.Parsed
import com.voicekey.app.data.Store
import com.voicekey.app.line.LineCallService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class Outcome(val ok: Boolean, val message: String)

object ActionRunner {

    /** 會跳去別的 App 的動作，要先把話說完再執行，免得語音蓋到通話。 */
    fun leavesApp(p: Parsed): Boolean = when (p) {
        is Parsed.Run -> p.command.type != ActionType.WEBHOOK
        is Parsed.Call, is Parsed.Open, is Parsed.Navigate, is Parsed.Schedule, is Parsed.Keep -> true
        is Parsed.Media -> p.kind == "play"
        is Parsed.Unknown -> false
    }

    /** 需要先解鎖手機才做得到的動作。 */
    fun needsUnlock(p: Parsed): Boolean = when (p) {
        // 12-09 審查：鐵門（呼叫網址）一律要先解鎖——鎖著的手機誰都能對它講話
        is Parsed.Run -> true
        is Parsed.Call -> p.channel == Channel.LINE
        is Parsed.Open, is Parsed.Navigate, is Parsed.Schedule, is Parsed.Keep -> true
        is Parsed.Media -> false
        is Parsed.Unknown -> false
    }

    /** shot＝叫出助理那一刻的畫面（只有登記行程會用到）。 */
    suspend fun run(activity: Activity, p: Parsed, shot: Bitmap? = null): Outcome = when (p) {
        is Parsed.Run -> runCommand(activity, p.command)
        is Parsed.Call ->
            if (p.channel == Channel.LINE) lineCall(activity, p.contact.lineName.ifBlank { p.contact.name })
            else phoneCall(activity, p.contact.phone)
        is Parsed.Open -> Generic.kindOf(p.app.pkg)?.let { openKind(activity, it) } ?: openApp(activity, p.app.pkg)
        is Parsed.Media -> media(activity, p.kind)
        is Parsed.Navigate -> navigate(activity, p)
        is Parsed.Schedule -> toCalendar(activity, p.detail, hintOf(p), shot)
        is Parsed.Keep -> toCalendar(activity, p.detail, "#知識庫", shot)
        is Parsed.Unknown -> Outcome(false, "聽不懂")
    }

    /** 行事曆認得的指示字：說了個人／公司，表單就先選好那一本。 */
    private fun hintOf(p: Parsed.Schedule): String = when (p.calendar) {
        "個人" -> "#個人"
        "公司" -> "#公司"
        else -> ""
    }

    /** 交給行事曆（登記行程／存知識庫）會不會成功，在說「好」之前先看得出來的問題。null＝沒問題。 */
    fun calendarProblem(activity: Activity, detail: String, shot: Bitmap?): String? {
        val useShot = detail.length < 4
        if (useShot && shot == null) {
            return "我沒有拿到畫面。請在那個畫面上長按側鍵再說一次，或是直接把內容說出來"
        }
        if (Store.calendarTarget(activity, if (useShot) "image/jpeg" else "text/plain") == null) {
            return "手機上找不到公司行事曆。請先用瀏覽器打開公司行事曆，選「安裝到手機桌面」"
        }
        return null
    }

    /**
     * 交給公司行事曆原本就有的「截圖排行程」：它會用 AI 讀出日期時間地點、把新增表單填好，人看過再按儲存。
     * 這裡不直接寫進行事曆，所以不會有說錯就登記錯的問題。
     * hint＝#個人／#公司（先選好那一本）或 #知識庫（存進知識庫，不排行程）。
     */
    private suspend fun toCalendar(activity: Activity, detail: String, hint: String, shot: Bitmap?): Outcome {
        calendarProblem(activity, detail, shot)?.let { return Outcome(false, it) }
        val useShot = detail.length < 4
        val intent = Intent(Intent.ACTION_SEND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (useShot) {
            val uri = try {
                withContext(Dispatchers.IO) {
                    val dir = File(activity.cacheDir, "shots").apply { mkdirs() }
                    val f = File(dir, "screen.jpg")
                    f.outputStream().use { shot!!.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                    FileProvider.getUriForFile(activity, activity.packageName + ".files", f)
                }
            } catch (e: Exception) {
                Store.log(activity, "存截圖失敗：${e.message}")
                return Outcome(false, "畫面沒有存成功，請再試一次")
            }
            intent.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
            if (hint.isNotEmpty()) intent.putExtra(Intent.EXTRA_TEXT, hint)
            intent.clipData = ClipData.newRawUri("screen", uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.component = Store.calendarTarget(activity, "image/jpeg")
        } else {
            intent.setType("text/plain").putExtra(Intent.EXTRA_TEXT, if (hint.isEmpty()) detail else "$detail $hint")
            intent.component = Store.calendarTarget(activity, "text/plain")
        }
        return if (runCatching { activity.startActivity(intent) }.isSuccess) Outcome(true, "")
        else Outcome(false, "打不開公司行事曆")
    }

    private val MUSIC_APPS = listOf(
        "com.sec.android.app.music", "com.google.android.apps.youtube.music", "com.spotify.music",
        "com.skysoft.kkbox.android", "com.apple.android.music", "com.amazon.mp3", "com.google.android.youtube",
    )

    /** 開手機預設的那一種 App（音樂、相機、地圖…）。 */
    private fun openKind(activity: Activity, kind: String): Outcome {
        fun byCategory(cat: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat)
        val intent: Intent = when (kind) {
            "music" -> byCategory(Intent.CATEGORY_APP_MUSIC)
            "camera" -> Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "gallery" -> byCategory(Intent.CATEGORY_APP_GALLERY)
            "maps" -> byCategory(Intent.CATEGORY_APP_MAPS)
            "browser" -> byCategory(Intent.CATEGORY_APP_BROWSER)
            "calculator" -> byCategory(Intent.CATEGORY_APP_CALCULATOR)
            "contacts" -> byCategory(Intent.CATEGORY_APP_CONTACTS)
            "dialer" -> Intent(Intent.ACTION_DIAL)
            "messages" -> byCategory(Intent.CATEGORY_APP_MESSAGING)
            "email" -> byCategory(Intent.CATEGORY_APP_EMAIL)
            "clock" -> Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
            "settings" -> Intent(android.provider.Settings.ACTION_SETTINGS)
            "files" -> if (android.os.Build.VERSION.SDK_INT >= 29) byCategory(Intent.CATEGORY_APP_FILES) else Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
            else -> return Outcome(false, "不知道要開哪一種 App")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { activity.startActivity(intent) }.isSuccess) return Outcome(true, "")
        // 手機沒有指定預設的那一種：音樂退而求其次，開手機裡有裝的常見播放器
        if (kind == "music") {
            for (pkg in MUSIC_APPS) {
                val li = activity.packageManager.getLaunchIntentForPackage(pkg) ?: continue
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { activity.startActivity(li) }.isSuccess) return Outcome(true, "")
            }
        }
        return Outcome(false, "手機裡找不到可以開的 App，請到設定頁新增一個「打開 App」的指令指定要開哪一個")
    }

    /** 播放／暫停／上下首：送媒體按鍵給手機，上次在放的那個播放器會接手。 */
    private fun media(activity: Activity, kind: String): Outcome {
        val code = when (kind) {
            "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "pause" -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
        }
        val ok = runCatching {
            val am = activity.getSystemService(android.media.AudioManager::class.java)
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
            am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
        }.isSuccess
        if (!ok) return Outcome(false, "送不出播放指令")
        // 「播放音樂」但沒有播放器在背景：順便把音樂 App 開起來
        return if (kind == "play") openKind(activity, "music").let { Outcome(true, "") } else Outcome(true, "好，" + Generic.mediaLabel(kind))
    }

    private const val MAPS = "com.google.android.apps.maps"

    private fun navigate(activity: Activity, p: Parsed.Navigate): Outcome {
        val place = p.place
        if (place != null && place.address.isBlank()) {
            return Outcome(false, "還沒有設定${place.name}的地址，請到設定頁的地點填寫")
        }
        val hasMaps = activity.packageManager.getLaunchIntentForPackage(MAPS) != null
        if (p.query.isBlank()) {
            return if (hasMaps) openApp(activity, MAPS) else openUrl(activity, "geo:0,0")
        }
        val q = Uri.encode(p.query.trim())
        val intent = if (hasMaps) {
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q&mode=${p.mode}")).setPackage(MAPS)
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { activity.startActivity(intent) }.isSuccess) Outcome(true, "") else Outcome(false, "打不開地圖")
    }

    private suspend fun runCommand(activity: Activity, c: Command): Outcome = when (c.type) {
        ActionType.WEBHOOK -> webhook(c, allowHttp = (activity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        ActionType.OPEN_APP -> openApp(activity, c.target)
        ActionType.OPEN_URL -> openUrl(activity, c.target)
        ActionType.CALL_PHONE -> phoneCall(activity, c.target)
        ActionType.LINE_CALL -> lineCall(activity, c.target)
    }

    private suspend fun webhook(c: Command, allowHttp: Boolean): Outcome {
        val url = c.target.trim()
        if (url.isEmpty()) return Outcome(false, "${c.name}還沒有設定網址，請到設定頁填寫")
        // 網址＝鑰匙：沒加密的 http 在公共 Wi-Fi 上看得到，正式版只收 https（測試版要連模擬器的假伺服器）
        if (!url.startsWith("https://", ignoreCase = true) && !allowHttp) return Outcome(false, "${c.name}的網址要是 https 開頭才安全，請到設定頁改")
        // 已經送出去就一定做完（畫面被關也不中斷）：不然鐵門開了卻沒紀錄、沒講，人會再講一次
        return withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.requestMethod = if (c.method.equals("POST", true)) "POST" else "GET"
                if (conn.requestMethod == "POST") {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(c.body.toByteArray()) }
                }
                val code = conn.responseCode
                runCatching { (if (code in 200..299) conn.inputStream else conn.errorStream)?.close() }
                conn.disconnect()
                if (code in 200..299) Outcome(true, "好了，${c.name}，已經送出囉")
                else Outcome(false, "不好意思，${c.name}沒有成功，伺服器回應 $code")
            } catch (e: Exception) {
                Outcome(false, "不好意思，${c.name}沒有成功，可能是網路不通或網址有誤")
            }
        }
    }

    private fun openApp(activity: Activity, pkg: String): Outcome {
        val intent = activity.packageManager.getLaunchIntentForPackage(pkg.trim())
            ?: return Outcome(false, "手機裡找不到這個 App")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { activity.startActivity(intent) }.isSuccess) Outcome(true, "") else Outcome(false, "打不開這個 App")
    }

    private fun openUrl(activity: Activity, url: String): Outcome {
        if (url.isBlank()) return Outcome(false, "還沒有設定連結")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { activity.startActivity(intent) }.isSuccess) Outcome(true, "") else Outcome(false, "打不開這個連結")
    }

    private fun phoneCall(activity: Activity, number: String): Outcome {
        val num = number.filter { it.isDigit() || it == '+' || it == '#' || it == '*' }
        if (num.isEmpty()) return Outcome(false, "這位聯絡人沒有設定電話號碼")
        val granted = activity.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { activity.startActivity(intent) }.isSuccess) Outcome(true, "") else Outcome(false, "無法撥號")
    }

    private fun lineCall(activity: Activity, lineName: String): Outcome {
        if (lineName.isBlank()) return Outcome(false, "這位聯絡人沒有設定 LINE 名稱")
        val service = LineCallService.instance
            ?: return Outcome(false, "LINE 通話功能還沒開啟，請到設定頁開啟無障礙權限")
        if (activity.packageManager.getLaunchIntentForPackage(LineCallService.LINE_PKG) == null) {
            return Outcome(false, "手機沒有安裝 LINE")
        }
        service.startCall(lineName)
        if (!LineCallService.launchLine(activity)) return Outcome(false, "打不開 LINE")
        Store.log(activity, "已交給 LINE 通話服務")
        return Outcome(true, "")
    }
}
