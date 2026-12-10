package app.receiptledger;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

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

    private final ExecutorService ioPool = Executors.newSingleThreadExecutor();
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private Uri cameraUri;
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
                try {
                    view.evaluateJavascript(readAsset("ocr-bootstrap.js"), null);
                } catch (IOException ignored) {
                    toast("辨識功能載入失敗");
                }
            }
        });
        webView.setWebChromeClient(new LedgerChrome());
        webView.addJavascriptInterface(new ReceiptSaver(), "ReceiptSaver");
        webView.addJavascriptInterface(new ReceiptCapture(), "ReceiptCapture");

        String html;
        try {
            html = readAsset("receipt-ledger.html");
        } catch (IOException error) {
            html = "<!DOCTYPE html><meta charset=\"utf-8\"><title>收據記帳</title><p>無法載入頁面。</p>";
        }
        webView.loadDataWithBaseURL(PAGE_ORIGIN, html, "text/html", "UTF-8", null);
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
                "(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 'closed';}return '';})()",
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
        recognizing = true;
        toast("辨識緊，請稍等");
        ioPool.execute(() -> {
            Bitmap bitmap = null;
            try {
                bitmap = decodeBitmap(uri);
                int rotation = readRotation(uri);
                InputImage image = InputImage.fromBitmap(bitmap, rotation);
                Bitmap finalBitmap = bitmap;
                runOnUiThread(() -> runRecognizer(image, finalBitmap));
            } catch (Exception error) {
                recognizing = false;
                if (bitmap != null) bitmap.recycle();
                toast("讀唔到相片");
            }
        });
    }

    private void runRecognizer(InputImage image, Bitmap bitmap) {
        TextRecognizer recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        recognizer.process(image)
                .addOnSuccessListener(this, visionText -> {
                    recognizing = false;
                    deliverProposal(ReceiptOcrParser.parse(joinLines(visionText)));
                    bitmap.recycle();
                    recognizer.close();
                })
                .addOnFailureListener(this, error -> {
                    recognizing = false;
                    bitmap.recycle();
                    recognizer.close();
                    toast("辨識失敗，請人手輸入");
                });
    }

    private static String joinLines(Text visionText) {
        StringBuilder out = new StringBuilder();
        for (Text.TextBlock block : visionText.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                if (out.length() > 0) out.append('\n');
                out.append(line.getText());
            }
        }
        if (out.length() == 0) out.append(visionText.getText());
        return out.toString();
    }

    private void deliverProposal(ReceiptOcrParser.Proposal proposal) {
        if (webView == null) return;
        String json = proposal.toJson();
        webView.evaluateJavascript("window.applyOcrProposal(" + json + ")", null);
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
        while (longEdge / sample > 2400 && sample < 16) sample *= 2;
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
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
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
            runOnUiThread(MainActivity.this::launchCamera);
        }

        @JavascriptInterface
        public void pickPhoto() {
            runOnUiThread(MainActivity.this::launchGallery);
        }
    }
}
