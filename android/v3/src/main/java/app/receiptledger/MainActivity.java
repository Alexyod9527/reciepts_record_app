package app.receiptledger;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int FILE_CHOOSER = 1001;
    private static final int WRITE_PERM = 1002;
    private static final int REQ_CAMERA = 2001;
    private static final int REQ_GALLERY = 2002;
    private static final int REQ_CAM_PERM = 2003;
    private static final String PAGE_ORIGIN = "https://receipt-ledger.app/index.html";
    private static final String PREFS = "receipt-ledger-device";
    private static final String PREF_KEY = "gemini_api_key";
    private static final String PREF_XAI = "xai_api_key";
    private static final String PREF_HKUST = "hkust_api_key";
    private static final String PREF_PROVIDER = "vision_provider";
    private static final String PREF_HKUST_MODEL = "hkust_model";
    private static final String LEGACY_GROQ_KEY = "groq_api_key";
    private static final String LEGACY_OPENROUTER_KEY = "openrouter_api_key";
    private static final String LEGACY_OPENROUTER_MODEL = "openrouter_model";

    private final ExecutorService ioPool = Executors.newSingleThreadExecutor();
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraUri;
    private ReceiptSchema schema;
    private byte[] lastJpeg;
    private boolean recognizing;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, WRITE_PERM);
        }
        try {
            schema = ReceiptSchema.load(readAsset("schema/receipt-fields.json"));
        } catch (Exception error) {
            schema = null;
        }

        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, false);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                injectReader();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request == null ? null : request.getUrl();
                if (opensExternally(uri == null ? null : uri.toString())) {
                    openExternal(uri);
                }
                return true;
            }
        });
        webView.setWebChromeClient(new LedgerChrome());
        webView.addJavascriptInterface(new ReceiptSaver(), "ReceiptSaver");
        webView.addJavascriptInterface(new ReceiptCapture(), "ReceiptCapture");
        webView.addJavascriptInterface(new ReceiptSettings(), "ReceiptSettings");
        webView.addJavascriptInterface(new ReceiptBrowser(), "ReceiptBrowser");

        String html;
        try {
            html = pageHtml();
        } catch (IOException error) {
            html = "<!DOCTYPE html><meta charset=\"utf-8\"><title>收據記帳</title><p>無法載入頁面。</p>";
        }
        retireRemovedProviders();
        webView.loadDataWithBaseURL(PAGE_ORIGIN, html, "text/html", "UTF-8", null);
    }

    private String pageHtml() throws IOException {
        String html = readAsset("receipt-ledger.html");
        String dates = readAsset("date-format.js");
        String pdf = readAsset("pdf-table.js");
        String script = "<script>\n" + dates + "\n</script>\n<script>\n" + pdf + "\n</script>";
        if (html.contains("<!-- v3-pdf-script -->")) {
            return html.replace("<!-- v3-pdf-script -->", script);
        }
        return html.replace("</head>", script + "</head>");
    }

    private void injectReader() {
        if (webView == null) return;
        try {
            String bootstrap = readAsset("gemini-bootstrap.js");
            String schemaJson = schema == null ? "null" : schema.rawJson();
            webView.evaluateJavascript(bootstrap + "\nwindow.installReceiptSchema(" + schemaJson + ");", null);
        } catch (IOException error) {
            toast("讀取功能載入失敗");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) {
            fileCallback.onReceiveValue(null);
            fileCallback = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        ioPool.shutdownNow();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript(
                "(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 'closed';}if(window.closeSideDrawer&&window.closeSideDrawer())return 'closed';return '';})()",
                value -> {
                    if (value != null && value.contains("closed")) return;
                    leavePage();
                });
    }

    @SuppressWarnings("deprecation")
    private void leavePage() {
        if (!isFinishing()) super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_CAM_PERM) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            launchCamera();
        } else {
            toast("需要相機權限先可以拍照");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAMERA) {
            if (resultCode == RESULT_OK && cameraUri != null) recognize(cameraUri);
            return;
        }
        if (requestCode == REQ_GALLERY) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) recognize(data.getData());
            return;
        }
        if (requestCode != FILE_CHOOSER || fileCallback == null) return;
        Uri[] uris = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                uris = new Uri[count];
                for (int i = 0; i < count; i++) {
                    uris[i] = data.getClipData().getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                uris = new Uri[]{data.getData()};
            }
        }
        fileCallback.onReceiveValue(uris);
        fileCallback = null;
    }

    private void beginCapture(Runnable launch) {
        if (schema == null) {
            toast("讀取設定載入失敗，請人手輸入");
            openManual();
            return;
        }
        if (!hasKey()) {
            showNeedKey();
            return;
        }
        launch.run();
    }

    private void launchCamera() {
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAM_PERM);
            return;
        }
        File photo = new File(getCacheDir(), "receipt-capture.jpg");
        cameraUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photo);
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        List<ResolveInfo> cameras = getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        for (ResolveInfo info : cameras) {
            grantUriPermission(info.activityInfo.packageName, cameraUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        }
        try {
            startActivityForResult(intent, REQ_CAMERA);
        } catch (ActivityNotFoundException error) {
            toast("呢部機開唔到相機");
        }
    }

    private void launchGallery() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "選擇收據相片"), REQ_GALLERY);
        } catch (ActivityNotFoundException error) {
            toast("找不到可以選相片嘅應用程式");
        }
    }

    private void recognize(Uri uri) {
        if (recognizing) return;
        if (schema == null) {
            toast("讀取設定載入失敗，請人手輸入");
            return;
        }
        recognizing = true;
        setStatus("讀取緊收據，請稍等");
        ioPool.execute(() -> {
            try {
                byte[] jpeg = jpegFromUri(uri);
                lastJpeg = jpeg;
                deliverOnUi(readReceipt(Base64.encodeToString(jpeg, Base64.NO_WRAP)));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    recognizing = false;
                    setStatus("");
                    showReadError("讀唔到相片。請再試，或者人手輸入。");
                });
            }
        });
    }

    private void retryRead() {
        if (lastJpeg == null || schema == null) {
            toast("請再拍一次或者從相簿揀相");
            return;
        }
        if (recognizing) return;
        recognizing = true;
        setStatus("讀取緊收據，請稍等");
        byte[] jpeg = lastJpeg;
        ioPool.execute(() -> {
            try {
                deliverOnUi(readReceipt(Base64.encodeToString(jpeg, Base64.NO_WRAP)));
            } catch (Exception error) {
                runOnUiThread(() -> {
                    recognizing = false;
                    setStatus("");
                    showReadError(GeminiClient.MSG_FAILED);
                });
            }
        });
    }

    private void deliverOnUi(GeminiClient.Result result) {
        runOnUiThread(() -> {
            recognizing = false;
            setStatus("");
            if (webView == null || isFinishing()) return;
            if (result.kind == GeminiClient.Kind.OK) {
                webView.evaluateJavascript("window.applyGeminiResult(" + result.values.toString() + ")", null);
                return;
            }
            showReadError(result.message);
        });
    }

    private byte[] jpegFromUri(Uri uri) throws IOException {
        Bitmap bitmap = decodeBitmap(uri);
        try {
            bitmap = rotate(bitmap, readRotation(uri));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)) throw new IOException("空白相片");
            return out.toByteArray();
        } finally {
            if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private static Bitmap rotate(Bitmap source, int degrees) {
        if (source == null || degrees == 0) return source;
        Matrix matrix = new Matrix();
        matrix.postRotate(degrees);
        Bitmap rotated = Bitmap.createBitmap(source, 0, 0, source.getWidth(), source.getHeight(), matrix, true);
        if (rotated != source) source.recycle();
        return rotated;
    }

    private Bitmap decodeBitmap(Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("空白相片");
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        int longEdge = Math.max(bounds.outWidth, bounds.outHeight);
        while (longEdge / sample > 1600 && sample < 16) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = Math.max(1, sample);
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("空白相片");
            Bitmap bitmap = BitmapFactory.decodeStream(in, null, opts);
            if (bitmap == null) throw new IOException("空白相片");
            return bitmap;
        }
    }

    private int readRotation(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return 0;
            ExifInterface exif = new ExifInterface(in);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED);
            return switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90 -> 90;
                case ExifInterface.ORIENTATION_ROTATE_180 -> 180;
                case ExifInterface.ORIENTATION_ROTATE_270 -> 270;
                default -> 0;
            };
        } catch (Exception error) {
            return 0;
        }
    }

    private String readAsset(String name) throws IOException {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int n;
            while ((n = in.read(tmp)) >= 0) buf.write(tmp, 0, n);
            return buf.toString(StandardCharsets.UTF_8);
        }
    }

    private void setStatus(String message) {
        if (webView == null) return;
        webView.evaluateJavascript("window.setReadStatus(" + jsQuote(message) + ")", null);
    }

    private static String jsQuote(String value) {
        String text = value == null ? "" : value;
        StringBuilder out = new StringBuilder(text.length() + 2);
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\\':
                    out.append("\\\\");
                    break;
                case '"':
                    out.append("\\\"");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                default:
                    if (c < 0x20) out.append(String.format(java.util.Locale.US, "\\u%04x", (int) c));
                    else out.append(c);
                    break;
            }
        }
        out.append('"');
        return out.toString();
    }

    private void openManual() {
        if (webView != null) webView.evaluateJavascript("window.openManualEntry()", null);
    }

    static boolean opensExternally(String url) {
        if (url == null) return false;
        String text = url.trim();
        int hash = text.indexOf('#');
        if (hash >= 0) text = text.substring(0, hash);
        int query = text.indexOf('?');
        if (query >= 0) text = text.substring(0, query);
        while (text.endsWith("/")) text = text.substring(0, text.length() - 1);
        return text.equalsIgnoreCase("https://github.com/Alexyod9527/reciepts_record_app")
                || text.equalsIgnoreCase("http://github.com/Alexyod9527/reciepts_record_app");
    }

    private void openExternal(Uri uri) {
        if (uri == null || !opensExternally(uri.toString())) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            toast("開唔到瀏覽器");
        }
    }

    private void openSettings() {
        if (webView != null) webView.evaluateJavascript("window.openKeySettings()", null);
    }

    private void showNeedKey() {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setMessage("請先喺設定貼上你自己嘅 " + VisionClient.label(getProvider()) + " API 金鑰。金鑰只會儲存在呢部機。")
                .setPositiveButton("去設定", (d, w) -> openSettings())
                .setNegativeButton("人手輸入", (d, w) -> openManual())
                .show();
    }

    private void showReadError(String message) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle("讀唔到收據")
                .setMessage(message)
                .setPositiveButton("再試", (d, w) -> retryRead())
                .setNegativeButton("人手輸入", (d, w) -> openManual())
                .setNeutralButton("設定", (d, w) -> openSettings())
                .show();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private GeminiClient.Result readReceipt(String base64Jpeg) {
        return VisionClient.read(getProvider(), getKey(), modelForProvider(), base64Jpeg, schema);
    }

    private boolean hasKey() {
        return VisionClient.acceptableApiKey(getKey());
    }

    private String getProvider() {
        retireRemovedProviders();
        return VisionClient.normalize(prefs().getString(PREF_PROVIDER, VisionClient.PROVIDER_GEMINI));
    }

    private String getKey() {
        return keyFor(getProvider());
    }

    private String keyFor(String provider) {
        String name = switch (VisionClient.normalize(provider)) {
            case VisionClient.PROVIDER_XAI -> PREF_XAI;
            case VisionClient.PROVIDER_HKUST -> PREF_HKUST;
            default -> PREF_KEY;
        };
        String value = prefs().getString(name, "");
        return value == null ? "" : value.trim();
    }

    private String modelForProvider() {
        if (!VisionClient.PROVIDER_HKUST.equals(getProvider())) return "";
        return VisionClient.hkustModel(prefs().getString(PREF_HKUST_MODEL, VisionClient.HKUST_DEFAULT_MODEL));
    }

    private String getConfigJson() {
        try {
            retireRemovedProviders();
            JSONObject keys = new JSONObject();
            keys.put(VisionClient.PROVIDER_GEMINI, keyFor(VisionClient.PROVIDER_GEMINI));
            keys.put(VisionClient.PROVIDER_XAI, keyFor(VisionClient.PROVIDER_XAI));
            keys.put(VisionClient.PROVIDER_HKUST, keyFor(VisionClient.PROVIDER_HKUST));
            JSONObject body = new JSONObject();
            body.put("provider", getProvider());
            body.put("hkustModel", VisionClient.hkustModel(
                    prefs().getString(PREF_HKUST_MODEL, VisionClient.HKUST_DEFAULT_MODEL)));
            body.put("keys", keys);
            return body.toString();
        } catch (JSONException error) {
            return "{}";
        }
    }

    private boolean saveConfig(String json) {
        try {
            JSONObject body = new JSONObject(json == null || json.trim().isEmpty() ? "{}" : json);
            String provider = VisionClient.normalize(body.optString("provider", VisionClient.PROVIDER_GEMINI));
            JSONObject keys = body.optJSONObject("keys");
            if (keys == null) keys = new JSONObject();
            String gemini = keys.optString(VisionClient.PROVIDER_GEMINI, "");
            String xai = keys.optString(VisionClient.PROVIDER_XAI, "");
            String hkust = keys.optString(VisionClient.PROVIDER_HKUST, "");
            if (!VisionClient.storableApiKey(gemini) || !VisionClient.storableApiKey(xai)
                    || !VisionClient.storableApiKey(hkust)) {
                return false;
            }
            String model = VisionClient.hkustModel(body.optString("hkustModel", ""));
            SharedPreferences.Editor editor = prefs().edit();
            editor.putString(PREF_PROVIDER, provider);
            storeKey(editor, PREF_KEY, gemini);
            storeKey(editor, PREF_XAI, xai);
            storeKey(editor, PREF_HKUST, hkust);
            editor.putString(PREF_HKUST_MODEL, model);
            editor.remove(LEGACY_GROQ_KEY);
            editor.remove(LEGACY_OPENROUTER_KEY);
            editor.remove(LEGACY_OPENROUTER_MODEL);
            editor.apply();
            return true;
        } catch (JSONException error) {
            return false;
        }
    }

    /**
     * A device that still has Groq or OpenRouter selected keeps working by
     * returning to Gemini. Those saved keys are dropped because the settings
     * no longer exist.
     */
    private void retireRemovedProviders() {
        SharedPreferences stored = prefs();
        String raw = stored.getString(PREF_PROVIDER, "");
        boolean removed = VisionClient.isRemovedProvider(raw);
        boolean leftover = stored.contains(LEGACY_GROQ_KEY)
                || stored.contains(LEGACY_OPENROUTER_KEY)
                || stored.contains(LEGACY_OPENROUTER_MODEL);
        if (!removed && !leftover) return;
        SharedPreferences.Editor editor = stored.edit();
        if (removed) editor.putString(PREF_PROVIDER, VisionClient.PROVIDER_GEMINI);
        editor.remove(LEGACY_GROQ_KEY);
        editor.remove(LEGACY_OPENROUTER_KEY);
        editor.remove(LEGACY_OPENROUTER_MODEL);
        editor.apply();
    }

    private static void storeKey(SharedPreferences.Editor editor, String name, String key) {
        String trimmed = key == null ? "" : key.trim();
        if (trimmed.isEmpty()) editor.remove(name);
        else editor.putString(name, trimmed);
    }

    private void toast(String message) {
        runOnUiThread(() -> {
            if (!isFinishing()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });
    }

    private void saveToDownloads(String filename, String mime, byte[] data) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                writeMediaStore(filename, mime, data);
            } catch (IOException first) {
                writeMediaStore(withSuffix(filename, "-" + System.currentTimeMillis()), mime, data);
            }
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            throw new IOException("請允許儲存權限後再匯出");
        }
        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("無法開啟下載資料夾");
        File outFile = uniqueFile(dir, filename);
        try (FileOutputStream out = new FileOutputStream(outFile)) {
            out.write(data);
        }
        MediaScannerConnection.scanFile(this, new String[]{outFile.getAbsolutePath()}, new String[]{mime}, null);
    }

    private void writeMediaStore(String filename, String mime, byte[] data) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        ContentResolver resolver = getContentResolver();
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("無法建立檔案");
        try (OutputStream out = resolver.openOutputStream(uri)) {
            if (out == null) throw new IOException("無法寫入檔案");
            out.write(data);
        } catch (IOException error) {
            resolver.delete(uri, null, null);
            throw error;
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Downloads.IS_PENDING, 0);
        resolver.update(uri, done, null, null);
    }

    private static String sanitizeFilename(String filename) {
        String name = filename == null ? "" : filename.trim();
        name = name.replaceAll("[\\\\/\\u0000-\\u001F]", "_");
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) name = "download";
        if (name.length() > 120) name = name.substring(0, 120);
        return name;
    }

    private static String mimeOnly(String mime) {
        if (mime == null || mime.trim().isEmpty()) return "application/octet-stream";
        String base = mime.split(";", 2)[0].trim();
        return base.isEmpty() ? "application/octet-stream" : base;
    }

    private static String withSuffix(String filename, String suffix) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0) return filename + suffix;
        return filename.substring(0, dot) + suffix + filename.substring(dot);
    }

    private static File uniqueFile(File dir, String filename) {
        File file = new File(dir, filename);
        if (!file.exists()) return file;
        for (int i = 2; i < 1000; i++) {
            File alt = new File(dir, withSuffix(filename, "-" + i));
            if (!alt.exists()) return alt;
        }
        return new File(dir, withSuffix(filename, "-" + System.currentTimeMillis()));
    }

    private void finishJs(JsResult result, boolean ok, boolean[] done) {
        if (done[0]) return;
        done[0] = true;
        if (ok) result.confirm();
        else result.cancel();
    }

    private void showAlert(String message, JsResult result) {
        if (isFinishing()) {
            result.confirm();
            return;
        }
        boolean[] done = {false};
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("確定", (d, w) -> finishJs(result, true, done))
                .setOnCancelListener(d -> finishJs(result, true, done))
                .create()
                .show();
    }

    private void showConfirm(String message, JsResult result) {
        if (isFinishing()) {
            result.cancel();
            return;
        }
        boolean[] done = {false};
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton("確定", (d, w) -> finishJs(result, true, done))
                .setNegativeButton("取消", (d, w) -> finishJs(result, false, done))
                .setOnCancelListener(d -> finishJs(result, false, done))
                .create()
                .show();
    }

    private class LedgerChrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            Intent intent = params.createIntent();
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(Intent.createChooser(intent, "匯入備份"), FILE_CHOOSER);
            } catch (ActivityNotFoundException error) {
                fileCallback = null;
                callback.onReceiveValue(null);
                toast("找不到可以選檔案嘅應用程式");
                return false;
            }
            return true;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
            showAlert(message, result);
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
            showConfirm(message, result);
            return true;
        }
    }

    private class ReceiptSaver {
        @JavascriptInterface
        public void saveBase64(String filename, String mime, String base64) {
            try {
                String safeName = sanitizeFilename(filename);
                String type = mimeOnly(mime);
                String payload = base64 == null ? "" : base64.trim();
                int comma = payload.indexOf(',');
                if (payload.startsWith("data:") && comma >= 0) payload = payload.substring(comma + 1);
                byte[] data = Base64.decode(payload, Base64.DEFAULT);
                saveToDownloads(safeName, type, data);
                toast("已儲存到「下載」：" + safeName);
            } catch (Exception error) {
                String detail = error.getMessage() == null ? "未知錯誤" : error.getMessage();
                toast("儲存失敗：" + detail);
            }
        }
    }

    private class ReceiptCapture {
        @JavascriptInterface
        public void takePhoto() {
            runOnUiThread(() -> beginCapture(MainActivity.this::launchCamera));
        }

        @JavascriptInterface
        public void pickPhoto() {
            runOnUiThread(() -> beginCapture(MainActivity.this::launchGallery));
        }
    }

    private class ReceiptBrowser {
        @JavascriptInterface
        public void open(String url) {
            runOnUiThread(() -> {
                if (!opensExternally(url)) return;
                openExternal(Uri.parse(url));
            });
        }
    }

    private class ReceiptSettings {
        @JavascriptInterface
        public String getConfig() {
            return getConfigJson();
        }

        @JavascriptInterface
        public boolean saveConfig(String json) {
            return MainActivity.this.saveConfig(json);
        }
    }
}
