package com.zichi.quench;

import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
    static final int VERSION_CODE = 21;
    static final String VERSION_NAME = "4.17.1";

    private static final String APP_HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + APP_HOST + "/index.html";
    private static final String UPDATE_URL =
            "https://zichi-d6g4hl1uo44213fbe-1325799323.tcloudbaseapp.com/app-update.json";
    private static final int FILE_CHOOSER_REQUEST = 1001;

    private static final String CHANGELOG_TITLE = "本次更新内容";
    private static final int FIRST_CHANGELOG_CODE = 9;

    private static String versionNameFor(int code) {
        switch (code) {
            case 9: return "4.12";
            case 10: return "4.12.1";
            case 11: return "4.12.2";
            case 12: return "4.12.3";
            case 13: return "4.12.4";
            case 14: return "4.12.5";
            case 15: return "4.13.0";
            case 16: return "4.14.0";
            case 17: return "4.15.0";
            case 18: return "4.15.1";
            case 19: return "4.16.0";
            case 20: return "4.17.0";
            case 21: return "4.17.1";
            default: return "";
        }
    }

    /* 面向用户的更新内容：只写功能新增与调整，不写界面 / 视觉优化 */
    private static String changelogFor(int code) {
        switch (code) {
            case 9:
                return "• 新增同行「请帮帮我」呼救：一键向好友求助，好友可接起并用「拉你一把」「敲敲门」「一起呼吸 60 秒」和快捷短语陪伴；60 秒无人接自动进入自救页（即时动作 + 心理援助热线）。\n" +
                        "• 新增「愿意接收同行呼救」开关：关闭后好友的呼救不会通知到你。";
            case 10:
                return "• 安装或更新到新版本后，首次启动自动展示本次更新内容。";
            case 11:
                return "• 新增手机通知提醒：每晚 20:00 提醒你回来打卡；重启手机后提醒自动恢复。";
            case 12:
                return "• 跨版本升级时，「本次更新内容」会按版本顺序列出你错过的新功能，不再只看当前一版。";
            case 13:
                return "• 「本次更新内容」只保留功能新增与调整，不再展示界面 / 视觉优化类说明。";
            case 14:
                return "• 修复：安装新版本后启动闪退、打不开的问题。";
            case 15:
                return "• 新增手机互动通知：收到同行呼救、好友申请、申请通过或同行打气时，手机会提醒你，点通知直达对应页面；App 在后台也会定时检查。\n" +
                        "• 新增陪伴「点一首 / 醒一醒」：陪伴时，接听方可以为对方点播燃歌片段或发送醒一醒语音；对方会收到大字歌词/喊醒卡，播放时陪伴音乐自动压低、播完恢复。\n" +
                        "• 调整底栏与「请帮帮我」：底栏新增独立「请帮帮我」（QUENCH）入口，呼救从「好友」页拆出；好友页只保留同行关系，请帮帮我页可查看此刻在线的同行。";
            case 16:
                return "• 探索全新改版为《深夜的房间》：走完布置房间、遇见访客、按住光点冲浪、岔路口手势选择和第二天早上五个环节，不同选择会遇见不同访客、走向 5 种结局，并生成睡眠 / 精力 / 情绪 / 自我信任四项状态、模式发现与「如果—那么」便签；新增 4 只访客图鉴、约 2 分钟的「冲动剖面舱」三维画像（可重测对比）与「夜航手账」。\n" +
                        "• 「请帮帮我」页改为「找好友 / 缓口气 / 心理热线」三入口：新增「缓口气」15 秒全屏陪伴，跟着微光与语音鼓励缓一缓，可提前结束；15 秒后仍未缓过来会给出请帮帮我、找好友、心理热线 12356 和先回首页的兜底选择；心理热线可一键拨打 12356。\n" +
                        "• 陪伴新增三档状态反馈：「我还在撑 / 好一点了 / 已经好多了」，求助端一键告诉对方自己的状态，协助端同步收到反馈提示；协助端点的歌和「醒一醒」按发送顺序排队播放，不互相打断，点歌卡片 5 秒后自动收成小唱片，点小唱片可重新展开且不打断播放。\n" +
                        "• 调整陪伴结束与安卓震动：求助端改为按住中央微光 3 秒结束陪伴（带圆弧进度和震动反馈，松手可取消）；安卓手机在陪伴按住 / 松手、冲浪与岔路口等操作中恢复震动提示。\n" +
                        "• 调整称呼与记录页：全站「同行」统一称为「好友」；「我的」页新增「诱因分析」入口，按次数展示全部诱因与占比，无记录时显示温和的空状态。";
            case 17:
                return "• 「请帮帮我」入口调整为「缓口气 / 骂醒我 / 心理热线 12356」，移除「找好友」入口；长按「骂醒我」1.5 秒进入全屏警示，五段语音逐句同步歌词式大字，并展示长期纵欲与反复破戒的身体提醒和可立即执行的行动指令；支持暂停/继续、再骂一遍、展开语音全文与拨打心理热线。\n" +
                        "• 「缓口气」改为 5 套完整语音随机播放，每套 5 句字幕并尽量不连续重复；15 秒后仍可点击「我缓过来了，返回」直接回到「请帮帮我」页，不再出现找好友或兜底救援页。\n" +
                        "• 探索页新增《守夜人 · 七夜》卡牌守夜：七夜进度、每夜行动牌与夜规、冲动/护盾/灯芯机制、三选一补给与遗物，天亮回复灯芯并解锁守夜札记；自动存档可继续，失守可复盘重试。原有《深夜的房间》、访客图鉴、冲动剖面舱与夜航手账保留。\n" +
                        "• 扩充每日金句与小小熄陪伴文案，补充长期纵欲与反复破戒对睡眠、精力、专注和情绪的影响提醒，以及可立即执行的小行动。";
            case 18:
                return "• 修复部分手机内置浏览器中「请帮帮我」页底部「先稳住」入口被遮挡、显示不全的问题。";
            case 19:
                return "• 调整「请帮帮我」页「骂醒我」长按操作：新增长按起步确认，按住时实时显示进度，松手立即取消，减少误触。";
            case 20:
                return "• 新增启动进入页：首次打开时展示进入场景后进入注册流程，已注册用户快速通过，点击即可跳过。\n" +
                        "• 修复从其他页签切回首页时出现的短暂闪动。\n" +
                        "• 「探索」全新改版为《小小熄的欲望研究所》：新增冲动冲浪室、加码机器、失眠钟楼、羞耻镜湖、回声峡谷、线索迷宫六个可亲手操作的心理小实验，并新增心火碎片、守夜背包与「我的守夜灯塔」个人守夜计划。";
            case 21:
                return "• 修复首页各区块之间留白过大、整体显空的问题：区块间距恢复紧凑，主卡片自适应拉长。";
            default:
                return "";
        }
    }

    private static volatile boolean appForeground = false;
    private final Object routeLock = new Object();
    private String pendingNotifyRoute = null;

    public static boolean isAppForeground() { return appForeground; }

    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private boolean updateChecked = false;
    private boolean pageLoaded = false;
    private int safeTopDp = 0;
    private int safeBottomDp = 0;
    private String pendingApkUrl = null;
    private String pendingInstallPath = null;
    private boolean waitingInstallPermission = false;
    private boolean waitingInstallAfterDownload = false;
    private boolean updateDownloading = false;
    private boolean installChangelogShown = false;
    private AlertDialog updateDialog;
    private ProgressBar updateProgressBar;
    private TextView updateProgressText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 通知初始化失败绝不能阻塞页面启动
        try {
            NotificationHelper.ensureChannel(this);
            NotificationHelper.scheduleDailyReminder(this);
            NotificationHelper.scheduleInteractionPoll(this);
        } catch (Exception ignored) {
        }
        handleNotificationIntent(getIntent());
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1003);
                }
            } catch (Exception ignored) {
            }
        }

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#FBF9F3"));
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    applyInsets30(insets);
                } else {
                    int top = insets.getSystemWindowInsetTop();
                    int bottom = insets.getSystemWindowInsetBottom();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && insets.getDisplayCutout() != null) {
                        top = Math.max(top, insets.getDisplayCutout().getSafeInsetTop());
                    }
                    updateSafeInsets(top, bottom);
                }
                return insets;
            }
        });
        webView.addJavascriptInterface(new NativeBridge(), "QuenchNative");

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(100);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (APP_HOST.equals(uri.getHost())) {
                    WebResourceResponse local = serveLocalAsset(uri);
                    if (local != null) return local;
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (APP_HOST.equals(uri.getHost())) return false;
                if ("http".equals(scheme) || "https".equals(scheme)) {
                    openExternal(uri.toString());
                    return true;
                }
                if ("file".equals(scheme)) return true;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageLoaded = true;
                applySafeInsetsToPage();
                if (!installChangelogShown) {
                    view.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            showInstallChangelogIfNeeded();
                        }
                    }, 500);
                }
                if (!updateChecked) {
                    updateChecked = true;
                    view.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            checkForUpdate(false);
                        }
                    }, 1200);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                try {
                    startActivityForResult(Intent.createChooser(intent, "选择头像"), FILE_CHOOSER_REQUEST);
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
                return true;
            }
        });

        setContentView(webView);
        setupSystemBars();
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
    }

    private void setupSystemBars() {
        Window w = getWindow();
        // 全面屏：内容延伸到状态栏、导航栏与刘海区域，系统栏透明只留图标
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setupEdgeToEdge30();
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private void setupEdgeToEdge30() {
        Window w = getWindow();
        w.getDecorView();
        w.setDecorFitsSystemWindows(false);
        WindowInsetsController controller = w.getDecorView().getWindowInsetsController();
        if (controller != null) {
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        setBarIconAppearance(true);
    }

    @TargetApi(Build.VERSION_CODES.R)
    private void applyInsets30(WindowInsets insets) {
        Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        updateSafeInsets(i.top, i.bottom);
    }

    private void updateSafeInsets(int topPx, int bottomPx) {
        float density = getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        int topDp = Math.max(0, Math.round(topPx / density));
        int bottomDp = Math.max(0, Math.round(bottomPx / density));
        if (topDp == safeTopDp && bottomDp == safeBottomDp) return;
        safeTopDp = topDp;
        safeBottomDp = bottomDp;
        applySafeInsetsToPage();
    }

    private void applySafeInsetsToPage() {
        if (webView == null || !pageLoaded) return;
        String js = String.format(Locale.US,
                "(function(){if(window.__quenchSafeInsets){window.__quenchSafeInsets(%d,%d);}})();",
                safeTopDp, safeBottomDp);
        webView.evaluateJavascript(js, null);
    }

    private void setBarIconAppearance(boolean darkIcons) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setBarIconAppearance30(darkIcons);
        } else {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            if (darkIcons) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    @TargetApi(Build.VERSION_CODES.R)
    private void setBarIconAppearance30(boolean darkIcons) {
        WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
        if (controller == null) return;
        int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        controller.setSystemBarsAppearance(darkIcons ? mask : 0, mask);
    }

    private class NativeBridge {
        @JavascriptInterface
        public void showNotification(final String title, final String message) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    NotificationHelper.showNotification(MainActivity.this, title, message);
                }
            });
        }

        @JavascriptInterface
        public void setAuthSession(final String token, final boolean devMode) {
            try {
                NotificationHelper.saveAuthSession(MainActivity.this, token == null ? "" : token, devMode);
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void showInteractionNotification(final String title, final String message, final String route) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        NotificationHelper.showInteractionNotification(MainActivity.this, title, message, route);
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public String consumeRoute() {
            synchronized (routeLock) {
                String r = pendingNotifyRoute == null ? "" : pendingNotifyRoute;
                pendingNotifyRoute = null;
                return r;
            }
        }

        @JavascriptInterface
        public void vibrate(final String pattern) {
            try {
                final Vibrator v;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                    v = vm != null ? vm.getDefaultVibrator() : null;
                } else {
                    v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                }
                if (v == null || !v.hasVibrator()) return;
                if (pattern == null || pattern.trim().isEmpty() || "0".equals(pattern.trim())) {
                    v.cancel();
                    return;
                }
                final long[] raw = new long[64];
                int n = 0;
                for (String part : pattern.split(",")) {
                    if (n >= raw.length) break;
                    try {
                        long d = Long.parseLong(part.trim());
                        if (d >= 0) raw[n++] = d;
                    } catch (Exception ignored) {
                    }
                }
                if (n == 0) {
                    v.cancel();
                    return;
                }
                long[] timings = new long[n + 1];
                System.arraycopy(raw, 0, timings, 1, n);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(timings, -1));
                } else {
                    v.vibrate(timings, -1);
                }
            } catch (Exception ignored) {
            }
        }

        @JavascriptInterface
        public void checkUpdate() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    checkForUpdate(true);
                }
            });
        }

        @JavascriptInterface
        public void setDarkIcons(final boolean darkIcons) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (webView == null) return;
                    String url = webView.getUrl();
                    if (url == null || !url.startsWith("https://" + APP_HOST + "/")) return;
                    setBarIconAppearance(darkIcons);
                }
            });
        }
    }

    private String mimeFor(String path) {
        String p = path.toLowerCase();
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".jpg") || p.endsWith(".jpeg")) return "image/jpeg";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".wav")) return "audio/wav";
        if (p.endsWith(".mp3")) return "audio/mpeg";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".js")) return "application/javascript";
        return "application/octet-stream";
    }

    private WebResourceResponse serveLocalAsset(Uri uri) {
        String path = uri.getPath();
        if (path == null || path.isEmpty() || "/".equals(path)) path = "/index.html";
        String assetPath = "www" + path;
        try {
            InputStream is = getAssets().open(assetPath);
            return new WebResourceResponse(mimeFor(path), "utf-8", is);
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER_REQUEST) {
            if (filePathCallback != null) {
                Uri[] results = null;
                if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{return window.appBack ? window.appBack() : false;}catch(e){return false;}})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (!"true".equals(value)) {
                            finish();
                        }
                    }
                });
    }

    private void showToastOnUi(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && !isDestroyed()) {
                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private boolean wasAppUpdated() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.lastUpdateTime - info.firstInstallTime > 5000L;
        } catch (Exception e) {
            return false;
        }
    }

    private void showInstallChangelogIfNeeded() {
        if (isFinishing() || isDestroyed()) return;
        SharedPreferences sp = getPreferences(MODE_PRIVATE);
        int lastShown = sp.getInt("last_changelog_version", 0);
        if (lastShown >= VERSION_CODE) {
            installChangelogShown = true;
            return;
        }
        installChangelogShown = true;

        boolean upgraded = lastShown > 0 || (lastShown == 0 && wasAppUpdated());
        int startCode;
        if (lastShown > 0) {
            startCode = Math.max(lastShown + 1, FIRST_CHANGELOG_CODE);
        } else if (upgraded) {
            // 旧版本没有记录过 last_changelog_version，升级到新版时补展示自基线版本以来的全部功能变化
            startCode = FIRST_CHANGELOG_CODE;
        } else {
            // 全新安装只展示当前版本的功能说明
            startCode = VERSION_CODE;
        }

        StringBuilder sb = new StringBuilder();
        for (int c = startCode; c <= VERSION_CODE; c++) {
            String lines = changelogFor(c);
            if (lines.isEmpty()) continue;
            if (sb.length() > 0) sb.append("\n\n");
            sb.append("v").append(versionNameFor(c)).append("\n").append(lines);
        }
        if (sb.length() == 0) return;

        sp.edit().putInt("last_changelog_version", VERSION_CODE).apply();
        String header = (upgraded ? "已更新到 v" : "当前版本 v") + VERSION_NAME;
        new AlertDialog.Builder(this)
                .setTitle(CHANGELOG_TITLE)
                .setMessage(header + "\n\n" + sb)
                .setPositiveButton("开始使用", null)
                .setCancelable(true)
                .show();
    }

    private void checkForUpdate(final boolean manual) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                try {
                    URL url = new URL(UPDATE_URL + "?t=" + System.currentTimeMillis());
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("Cache-Control", "no-cache");
                    int code = conn.getResponseCode();
                    if (code != 200) {
                        if (manual) showToastOnUi("检查更新失败，请稍后重试");
                        return;
                    }
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    final JSONObject j = new JSONObject(sb.toString());
                    final int remoteCode = j.optInt("versionCode", 0);
                    if (remoteCode <= VERSION_CODE) {
                        if (manual) showToastOnUi("当前已是最新版本 v" + VERSION_NAME);
                        return;
                    }
                    final String remoteName = j.optString("versionName", "");
                    final String notes = j.optString("notes", "");
                    final String apkUrl = j.optString("apkUrl", "");
                    final boolean force = j.optBoolean("force", false);
                    if (apkUrl.isEmpty()) {
                        if (manual) showToastOnUi("更新信息异常，请稍后再试");
                        return;
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            AlertDialog.Builder b = new AlertDialog.Builder(MainActivity.this);
                            b.setTitle(remoteName.isEmpty() ? "发现新版本" : "发现新版本 v" + remoteName);
                            b.setMessage(notes.isEmpty() ? "有可用更新，是否立即更新？" : notes);
                            b.setPositiveButton("立即更新", (dialog, which) -> beginUpdateInstall(apkUrl));
                            if (force) {
                                b.setCancelable(false);
                            } else {
                                b.setNegativeButton("稍后", null);
                            }
                            b.show();
                        }
                    });
                } catch (Exception e) {
                    if (manual) showToastOnUi("检查更新失败，请检查网络后重试");
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private boolean needsInstallPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !getPackageManager().canRequestPackageInstalls();
    }

    private void beginUpdateInstall(final String apkUrl) {
        if (apkUrl == null || apkUrl.isEmpty()) return;
        if (needsInstallPermission()) {
            pendingApkUrl = apkUrl;
            askInstallPermission(true);
            return;
        }
        startUpdateDownload(apkUrl);
    }

    private void askInstallPermission(final boolean forDownload) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle("允许安装更新")
                .setMessage("下载完成后需要直接安装更新，请允许「熄 QUENCH」安装应用。")
                .setPositiveButton("去设置", (dialog, which) -> {
                    if (forDownload) waitingInstallPermission = true;
                    else waitingInstallAfterDownload = true;
                    try {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        waitingInstallPermission = false;
                        waitingInstallAfterDownload = false;
                        Toast.makeText(MainActivity.this, "无法打开安装权限设置", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", (dialog, which) -> {
                    if (forDownload) pendingApkUrl = null;
                    else pendingInstallPath = null;
                })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        appForeground = true;
        if (waitingInstallPermission) {
            waitingInstallPermission = false;
            if (pendingApkUrl != null) {
                if (!needsInstallPermission()) {
                    String url = pendingApkUrl;
                    pendingApkUrl = null;
                    startUpdateDownload(url);
                } else {
                    pendingApkUrl = null;
                    showToastOnUi("未获得安装权限，无法安装更新");
                }
            }
        }
        if (waitingInstallAfterDownload) {
            waitingInstallAfterDownload = false;
            if (pendingInstallPath != null) {
                if (!needsInstallPermission()) {
                    String path = pendingInstallPath;
                    pendingInstallPath = null;
                    launchInstaller(new File(path));
                } else {
                    pendingInstallPath = null;
                    showToastOnUi("未获得安装权限，无法安装更新");
                }
            }
        }
    }

    private void updateProgressUi(final int pct, final long done, final long total) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (updateDialog == null || !updateDialog.isShowing()) return;
                if (pct >= 0) updateProgressBar.setProgress(pct);
                String sizeText;
                if (total > 0) {
                    sizeText = String.format(Locale.US, "%.1f / %.1f MB",
                            done / 1048576.0, total / 1048576.0);
                    updateProgressText.setText("正在下载更新 " + pct + "%  ·  " + sizeText);
                } else {
                    sizeText = String.format(Locale.US, "%.1f MB", done / 1048576.0);
                    updateProgressText.setText("正在下载更新  ·  " + sizeText);
                }
            }
        });
    }

    private void startUpdateDownload(final String apkUrl) {
        if (updateDownloading || isFinishing() || isDestroyed()) return;
        updateDownloading = true;
        final File dir = new File(getCacheDir(), "updates");
        if (!dir.exists()) dir.mkdirs();
        final File apkFile = new File(dir, UpdateFileProvider.FILE_NAME);
        if (apkFile.exists()) apkFile.delete();

        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(22 * density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Math.round(8 * density), pad, 0);
        updateProgressText = new TextView(this);
        updateProgressText.setTextSize(14);
        updateProgressText.setText("正在下载更新 0%");
        box.addView(updateProgressText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        updateProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updateProgressBar.setMax(100);
        updateProgressBar.setProgress(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(12 * density);
        box.addView(updateProgressBar, lp);
        updateDialog = new AlertDialog.Builder(this)
                .setTitle("正在下载更新")
                .setView(box)
                .setCancelable(false)
                .create();
        updateDialog.show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                InputStream in = null;
                FileOutputStream out = null;
                try {
                    URL url = new URL(apkUrl);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setInstanceFollowRedirects(true);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("Cache-Control", "no-cache");
                    int code = conn.getResponseCode();
                    if (code != 200) throw new IOException("HTTP " + code);
                    long total = conn.getContentLengthLong();
                    in = conn.getInputStream();
                    out = new FileOutputStream(apkFile);
                    byte[] buf = new byte[8192];
                    long done = 0;
                    int lastPct = -1;
                    long lastUi = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        done += n;
                        int pct = total > 0 ? (int) Math.min(100, done * 100 / total) : -1;
                        long nowT = System.currentTimeMillis();
                        if ((pct >= 0 && pct != lastPct && nowT - lastUi >= 60)
                                || (pct < 0 && nowT - lastUi >= 200)
                                || (total > 0 && done >= total && pct != lastPct)) {
                            lastPct = pct;
                            lastUi = nowT;
                            updateProgressUi(pct, done, total);
                        }
                    }
                    out.flush();
                    out.close();
                    out = null;
                    if (total > 0 && done < total) throw new IOException("incomplete download");
                    final File finishedFile = apkFile;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (updateProgressBar != null) updateProgressBar.setProgress(100);
                            if (updateProgressText != null) updateProgressText.setText("下载完成，正在打开安装…");
                            if (updateDialog != null && updateDialog.isShowing()) updateDialog.dismiss();
                            updateDownloading = false;
                            installDownloadedApk(finishedFile);
                        }
                    });
                } catch (Exception e) {
                    try { if (out != null) out.close(); } catch (Exception ignored) {}
                    try { if (apkFile.exists()) apkFile.delete(); } catch (Exception ignored) {}
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (updateDialog != null && updateDialog.isShowing()) updateDialog.dismiss();
                            updateDownloading = false;
                            if (isFinishing() || isDestroyed()) return;
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("下载失败")
                                    .setMessage("更新包下载失败，请检查网络后重试。")
                                    .setPositiveButton("重试", (dialog, which) -> startUpdateDownload(apkUrl))
                                    .setNegativeButton("取消", null)
                                    .show();
                        }
                    });
                } finally {
                    try { if (in != null) in.close(); } catch (Exception ignored) {}
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private void installDownloadedApk(final File apkFile) {
        if (apkFile == null || !apkFile.exists() || apkFile.length() <= 0) {
            showToastOnUi("更新包无效，请稍后重试");
            return;
        }
        if (needsInstallPermission()) {
            pendingInstallPath = apkFile.getAbsolutePath();
            askInstallPermission(false);
            return;
        }
        launchInstaller(apkFile);
    }

    private void launchInstaller(File apkFile) {
        try {
            Uri apkUri = Uri.parse("content://" + UpdateFileProvider.AUTHORITY + "/" + UpdateFileProvider.FILE_NAME);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.setClipData(ClipData.newRawUri("apk", apkUri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开安装界面", Toast.LENGTH_SHORT).show();
        }
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "无法打开下载链接", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        appForeground = false;
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleNotificationIntent(intent);
        if (webView != null) {
            webView.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (webView == null) return;
                    webView.evaluateJavascript(
                            "(function(){try{if(window.consumeNativeRoute){window.consumeNativeRoute();}}catch(e){}})();",
                            null);
                }
            }, 350);
        }
    }

    private void handleNotificationIntent(Intent intent) {
        if (intent == null) return;
        try {
            String r = intent.getStringExtra(NotificationHelper.ROUTE_EXTRA);
            if (r != null && !r.isEmpty()) {
                synchronized (routeLock) {
                    pendingNotifyRoute = r;
                }
                intent.removeExtra(NotificationHelper.ROUTE_EXTRA);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        if (updateDialog != null && updateDialog.isShowing()) {
            try { updateDialog.dismiss(); } catch (Exception ignored) {}
        }
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}