package ai.discuss.mobile;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 701;
    private static final long MAX_FILE_SIZE = 500L * 1024L * 1024L;
    private static final int MAX_EXTRACTED_CHARS = 120000;
    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private final ExecutorService executor = Executors.newFixedThreadPool(4);

    private class AppBridge {
        @JavascriptInterface
        public void ask(String provider, String endpoint, String apiKey, String model, String protocol, String prompt, String requestId) {
            executor.execute(() -> {
                String answer;
                boolean ok = false;
                try {
                    answer = request(endpoint, apiKey, model, protocol, prompt);
                    ok = true;
                } catch (Exception e) {
                    answer = e.getMessage() == null ? "Bağlantı hatası" : e.getMessage();
                }
                final boolean success = ok;
                final String result = answer;
                runOnUiThread(() -> {
                    if (webView != null) {
                        String script = "window.receiveResult(" + JSONObject.quote(requestId) + "," + success + "," + JSONObject.quote(result) + ")";
                        webView.evaluateJavascript(script, null);
                    }
                });
            });
        }
    }

    private String request(String endpoint, String key, String model, String protocol, String prompt) throws Exception {
        if (endpoint == null || endpoint.trim().isEmpty()) throw new Exception("API adresi girilmedi.");
        if (key == null || key.trim().isEmpty()) throw new Exception("API anahtarı girilmedi.");
        if (model == null || model.trim().isEmpty()) throw new Exception("Model adı girilmedi.");
        String base = endpoint.trim().replaceAll("/+$", "");
        String urlString;
        JSONObject body = new JSONObject();
        if ("anthropic".equals(protocol)) {
            urlString = base.endsWith("/v1/messages") ? base : base + "/v1/messages";
            body.put("model", model);
            body.put("max_tokens", 1200);
            body.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
        } else if ("gemini".equals(protocol)) {
            urlString = base.contains(":generateContent") ? base : base + "/v1beta/models/" + model + ":generateContent";
            body.put("contents", new JSONArray().put(new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", prompt)))));
        } else {
            urlString = base.endsWith("/chat/completions") ? base : base + "/chat/completions";
            body.put("model", model);
            body.put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", prompt)));
            body.put("temperature", 0.7);
        }
        HttpURLConnection c = (HttpURLConnection) new URL(urlString).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        if ("anthropic".equals(protocol)) {
            c.setRequestProperty("x-api-key", key);
            c.setRequestProperty("anthropic-version", "2023-06-01");
        } else if ("gemini".equals(protocol)) {
            urlString += (urlString.contains("?") ? "&" : "?") + "key=" + java.net.URLEncoder.encode(key, "UTF-8");
            c.disconnect();
            c = (HttpURLConnection) new URL(urlString).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
        } else {
            c.setRequestProperty("Authorization", "Bearer " + key);
        }
        try (OutputStream os = c.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int status = c.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line; while ((line = br.readLine()) != null) sb.append(line);
        }
        c.disconnect();
        JSONObject response = new JSONObject(sb.toString());
        if (status < 200 || status >= 300) {
            String message = response.optJSONObject("error") != null ? response.getJSONObject("error").optString("message", "HTTP " + status) : "HTTP " + status;
            throw new Exception(message);
        }
        if ("anthropic".equals(protocol)) {
            JSONArray content = response.optJSONArray("content");
            if (content != null && content.length() > 0) return content.getJSONObject(0).optString("text", "Boş cevap");
        } else if ("gemini".equals(protocol)) {
            return response.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).optString("text", "Boş cevap");
        } else {
            return response.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "Boş cevap");
        }
        return "Boş cevap";
    }

    private String fileName(Uri uri) {
        String name = "Dosya";
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) {}
        return name;
    }

    private long fileSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (index >= 0 && !cursor.isNull(index)) return cursor.getLong(index);
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private String readTextFile(Uri uri, String name) throws Exception {
        String lower = name.toLowerCase();
        if (lower.endsWith(".pdf") || lower.endsWith(".docx")) {
            throw new Exception("PDF ve Word dosyaları seçilebilir; metin çıkarma desteği sonraki sürümde eklenecek. Şimdilik TXT, MD, CSV ve JSON kullan.");
        }
        if (!(lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".xml"))) {
            throw new Exception("Bu sürümde metin analizi TXT, MD, CSV, JSON ve XML dosyalarında kullanılabilir.");
        }
        StringBuilder out = new StringBuilder();
        try (InputStream in = getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buffer = new char[8192];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                if (out.length() + count > MAX_EXTRACTED_CHARS) {
                    out.append(buffer, 0, Math.max(0, MAX_EXTRACTED_CHARS - out.length()));
                    out.append("\n[Dosya metni 120.000 karakterde sınırlandı.]");
                    break;
                }
                out.append(buffer, 0, count);
            }
        }
        return out.toString();
    }

    private void sendFileToPage(Uri uri) {
        if (uri == null) {
            notifyPage("", 0, "", "Dosya seçilemedi.");
            return;
        }
        executor.execute(() -> {
            String name = fileName(uri);
            long size = fileSize(uri);
            if (size > MAX_FILE_SIZE) {
                runOnUiThread(() -> notifyPage(name, size, "", "Dosya 500 MB sınırını aşıyor."));
                return;
            }
            try {
                String text = readTextFile(uri, name);
                runOnUiThread(() -> notifyPage(name, size, text, ""));
            } catch (Exception e) {
                String message = e.getMessage() == null ? "Dosya okunamadı." : e.getMessage();
                runOnUiThread(() -> notifyPage(name, size, "", message));
            }
        });
    }

    private void notifyPage(String name, long size, String text, String error) {
        if (webView == null) return;
        String js = "window.onNativeFileSelected(" + JSONObject.quote(name) + "," + size + "," +
                JSONObject.quote(text) + "," + JSONObject.quote(error) + ")";
        webView.evaluateJavascript(js, null);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        webView.setBackgroundColor(0xFF0A1020);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.addJavascriptInterface(new AppBridge(), "NativeAI");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(intent, PICK_FILE);
                return true;
            }
        });
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FILE) {
            Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (fileCallback != null) {
                fileCallback.onReceiveValue(uri == null ? null : new Uri[]{uri});
                fileCallback = null;
            }
            if (uri != null) sendFileToPage(uri);
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        if (webView != null) webView.destroy();
        executor.shutdownNow();
        super.onDestroy();
    }
}