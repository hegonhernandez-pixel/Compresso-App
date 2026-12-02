package org.compresso.tv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.webkit.*;
import androidx.webkit.WebViewAssetLoader;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

public class HomeScreen extends Activity {
    private static final int OPEN_LIST = 73;
    private static final int MAX_LIST_BYTES = 4 * 1024 * 1024;
    private static final String LOCAL_HOST = "appassets.androidplatform.net";
    private WebView web;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        setContentView(web);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (LOCAL_HOST.equals(uri.getHost())) return loader.shouldInterceptRequest(uri);
                if (!"https".equals(uri.getScheme()) || request.isForMainFrame())
                    return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }
        });
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Bridge(), "CompressoNative");
        web.setFocusable(true);
        web.requestFocus();
        web.loadUrl("https://" + LOCAL_HOST + "/assets/index.html");
    }

    private static String readList(InputStream stream) throws IOException {
        if (stream == null) throw new IOException("Empty list");
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > MAX_LIST_BYTES) throw new IOException("List too large");
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void completeImport(String content, String base, String error) {
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.receiveList(" + JSONObject.quote(content)
                + "," + JSONObject.quote(base) + "," + JSONObject.quote(error) + ")", null);
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != OPEN_LIST || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new Thread(() -> {
            try {
                completeImport(readList(getContentResolver().openInputStream(uri)), "", "");
            } catch (IOException | SecurityException error) {
                completeImport("", "", "No se pudo leer el archivo.");
            }
        }).start();
    }

    private static boolean isHttps(String value) {
        Uri uri = Uri.parse(value);
        return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
    }

    public class Bridge {
        @JavascriptInterface public String catalog() {
            JSONArray result = new JSONArray();
            for (String file : new String[]{"catalog.json", "gabo-catalog.json"}) {
                try {
                    JSONArray entries = new JSONArray(readList(getAssets().open(file)));
                    for (int i = 0; i < entries.length(); i++) result.put(entries.get(i));
                } catch (Exception error) {
                    android.util.Log.e("GaboTV", "Catalog unavailable: " + file, error);
                }
            }
            return result.toString();
        }

        @JavascriptInterface public void chooseList() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(intent, OPEN_LIST);
                } catch (android.content.ActivityNotFoundException error) {
                    completeImport("", "", "El dispositivo no tiene selector de archivos. Usa una URL o pega la lista.");
                }
            });
        }

        @JavascriptInterface public void downloadList(String address) {
            new Thread(() -> {
                HttpsURLConnectionAdapter.fetch(address, HomeScreen.this);
            }).start();
        }

        @JavascriptInterface public void play(String address) {
            if (!isHttps(address)) return;
            runOnUiThread(() -> startActivity(new Intent(HomeScreen.this, VideoPlayer.class)
                .putExtra("url", address)));
        }
    }

    private static final class HttpsURLConnectionAdapter {
        static void fetch(String address, HomeScreen owner) {
            try {
                for (int redirect = 0; redirect <= 5; redirect++) {
                    if (!isHttps(address)) throw new IOException("Invalid HTTPS URL");
                    HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(10000);
                    connection.setInstanceFollowRedirects(false);
                    try {
                        int status = connection.getResponseCode();
                        if (status >= 300 && status < 400) {
                            String location = connection.getHeaderField("Location");
                            if (location == null) throw new IOException("Missing location");
                            address = new URL(new URL(address), location).toString();
                        } else {
                            if (status != 200) throw new IOException("HTTP " + status);
                            owner.completeImport(readList(connection.getInputStream()), address, "");
                            return;
                        }
                    } finally {
                        connection.disconnect();
                    }
                }
            } catch (IOException | IllegalArgumentException error) {
                android.util.Log.w("GaboTV", "Playlist download failed");
            }
            owner.completeImport("", "", "No se pudo descargar la lista HTTPS.");
        }
    }

    @Override protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("CompressoNative");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
