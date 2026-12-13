# 收據記帳
歡迎個人使用。
離線收據記帳。可以新增同修改行程、逐筆刪除並復原、日期篩選、合計，以及匯出 Excel、CSV 同 JSON 備份。
可使用api讀取收據（需上網）

## 下載

Windows 用下面嘅連結會直接下載檔案。

### 版本 3.6

- [下載版本 3.6 Android 安裝檔 receipt-ledger-v3.6.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.6.0/receipt-ledger-v3.6.apk)

下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.6.0/receipt-ledger-v3.6.apk

版本 3.6 同版本 3.5 一樣可以拍照或者從相簿讀取收據，用 Gemini、Grok 或者 HKUST Generative AI。左邊選單有「說明」同「設定」兩個開關。設定只顯示而家所選服務嘅一格 API 金鑰。揀咗 HKUST 之後，用下拉選單揀 gemini-2.5-flash、gpt-4o 或者 qwen/qwen3.8-max，預設係 gemini-2.5-flash。讀取時會彈出讀取中視窗。匯出預設係 PDF，亦可以揀 JSON 備份。

版本 3.6 用咗新嘅簽署，唔可以喺版本 3.5 或者更早嘅版本上面直接安裝。請先喺舊 app 撳「匯出」，揀 JSON 備份。然後卸載舊 app，再安裝版本 3.6。裝好之後撳「匯入備份」，揀返剛才嘅 JSON 檔。確認之後，備份入面嘅行程會取代而家嘅紀錄。

### 版本 3.5

- [下載版本 3.5 Android 安裝檔 receipt-ledger-v3.5.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.5.0/receipt-ledger-v3.5.apk)

下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.5.0/receipt-ledger-v3.5.apk

版本 3.5 可以拍照，或者從相簿揀一張收據相片，用 Gemini、Grok 或者 HKUST Generative AI 讀取。左邊選單有「說明」同「設定」兩個開關，可以各自打開或者收起。設定入面只顯示而家所選服務嘅一格 API 金鑰，三個服務嘅金鑰仍然分開儲存在呢部機，唔會寫入匯出檔或者安裝檔。切換服務會顯示該服務已儲存嘅金鑰。揀咗 HKUST 之後，用下拉選單揀 gemini-2.5-flash、gpt-4o 或者 qwen/qwen3.8-max，預設係 gemini-2.5-flash。讀取時會彈出讀取中視窗，完成或者失敗後自動關閉。讀取完會打開表格，請核對日期、開始時間、結束時間、上貨點、落貨點、備註同各項費用，再撳「儲存」。唔會自動儲存。

匯出預設係 PDF，亦可以揀 Excel、CSV 或者 JSON 備份。PDF 係橫向一頁，所有欄同位都會放喺同一頁，日期會顯示成日/月/年，例如 02/10/2026。

人手輸入、本機紀錄同匯出都唔使上網。只有讀取收據先要網絡。

## 安裝 Android 版

版本 3.6 唔可以覆蓋安裝版本 3.5 或者更早嘅版本。已經有紀錄嘅話，先匯出 JSON 備份，卸載舊 app，再裝版本 3.6，然後匯入備份。

1. 用手機打開版本 3.6 嘅 APK 連結，下載安裝檔。
2. 如果系統提示未知來源，允許瀏覽器或檔案管理員安裝應用程式。
3. 如果手機已經裝咗較早版本，先喺舊 app 匯出 JSON 備份，再卸載舊 app。
4. 打開剛下載嘅 APK，按安裝。
5. 安裝完成後，喺應用程式列表打開「收據記帳」。撳「匯入備份」，揀返 JSON 檔，確認之後紀錄會還原。人手輸入同匯出都唔使上網。
6. 撳「選單」。左邊有「說明」同「設定」兩個開關，可以各自打開或者收起。「說明」入面有 GitHub 連結，會用手機瀏覽器打開。設定只顯示而家所選讀取服務嘅一格 API 金鑰。
7. 主頁有「拍照辨識」同「相簿辨識」。讀取時會彈出讀取中視窗，完成或者失敗後自動關閉。讀取完會打開表格，請核對後先撳儲存。日期係日/月/年，例如 02/10/2026。揀咗 HKUST 之後，用下拉選單揀模型。
8. 匯出時可以揀 Excel、CSV、JSON 備份或者 PDF。版本 3.6 預設係 PDF。檔案會存到手機嘅「下載」資料夾。PDF 係橫向一頁。

## 開啟網頁版

倉庫入面有 `receipt-ledger.html`。用 Chrome 或其他瀏覽器打開。資料保存在呢部機嘅瀏覽器入面。清除瀏覽器網站資料會一併刪走紀錄。網頁版沒有拍照辨識。
