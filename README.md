# 收據記帳

離線收據記帳。可以新增同修改行程、逐筆刪除並復原、日期篩選、合計，以及匯出 Excel、CSV 同 JSON 備份。打開時沒有預設單據，資料只留喺呢部機。

## 下載

Windows 用下面嘅連結會直接下載檔案。

### 版本 1

- [下載版本 1 Android 安裝檔 receipt-ledger.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v1.0.0/receipt-ledger.apk)
- [下載網頁版壓縮檔 receipt-ledger.zip](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v1.0.0/receipt-ledger.zip)

直接下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v1.0.0/receipt-ledger.apk
- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v1.0.0/receipt-ledger.zip

`receipt-ledger.zip` 入面只有 `receipt-ledger.html`。

### 版本 2

- [下載版本 2 Android 安裝檔 receipt-ledger-v2.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v2.0.0/receipt-ledger-v2.apk)

直接下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v2.0.0/receipt-ledger-v2.apk

版本 2 可以拍照，或者從相簿揀一張收據相片。手機喺本機辨識中文，填好建議之後你要核對，撳「儲存」先會入帳。唔會自動儲存。

如果已經裝咗版本 1，再裝版本 2 會取代原來嘅 app，已有紀錄會保留。

### 版本 3

- [下載版本 3 Android 安裝檔 receipt-ledger-v3.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.0.0/receipt-ledger-v3.apk)

直接下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.0.0/receipt-ledger-v3.apk

版本 3 可以拍照，或者從相簿揀一張收據相片，用你自己嘅 Gemini API 金鑰讀取欄位。金鑰只儲存在呢部機，唔會寫入匯出檔或者安裝檔。讀取完會打開表格，請核對日期、開始時間、結束時間、上貨點、落貨點、備註同各項費用，再撳「儲存」。唔會自動儲存。

人手輸入、本機紀錄同匯出都唔使上網。只有讀取收據先要網絡。

匯出係一個格式選單，可以揀 Excel、CSV、JSON 備份或者 PDF。PDF 係橫向一頁，所有欄同位都會放喺同一頁，日期會顯示成普通日期。

如果已經裝咗版本 1 或版本 2，再裝版本 3 會取代原來嘅 app，已有紀錄會保留。

### 版本 3.1

- [下載版本 3.1 Android 安裝檔 receipt-ledger-v3.1.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.1.0/receipt-ledger-v3.1.apk)

直接下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.1.0/receipt-ledger-v3.1.apk

版本 3.1 同版本 3 一樣可以拍照或從相簿讀取收據。日期顯示為日/月/年，例如 02/10/2026。

如果已經裝咗版本 3，再裝版本 3.1 會取代原來嘅 app，已有紀錄會保留。

### 版本 3.2

- [下載版本 3.2 Android 安裝檔 receipt-ledger-v3.2.apk](https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.2.0/receipt-ledger-v3.2.apk)

直接下載網址：

- https://github.com/Alexyod9527/reciepts_record_app/releases/download/v3.2.0/receipt-ledger-v3.2.apk

版本 3.2 可以拍照，或者從相簿揀一張收據相片，用 Gemini、Grok、Groq 或者 OpenRouter 讀取。喺左邊選單貼上你自己嘅 API 金鑰。金鑰只儲存在呢部機，唔會寫入匯出檔或者安裝檔。讀取完會打開表格，請核對日期、開始時間、結束時間、上貨點、落貨點、備註同各項費用，再撳「儲存」。唔會自動儲存。

匯出預設係 PDF，亦可以揀 Excel、CSV 或者 JSON 備份。PDF 係橫向一頁，所有欄同位都會放喺同一頁，日期會顯示成日/月/年，例如 02/10/2026。

設定同使用說明喺左邊欄，撳「選單」就會滑出嚟，可以關閉。主頁唔再顯示呢兩部分。

人手輸入、本機紀錄同匯出都唔使上網。只有讀取收據先要網絡。

如果已經裝咗版本 3.1，再裝版本 3.2 會取代原來嘅 app，已有紀錄會保留。

## 安裝 Android 版

1. 用手機打開上面嘅 APK 連結，下載安裝檔。
2. 如果系統提示未知來源，允許瀏覽器或檔案管理員安裝應用程式。
3. 打開剛下載嘅 APK，按安裝。
4. 安裝完成後，喺應用程式列表打開「收據記帳」。版本 1、版本 2、版本 3、版本 3.1 同版本 3.2 的人手輸入同匯出，都唔使上網。
5. 版本 2 主頁有「拍照辨識」同「相簿辨識」。辨識完會打開表格，請核對日期、時間、上貨點、落貨點、備註同各項費用，再撳儲存。
6. 版本 3 同版本 3.1 要先喺「設定」貼上自己嘅 API 金鑰。版本 3.2 可以讀取 Gemini、Grok、Groq 或者 OpenRouter，要喺左邊「選單」貼上自己嘅 API 金鑰。設定同使用說明都喺呢個左邊欄，主頁唔會再顯示呢兩部分。主頁有「拍照辨識」同「相簿辨識」。讀取完會打開表格，請核對後先撳儲存。版本 3.1 同版本 3.2 的日期係日/月/年，例如 02/10/2026。
7. 匯出時可以揀 Excel、CSV、JSON 備份或者 PDF。版本 3.2 預設係 PDF。檔案會存到手機嘅「下載」資料夾。PDF 係橫向一頁。

## 開啟網頁版

1. 用版本 1 嘅 zip 連結下載 `receipt-ledger.zip`。Windows 會把檔案存到「下載」資料夾。
2. 解壓縮。入面只有 `receipt-ledger.html`。
3. 用 Chrome 或其他瀏覽器打開 `receipt-ledger.html`。
4. 資料保存在呢部機嘅瀏覽器入面。清除瀏覽器網站資料會一併刪走紀錄。網頁版沒有拍照辨識。
