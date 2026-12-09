package com.islamicai.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Backend (FastAPI) se baat karne wali class.
 * Network ka kaam background thread par hota hai, jawab main (UI) thread par wapas aata hai.
 */
public class ApiClient {

    public interface Callback {
        void onSuccess(JSONObject json);
        void onError(String message);
    }

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final String baseUrl;

    public ApiClient(Context context) {
        this(Prefs.get(context).getServerUrl());
    }

    public ApiClient(String baseUrl) {
        this.baseUrl = Prefs.normalizeUrl(baseUrl);
    }

    public void get(String path, Callback cb) { request("GET", path, null, cb); }
    public void post(String path, JSONObject body, Callback cb) { request("POST", path, body, cb); }
    public void delete(String path, Callback cb) { request("DELETE", path, null, cb); }

    private void request(String method, String path, JSONObject body, Callback cb) {
        EXECUTOR.execute(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(baseUrl + path);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod(method);
                conn.setConnectTimeout(10_000);
                // Laptop ke CPU par Ollama dheema ho sakta hai, is liye 5 minute tak intezar
                conn.setReadTimeout(300_000);
                conn.setRequestProperty("Accept", "application/json");
                if (body != null) {
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                    }
                }
                int code = conn.getResponseCode();
                InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = readAll(is);
                if (code >= 400) {
                    String detail = text;
                    try {
                        detail = new JSONObject(text).optString("detail", text);
                    } catch (JSONException ignored) { }
                    final String msg = "Server error " + code + ": " + detail;
                    MAIN.post(() -> cb.onError(msg));
                    return;
                }
                final JSONObject json = new JSONObject(text);
                MAIN.post(() -> cb.onSuccess(json));
            } catch (SocketTimeoutException e) {
                MAIN.post(() -> cb.onError("Server ne waqt par jawab nahi diya. Ollama shayad bohat dheema hai, dobara koshish karein."));
            } catch (IOException e) {
                final String msg = "Server se connect nahi ho saka (" + baseUrl + ").\n"
                        + "• Laptop par backend chal raha hai? (uvicorn main:app --host 0.0.0.0 --port 8000)\n"
                        + "• Settings mein address sahi hai?\n(" + e.getMessage() + ")";
                MAIN.post(() -> cb.onError(msg));
            } catch (JSONException e) {
                MAIN.post(() -> cb.onError("Server ka jawab samajh nahi aaya: " + e.getMessage()));
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}
