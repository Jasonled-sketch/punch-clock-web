# 語音快捷（安卓語音指令 App）

長按側鍵或點桌面圖示 → 說指令 → 直接執行。只在「自己的指令、聯絡人、手機裡的 App」中挑最像的一個，
並用讀音比對，所以語音辨識聽成同音字時仍然對得上。

## 能做的事

| 說法 | 動作 |
|---|---|
| 「用賴打給小關」「打給小關」 | 開 LINE、搜尋好友、按語音通話（需開啟無障礙服務） |
| 「打電話給小關」 | 直接撥電話 |
| 「開鐵門」 | 呼叫設定好的網址（易微聯 Webhook 等），一定要先解鎖手機、一定要確認（確認詞或口說密碼） |
| 「打開相機」「打開賴」 | 開啟 App |
| 「導航回公司」「導航到高雄車站」 | 開地圖導航（存過的地點或臨時說的地名） |
| 「幫我登記行程，個人」「存到知識庫」 | 把當下畫面或說的內容交給公司行事曆 |
| 「記行程，明天下午兩點去橋頭估價」 | 貼了行事曆連線碼後：AI 整理好直接存進公司或個人行事曆，唸一句確認；說「取消」可撤回 |
| 「看這畫面幫我 KEY 行事曆」 | 讀叫出助理那一刻的畫面（例如 LINE 約時間），直接存進行事曆 |
| 「打開A館鐵門，確定」 | 句尾說確認詞就馬上執行（取代密碼；沒說會問一次） |
| 「請問這週黃金一錢多少錢」 | 不是指令的問題交給 Claude 回答，需要時會上網查（要在設定頁貼 Claude API 金鑰） |
| 「請幫我查…」「幫我找…」 | 貼了行事曆連線碼、而且公司電腦的 FB-AI-Bridge 開著：交給電腦上同一個 Claude Code 對話（老闆的訂閱額度）回答，問過的都留在那邊；超過約 8 萬 token 自動摘要、換新對話。電腦沒開時改用手機上的 Claude 金鑰 |

鐵門（呼叫網址）的保護規則（v0.15.0 起，改不掉）：
- 網址＝鑰匙：只存在手機裡，「匯出設定」不帶出去；匯入時沿用手機上原本的網址，**保護只會變嚴、不會被匯入檔放寬**。
- 一定要先解鎖手機；設定成「不用確認」也會照樣問一次。
- 確認只認「確認詞本身」或按按鈕：「我不確定」「是嗎」「好像」都不算。用打字執行時，打進去的確認詞、密碼不算數。
- 用「密碼」保護時，下指令那句也只用手機內建辨識，不送 OpenAI；送去問答／行事曆的文字會先把密碼拿掉。
- 正式版只接受 https 網址；設定頁禁止截圖；不做雲端備份、換機搬家。

呼喊喚醒（預設喚醒詞「小幫手」）：被喊醒會先回一句（預設「老闆我來了！」）；可設休息時段（例如 00:00～07:00 不聽）；
通話中、正在代撥 LINE 時自動停聽。手機切靜音或震動時，整個 App 不出聲，只顯示文字與震動。

所有設定（聯絡人、指令、密碼、各種 API 金鑰）只存在手機本機，不在這個 repo 裡。

## 結構

- `core/`：純 Kotlin 的比對邏輯（拼音化、模糊比對、確定／取消、口說密碼、問答判斷、休息時段），有單元測試
- `ai/`：問答（Anthropic 官方 Java SDK ＋ 網路搜尋工具）
- `assist/`：聆聽畫面、預設數位助理的接口、快速面板按鈕
- `line/`：代替手指操作 LINE 的無障礙服務
- `actions/`：實際執行動作
- `ui/`：設定頁

## 打包

需要 JDK 17 以上與 Android SDK（platform 35、build-tools 35）。

呼喊喚醒用的中文語音模型很大（約 66MB），不進版控。打包前先下載解壓到 assets：

```bash
curl -L -o /tmp/vosk-cn.zip https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip
unzip -q /tmp/vosk-cn.zip -d /tmp
mkdir -p app/src/main/assets/vosk-model-small-cn
cp -r /tmp/vosk-model-small-cn-0.22/. app/src/main/assets/vosk-model-small-cn/
```

模型與引擎（Vosk）都是 Apache-2.0，不用帳號、不用金鑰。

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
gradle :app:testDebugUnitTest   # 比對邏輯測試
gradle :app:assembleRelease     # 產出 app/build/outputs/apk/release/app-release.apk
```

簽章金鑰不進版控。要讓新版能直接覆蓋安裝舊版，請在本資料夾放 `keystore.properties`
（`storeFile`、`storePassword`、`keyAlias`、`keyPassword`）並每次用同一把金鑰；沒有這個檔就會用 debug 金鑰簽。
