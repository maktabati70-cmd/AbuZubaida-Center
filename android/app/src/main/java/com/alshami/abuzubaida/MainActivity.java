package com.alshami.abuzubaida;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;

/** الواجهة: شاشة بدء ثم الواجهة الكاملة للمركز من الخادم المحلي داخل الهاتف. */
public class MainActivity extends Activity {
    private static final String BASE = "http://127.0.0.1:" + EngineService.PORT + "/";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private LinearLayout splash;
    private TextView statusText;
    private Button retry;
    private View customView;
    private WebChromeClient.CustomViewCallback customCallback;
    private WebView printView;
    private LinearLayout readerBox;     // المتصفح الداخلي: يفتح صفحة المقال ليجتاز المستخدم التحقق بنفسه
    private WebView readerWeb;
    private String readerId;
    private volatile boolean waiting = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#02060E"));
        buildWebView();
        buildSplash();
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        startEngine();
        waitForServer();
    }

    private void startEngine() {
        Intent i = new Intent(this, EngineService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    private void buildSplash() {
        splash = new LinearLayout(this);
        splash.setOrientation(LinearLayout.VERTICAL);
        splash.setGravity(Gravity.CENTER);
        splash.setBackgroundColor(Color.parseColor("#02060E"));
        int p = dp(28);
        splash.setPadding(p, p, p, p);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        splash.addView(logo, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView title = new TextView(this);
        title.setText("مركز أبو زبيدة للتتبع والرصد");
        title.setTextColor(Color.parseColor("#E6F3FF"));
        title.setTextSize(21);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(18), 0, dp(4));
        splash.addView(title);

        TextView sub = new TextView(this);
        sub.setText("ABU ZUBAIDA · OSINT CENTER");
        sub.setTextColor(Color.parseColor("#1EA7FF"));
        sub.setTextSize(11);
        sub.setLetterSpacing(0.2f);
        sub.setGravity(Gravity.CENTER);
        splash.addView(sub);

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
        lp.topMargin = dp(30);
        splash.addView(pb, lp);

        statusText = new TextView(this);
        statusText.setText("جارٍ تشغيل المحرك…");
        statusText.setTextColor(Color.parseColor("#8DB2D8"));
        statusText.setTextSize(14);
        statusText.setGravity(Gravity.CENTER);
        statusText.setPadding(0, dp(16), 0, 0);
        splash.addView(statusText);

        retry = new Button(this);
        retry.setText("إعادة المحاولة");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(v -> restartApp());
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(18);
        splash.addView(retry, rp);

        root.addView(splash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildWebView() {
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#02060E"));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        s.setSupportZoom(false);                 // الصفحة بحجم الشاشة: بلا تكبير ولا تحريك جانبي
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + " AbuZubaidaApp");
        web.addJavascriptInterface(new Bridge(), "AndroidBridge");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handleUrl(req.getUrl().toString());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                view.evaluateJavascript("window.print=function(){AndroidBridge.print(document.title||'')};", null);
                if (splash.getVisibility() == View.VISIBLE && url.startsWith(BASE)) {
                    splash.animate().alpha(0f).setDuration(250).withEndAction(() -> splash.setVisibility(View.GONE)).start();
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                // روابط النوافذ الجديدة (target=_blank): نلتقط العنوان ونفتحه بالطريقة المناسبة
                WebView tmp = new WebView(MainActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                        String u = req.getUrl().toString();
                        if (!handleUrl(u)) web.loadUrl(u);
                        v.destroy();
                        return true;
                    }
                });
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(tmp);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                customView = view;
                customCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }

            @Override
            public void onHideCustomView() {
                if (customView != null) root.removeView(customView);
                customView = null;
                if (customCallback != null) customCallback.onCustomViewHidden();
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** يعيد true إن فُتح الرابط خارج التطبيق. */
    private boolean handleUrl(String url) {
        if (url.startsWith(BASE)) {
            String path = url.substring(BASE.length() - 1);
            if (path.startsWith("/go/")) {          // فتح المقال في موقعه الأصلي: في المتصفح
                openExternal(url);
                return true;
            }
            return false;                            // صفحات المركز تبقى داخل التطبيق
        }
        if (url.startsWith("about:") || url.startsWith("data:") || url.startsWith("blob:")) return false;
        openExternal(url);
        return true;
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
        }
    }

    private void waitForServer() {
        if (waiting) return;
        waiting = true;
        new Thread(() -> {
            long start = System.currentTimeMillis();
            while (System.currentTimeMillis() - start < 180_000) {
                if (ping()) {
                    waiting = false;
                    ui.post(() -> web.loadUrl(BASE));
                    return;
                }
                String st = EngineService.status();
                ui.post(() -> showStatus(st));
                try {
                    Thread.sleep(700);
                } catch (InterruptedException e) {
                    return;
                }
            }
            waiting = false;
            ui.post(() -> {
                statusText.setText("تأخر تشغيل المحرك أكثر من المعتاد.");
                retry.setVisibility(View.VISIBLE);
            });
        }, "wait-server").start();
    }

    private void showStatus(String json) {
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            String err = o.optString("error", "");
            if (!err.isEmpty()) {
                statusText.setText("تعذّر تشغيل المحرك:\n" + err.substring(Math.max(0, err.length() - 400)));
                statusText.setTextIsSelectable(true);
                retry.setVisibility(View.VISIBLE);
                return;
            }
            String stage = o.optString("stage", "");
            if (!stage.isEmpty()) statusText.setText(stage + "…" + (stage.contains("المحرك") ? "\n(أول تشغيل قد يستغرق نصف دقيقة)" : ""));
        } catch (Exception ignored) {
        }
    }

    private boolean ping() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(BASE + "api/meta").openConnection();
            c.setConnectTimeout(800);
            c.setReadTimeout(4000);
            int code = c.getResponseCode();
            c.disconnect();
            return code == 200;
        } catch (Exception e) {
            return false;
        }
    }

    private void restartApp() {
        Intent i = Intent.makeRestartActivityTask(new ComponentName(this, MainActivity.class));
        startActivity(i);
        Runtime.getRuntime().exit(0);
    }

    private void printWebView(WebView v, String title) {
        PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
        String name = (title == null || title.isEmpty()) ? "مركز أبو زبيدة" : title;
        pm.print(name, v.createPrintDocumentAdapter(name), new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
    }

    /** وظائف يستدعيها كود الواجهة: الطباعة وحفظ PDF، وإعادة التشغيل بعد التحديث، والمشاركة. */
    private class Bridge {
        @JavascriptInterface
        public void print(String title) {
            ui.post(() -> printWebView(web, title));
        }

        @JavascriptInterface
        public void printHtml(String html, String title) {
            ui.post(() -> {
                printView = new WebView(MainActivity.this);
                printView.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView v, String url) {
                        ui.postDelayed(() -> printWebView(v, title), 600);
                    }
                });
                printView.loadDataWithBaseURL(BASE, html, "text/html", "utf-8", null);
            });
        }

        @JavascriptInterface
        public void openReader(String url, String id) {
            ui.post(() -> showReader(url, id));
        }

        @JavascriptInterface
        public void restart() {
            ui.post(MainActivity.this::restartApp);
        }

        @JavascriptInterface
        public void share(String text) {
            ui.post(() -> {
                Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(s, "مشاركة"));
            });
        }

        @JavascriptInterface
        public void openExternal(String url) {
            ui.post(() -> MainActivity.this.openExternal(url));
        }
    }

    private void showReader(String url, String id) {
        closeReader();
        readerId = id;
        readerBox = new LinearLayout(this);
        readerBox.setOrientation(LinearLayout.VERTICAL);
        readerBox.setBackgroundColor(Color.WHITE);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor("#15181C"));
        int p = dp(6);
        bar.setPadding(p, p, p, p);

        Button close = new Button(this);
        close.setText("إغلاق");
        close.setOnClickListener(v -> closeReader());
        bar.addView(close);

        TextView hint = new TextView(this);
        hint.setText("أكمل التحقق إن ظهر، ثم اضغط «استخراج النص»");
        hint.setTextColor(Color.parseColor("#DDE6EE"));
        hint.setTextSize(12);
        hint.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button grab = new Button(this);
        grab.setText("استخراج النص");
        grab.setOnClickListener(v -> grabReader());
        bar.addView(grab);

        readerBox.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        readerWeb = new WebView(this);
        WebSettings rs = readerWeb.getSettings();
        rs.setJavaScriptEnabled(true);
        rs.setDomStorageEnabled(true);
        rs.setLoadWithOverviewMode(true);
        rs.setUseWideViewPort(true);
        rs.setSupportZoom(true);
        rs.setBuiltInZoomControls(true);
        rs.setDisplayZoomControls(false);
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(readerWeb, true);
        readerWeb.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String u = req.getUrl().toString();
                return !(u.startsWith("http://") || u.startsWith("https://"));   // روابط التطبيقات الأخرى لا تُفتح هنا
            }
        });
        readerBox.addView(readerWeb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(readerBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        readerWeb.loadUrl(url);
    }

    private void closeReader() {
        if (readerBox != null) {
            root.removeView(readerBox);
            if (readerWeb != null) readerWeb.destroy();
        }
        readerBox = null;
        readerWeb = null;
    }

    private void grabReader() {
        if (readerWeb == null) return;
        final String id = readerId;
        final String pageUrl = readerWeb.getUrl();
        readerWeb.evaluateJavascript("document.documentElement.outerHTML", v -> {
            String html;
            try {
                html = new org.json.JSONArray("[" + v + "]").getString(0);
            } catch (Exception e) {
                html = "";
            }
            final String body = html;
            new Thread(() -> {
                String res;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(BASE + "api/article/" + Uri.encode(id) + "/html").openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setConnectTimeout(3000);
                    c.setReadTimeout(120000);
                    c.setRequestProperty("Content-Type", "text/html; charset=utf-8");
                    c.setRequestProperty("X-Page-Url", pageUrl == null ? "" : pageUrl);
                    c.getOutputStream().write(body.getBytes("UTF-8"));
                    java.io.InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    res = out.toString("UTF-8");
                    c.disconnect();
                } catch (Exception e) {
                    res = "{\"ok\":false,\"error\":\"تعذّر الاتصال بالمحرك\"}";
                }
                final String json = res;
                ui.post(() -> {
                    boolean ok = json.contains("\"ok\": true") || json.contains("\"ok\":true");
                    if (ok) closeReader();
                    web.evaluateJavascript("window.__readerDone&&window.__readerDone(" + org.json.JSONObject.quote(id) + "," + json + ")", null);
                });
            }).start();
        });
    }

    @Override
    public void onBackPressed() {
        if (readerBox != null) {
            if (readerWeb != null && readerWeb.canGoBack()) readerWeb.goBack();
            else closeReader();
            return;
        }
        if (customView != null) {
            web.getWebChromeClient();
            if (customCallback != null) customCallback.onCustomViewHidden();
            root.removeView(customView);
            customView = null;
            return;
        }
        web.evaluateJavascript("window.__androidBack?window.__androidBack():false", v -> {
            if ("true".equals(v)) return;
            if (web.canGoBack()) web.goBack();
            else moveTaskToBack(true);           // يبقى المركز يعمل في الخلفية
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        if (splash.getVisibility() == View.VISIBLE && !waiting) waitForServer();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
