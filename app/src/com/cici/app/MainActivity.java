package com.cici.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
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
import java.net.URLEncoder;

public class MainActivity extends Activity {

    /** 内置免费文本通道 */
    private static final String POLL_TEXT = "https://text.pollinations.ai/";
    private static final String POLL_CHAT = "https://text.pollinations.ai/openai";
    private static final String POLL_MODEL = "openai";

    /** 正式通道：Pollinations Gen（需要 API Key），稳定、支持多轮与任意中文标点 */
    private static final String GEN_URL = "https://gen.pollinations.ai/v1/chat/completions";
    private static final String GEN_MODEL = "openai";
    private static final String GEN_FALLBACK = "deepseek/deepseek-v4.1-flash-1017";

    private WebView web;
    private boolean awaitingApple = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 21) {
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.setStatusBarColor(Color.WHITE);
            w.setNavigationBarColor(Color.WHITE);
        }
        if (Build.VERSION.SDK_INT >= 23) {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        web.setBackgroundColor(Color.WHITE);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "Native");
        web.loadUrl("file:///android_asset/www/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.__onBack ? String(window.__onBack()) : 'false'",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        String v = value == null ? "" : value.replace("\"", "");
                        if (!"true".equals(v)) MainActivity.super.onBackPressed();
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingApple) {
            awaitingApple = false;
            runJs("window.onAppleBack && window.onAppleBack()");
        }
    }

    private void runJs(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (web != null) web.evaluateJavascript(code, null);
            }
        });
    }

    private void toastMsg(final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /* ======================= 原生桥 ======================= */
    public class Bridge {

        @JavascriptInterface
        public void toast(String msg) { toastMsg(msg); }

        /** 打开外部链接（浏览器） */
        @JavascriptInterface
        public String openUrl(String url) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) == null) return "0";
                startActivity(i);
                return "1";
            } catch (Exception e) {
                return "0";
            }
        }

        /** Apple 登录：跳转浏览器完成 Apple ID 授权 */
        @JavascriptInterface
        public String appleSignIn() {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://appleid.apple.com/sign-in"));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) == null) return "0";
                awaitingApple = true;
                startActivity(i);
                return "1";
            } catch (Exception e) {
                return "0";
            }
        }

        @JavascriptInterface
        public String version() { return "1.0.1"; }

        /** AI 问答：payload = {messages:[...], cfg:{endpoint,model,key}} */
        @JavascriptInterface
        public void chat(final String payloadJson, final String reqId) {
            new Thread(new Runnable() {
                @Override public void run() {
                    String[] r;
                    try {
                        JSONObject p = new JSONObject(payloadJson);
                        JSONArray messages = p.optJSONArray("messages");
                        JSONObject cfg = p.optJSONObject("cfg");

                        if (cfg != null && cfg.optString("endpoint", "").length() > 0) {
                            r = callOpenAI(cfg.optString("endpoint"),
                                    cfg.optString("model", ""),
                                    cfg.optString("key", ""), messages);
                        } else if (hasBuiltinKey()) {
                            // 默认走内置 Gen 通道（带 Key，稳定、多轮）
                            r = callGen(trimHistory(messages));
                            if (r == null) r = callPlain(buildPrompt(messages));
                        } else {
                            r = callPlain(buildPrompt(messages));
                            if (r == null) r = callOpenAI(POLL_CHAT, "", "", messages);
                        }
                    } catch (Exception e) {
                        r = new String[]{"0", "请求出错：" + e.getMessage(), "0"};
                    }

                    boolean ok = r != null && "1".equals(r[0]);
                    String text = r == null ? "网络连接失败，请检查网络后重试。" : r[1];
                    int retry = 0;
                    if (!ok && r != null && r.length > 2) {
                        try { retry = Integer.parseInt(r[2]); } catch (Exception ignored) { }
                    }

                    JSONObject out = new JSONObject();
                    try {
                        out.put("ok", ok);
                        out.put("text", text);
                        out.put("retryAfter", retry);
                    } catch (Exception ignored) { }

                    runJs("window.onAIReply && window.onAIReply(" + JSONObject.quote(reqId)
                            + "," + JSONObject.quote(out.toString()) + ")");
                }
            }).start();
        }
    }

    /* ======================= 提示词组装 ======================= */

    /**
     * 内置免费通道的提示词：只发用户原话。
     * 该通道对「指令式」提示词会返回 400，且 URL 过长会丢参数，因此这里保持纯文本、控长度。
     * 配置了自有 API 的用户走 callOpenAI，可直接带上 system 与多轮上下文。
     */
    private String buildPrompt(JSONArray messages) {
        if (messages == null) return "你好";
        String last = "";
        for (int i = messages.length() - 1; i >= 0; i--) {
            JSONObject m = messages.optJSONObject(i);
            if (m == null) continue;
            if ("user".equals(m.optString("role", ""))) {
                last = m.optString("content", "").replace("\r", " ").replace("\n", " ").trim();
                break;
            }
        }
        if (last.length() == 0) last = "你好";
        String user = normalizePunct(last);
        while (user.length() > 6) {
            try {
                if (URLEncoder.encode(user, "UTF-8").length() <= 760) return user;
            } catch (Exception ignored) { }
            user = user.substring(0, user.length() - Math.max(1, user.length() / 6));
        }
        return user;
    }

    /**
     * 免费通道对全角标点（如「，」）会返回 400，这里统一转成半角再发送；
     * 界面里展示的仍是用户原始文字。
     */
    private String normalizePunct(String s) {
        return s.replace('\uff0c', ',')
                .replace('\u3002', '.')
                .replace('\uff1f', '?')
                .replace('\uff01', '!')
                .replace('\uff1a', ':')
                .replace('\uff1b', ';')
                .replace('\u3001', ',')
                .replace('\uff08', '(')
                .replace('\uff09', ')')
                .replace('\u201c', '"')
                .replace('\u201d', '"')
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace("\u2026", "...");
    }

    /* ======================= HTTP ======================= */

    /** 纯文本通道（GET） */
    private String[] callPlain(String prompt) {
        String[] r = callPlainOnce(prompt);
        for (int i = 0; i < 2 && r != null && "0".equals(r[0]) && "0".equals(r[2])
                && (r[1].contains("400") || r[1].contains("503") || r[1].contains("服务暂时") || r[1].contains("不太稳定")); i++) {
            try { Thread.sleep(900); } catch (InterruptedException ignored) { }
            r = callPlainOnce(prompt);
        }
        return r;
    }

    private String[] callPlainOnce(String prompt) {
        HttpURLConnection conn = null;
        try {
            String url = POLL_TEXT + URLEncoder.encode(prompt, "UTF-8") + "?model=" + POLL_MODEL;
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(70000);
            conn.setRequestProperty("Accept", "text/plain");
            conn.setRequestProperty("User-Agent", "CiciApp/1.0 (Android)");
            int code = conn.getResponseCode();
            String raw = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code == 402 || code == 429 || raw.contains("Free limit") || raw.contains("FREE_LIMIT")) {
                return new String[]{"0", limitText(raw), String.valueOf(limitSeconds(raw, 30))};
            }
            if (code == 400 || code >= 500) {
                return new String[]{"0", "内置免费通道这会儿不太稳定，稍后再试一次；也可以在设置里填自己的 API Key（长按「内容由 AI 生成」）。", "0"};
            }
            if (code < 200 || code >= 300) {
                return new String[]{"0", "服务暂时不可用（" + code + "），稍后再试一次吧。", "0"};
            }
            raw = raw.trim();
            if (raw.length() == 0 || raw.startsWith("{")) {
                return null;
            }
            return new String[]{"1", raw, "0"};
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /* ======================= 内置 Gen 通道 ======================= */

    private boolean hasBuiltinKey() {
        String k = BuildKey.POLL_KEY;
        return k != null && k.startsWith("sk_") && k.length() > 10;
    }

    /** 控制上下文长度：system + 最近 10 条，单条最多 2000 字 */
    private JSONArray trimHistory(JSONArray messages) {
        JSONArray out = new JSONArray();
        if (messages == null) return out;
        int from = Math.max(0, messages.length() - 10);
        for (int i = from; i < messages.length(); i++) {
            JSONObject m = messages.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role", "user");
            String content = m.optString("content", "");
            if (content.length() > 2000) content = content.substring(0, 2000);
            JSONObject o = new JSONObject();
            try {
                o.put("role", role);
                o.put("content", content);
                out.put(o);
            } catch (Exception ignored) { }
        }
        if (out.length() == 0) {
            JSONObject o = new JSONObject();
            try { o.put("role", "user"); o.put("content", "你好"); out.put(o); } catch (Exception ignored) { }
        }
        return out;
    }

    private String[] callGen(JSONArray messages) {
        String[] r = callGenOnce(messages, GEN_MODEL);
        if (r != null && "0".equals(r[0]) && "0".equals(r[2])) {
            try { Thread.sleep(700); } catch (InterruptedException ignored) { }
            String[] r2 = callGenOnce(messages, GEN_FALLBACK);
            if (r2 != null && "1".equals(r2[0])) return r2;
        }
        return r;
    }

    private String[] callGenOnce(JSONArray messages, String model) {
        HttpURLConnection conn = null;
        try {
            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("messages", messages);
            body.put("temperature", 0.7);
            body.put("max_tokens", 1500);
            body.put("stream", false);

            conn = (HttpURLConnection) new URL(GEN_URL).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(80000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + BuildKey.POLL_KEY);
            conn.setRequestProperty("User-Agent", "CiciApp/1.1 (Android)");
            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            String raw = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());

            if (code == 402 || code == 429 || raw.contains("Free limit") || raw.contains("FREE_LIMIT")) {
                return new String[]{"0", limitText(raw), String.valueOf(limitSeconds(raw, 20))};
            }
            if (code == 401 || code == 403) {
                return new String[]{"0", "内置通道的密钥失效了，换个 Key 就能继续；也可以在设置里填自己的 API Key（长按「内容由 AI 生成」）。", "0"};
            }
            if (code < 200 || code >= 300) {
                return new String[]{"0", "网络波动，重试一下…", "0"};
            }
            String content = "";
            try {
                JSONObject d = new JSONObject(raw);
                content = d.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "");
            } catch (Exception ignored) { }
            content = content == null ? "" : content.trim();
            if (content.length() == 0) return new String[]{"0", "这次没生成出内容，再问我一次？", "0"};
            return new String[]{"1", content, "0"};
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** OpenAI 兼容接口 */
    private String[] callOpenAI(String endpoint, String model, String key, JSONArray messages) {
        HttpURLConnection conn = null;
        try {
            JSONObject body = new JSONObject();
            if (model != null && model.length() > 0) body.put("model", model);
            body.put("messages", messages);
            body.put("temperature", 0.8);
            body.put("stream", false);
            body.put("max_tokens", 1200);

            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(70000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            if (key != null && key.length() > 0) {
                conn.setRequestProperty("Authorization", "Bearer " + key);
            }
            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes("UTF-8"));
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            String raw = readAll(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());

            if (code == 402 || code == 429 || raw.contains("Free limit") || raw.contains("FREE_LIMIT")) {
                return new String[]{"0", limitText(raw), String.valueOf(limitSeconds(raw, 30))};
            }
            if (code == 400 || code >= 500) {
                return new String[]{"0", "内置免费通道这会儿不太稳定，稍后再试一次；也可以在设置里填自己的 API Key（长按「内容由 AI 生成」）。", "0"};
            }
            if (code < 200 || code >= 300) {
                return new String[]{"0", "服务暂时不可用（" + code + "），稍后再试一次吧。", "0"};
            }
            JSONObject json = new JSONObject(raw);
            JSONArray choices = json.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                return new String[]{"0", "AI 没有给出回复，请再试一次。", "0"};
            }
            JSONObject choice = choices.getJSONObject(0);
            JSONObject msg = choice.optJSONObject("message");
            String content = msg != null ? msg.optString("content", "") : choice.optString("text", "");
            if (content == null || content.trim().length() == 0) {
                return new String[]{"0", "AI 没有给出回复，请再试一次。", "0"};
            }
            return new String[]{"1", content.trim(), "0"};
        } catch (Exception e) {
            return new String[]{"0", "网络请求失败，请检查网络后重试。", "0"};
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** 从限流返回里解析等待秒数 */
    private int limitSeconds(String raw, int def) {
        try {
            int i = raw.indexOf("wait ");
            if (i < 0) i = raw.indexOf("Retry after ");
            if (i >= 0) {
                StringBuilder num = new StringBuilder();
                for (int j = i + 5; j < raw.length() && num.length() < 3; j++) {
                    char c = raw.charAt(j);
                    if (c >= '0' && c <= '9') num.append(c);
                    else if (num.length() > 0) break;
                }
                if (num.length() > 0) return Integer.parseInt(num.toString());
            }
        } catch (Exception ignored) { }
        return def;
    }

    private String limitText(String raw) {
        int s = limitSeconds(raw, 30);
        return "免费通道每分钟只能聊一句，等 " + s + " 秒我再回答你～";
    }

    private String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append("\n");
        br.close();
        return sb.toString();
    }
}
