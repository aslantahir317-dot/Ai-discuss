package ai.discuss.mobile;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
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

public class MainActivity extends Activity {
    private WebView webView;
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
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "user").put("content", prompt));
            body.put("messages", messages);
        } else if ("gemini".equals(protocol)) {
            String clean = base;
            if (clean.endsWith("/")) clean = clean.substring(0, clean.length()-1);
            urlString = clean.contains(":generateContent") ? clean : clean + "/v1beta/models/" + model + ":generateContent";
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        webView.setBackgroundColor(0xFF0A1020);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.addJavascriptInterface(new AppBridge(), "NativeAI");
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) webView.destroy();
        executor.shutdownNow();
        super.onDestroy();
    }
}