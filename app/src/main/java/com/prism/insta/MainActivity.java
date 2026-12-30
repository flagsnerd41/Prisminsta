package com.prism.insta;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 1;
    private static final String PREFS = "prisminsta_prefs_v2";
    private static final String KEY_FOCUS = "focus_mode";
    private static final String KEY_HIDE_REELS = "hide_reels";
    private static final String KEY_HIDE_HOME = "hide_home_feed";
    private static final String KEY_HIDE_EXPLORE = "hide_explore";

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private String filterJs = "";
    private String iosDarkCss = "";

    private SharedPreferences prefs;
    private boolean focusMode = false;
    private boolean hideReels = false;
    private boolean hideHomeFeed = false;
    private boolean hideExplore = false;

    private String currentPath = "/";
    private String detectedProfilePath = "/accounts/edit/";
    private String loadedAvatarUrl = "";
    private Bitmap profileBitmapActive = null;
    private Bitmap profileBitmapIdle = null;
    private View activeTabView;
    private boolean isTabBarCollapsed = false;
    private LiquidGlassHelper glassHelper;

    // Native iOS 26 Liquid Glass views
    private View rootContainer;
    private View topScrim;
    private View topBar;
    private View loadProgressBar;
    private View bottomBlurContainer;
    private ImageView bottomBlurBackdrop;
    private View bottomScrim;
    private FrameLayout floatingPillContainer;
    private ImageView pillBlurBackdrop;
    private View activeTabBubble;
    private LinearLayout bottomTabBar;
    private View homeLogoGroup;
    private ImageButton btnTopLeftCreate;
    private ImageButton btnBack;
    private TextView topBarTitle;
    private LinearLayout btnFocusToggle;
    private ImageView iconFocusToggle;
    private TextView labelFocusToggle;
    private ImageButton btnActivity;

    private View tabHome;
    private View tabReels;
    private View tabDirect;
    private View tabSearch;
    private View tabProfile;
    private ImageView iconHome;
    private ImageView iconReels;
    private ImageView iconDirect;
    private ImageView iconSearch;
    private ImageView iconProfile;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        focusMode = prefs.getBoolean(KEY_FOCUS, false);
        hideReels = prefs.getBoolean(KEY_HIDE_REELS, false);
        hideHomeFeed = prefs.getBoolean(KEY_HIDE_HOME, false);
        hideExplore = prefs.getBoolean(KEY_HIDE_EXPLORE, false);

        filterJs = readAsset("filter.js");
        iosDarkCss = readAsset("ios_dark.css");

        bindViews();
        configureSystemBars();
        configureWebView();
        configureActions();
        glassHelper = new LiquidGlassHelper(
                this,
                web,
                floatingPillContainer,
                pillBlurBackdrop,
                bottomBlurContainer,
                bottomBlurBackdrop);
        updateFocusUi();
        updateTabState("/");

        // Position sliding Liquid Glass bubble once laid out
        floatingPillContainer.post(() -> moveBubbleTo(activeTabView, false));

        if (state == null || web.restoreState(state) == null) {
            web.loadUrl("https://www.instagram.com/");
        }
    }

    private void bindViews() {
        rootContainer = findViewById(R.id.rootContainer);
        topScrim = findViewById(R.id.topScrim);
        topBar = findViewById(R.id.topBar);
        loadProgressBar = findViewById(R.id.loadProgressBar);
        bottomBlurContainer = findViewById(R.id.bottomBlurContainer);
        bottomBlurBackdrop = findViewById(R.id.bottomBlurBackdrop);
        bottomScrim = findViewById(R.id.bottomScrim);
        floatingPillContainer = findViewById(R.id.floatingPillContainer);
        pillBlurBackdrop = findViewById(R.id.pillBlurBackdrop);
        activeTabBubble = findViewById(R.id.activeTabBubble);
        bottomTabBar = findViewById(R.id.bottomTabBar);
        homeLogoGroup = findViewById(R.id.homeLogoGroup);
        btnTopLeftCreate = findViewById(R.id.btnTopLeftCreate);
        btnBack = findViewById(R.id.btnBack);
        topBarTitle = findViewById(R.id.topBarTitle);
        btnFocusToggle = findViewById(R.id.btnFocusToggle);
        iconFocusToggle = findViewById(R.id.iconFocusToggle);
        labelFocusToggle = findViewById(R.id.labelFocusToggle);
        btnActivity = findViewById(R.id.btnActivity);
        web = findViewById(R.id.webView);

        tabHome = findViewById(R.id.tabHome);
        tabReels = findViewById(R.id.tabReels);
        tabDirect = findViewById(R.id.tabDirect);
        tabSearch = findViewById(R.id.tabSearch);
        tabProfile = findViewById(R.id.tabProfile);
        iconHome = findViewById(R.id.iconHome);
        iconReels = findViewById(R.id.iconReels);
        iconDirect = findViewById(R.id.iconDirect);
        iconSearch = findViewById(R.id.iconSearch);
        iconProfile = findViewById(R.id.iconProfile);
        activeTabView = tabHome;
    }

    private void configureSystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
        }

        final int baseBottomMargin = dp(14);
        final int barHeight = dp(52);
        rootContainer.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                setTopMargin(topBar, sys.top + dp(4));
                setTopMargin(loadProgressBar, sys.top + barHeight + dp(2));
                ViewGroup.LayoutParams scrimLp = topScrim.getLayoutParams();
                scrimLp.height = sys.top + dp(78);
                topScrim.setLayoutParams(scrimLp);

                ViewGroup.LayoutParams botScrimLp = bottomBlurContainer.getLayoutParams();
                botScrimLp.height = sys.bottom + dp(104);
                bottomBlurContainer.setLayoutParams(botScrimLp);

                FrameLayout.LayoutParams pillLp = (FrameLayout.LayoutParams) floatingPillContainer.getLayoutParams();
                pillLp.bottomMargin = sys.bottom + baseBottomMargin;
                floatingPillContainer.setLayoutParams(pillLp);
                return WindowInsets.CONSUMED;
            }
            return insets;
        });
    }

    private void setTopMargin(View v, int topPx) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        lp.topMargin = topPx;
        v.setLayoutParams(lp);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void configureWebView() {
        web.setBackgroundColor(Color.BLACK);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUserAgentString(ws.getUserAgentString().replace("; wv", ""));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ws.setForceDark(WebSettings.FORCE_DARK_ON);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new PrismBridge(), "PrismBridge");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (isAllowed(u)) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (ActivityNotFoundException ignored) { }
                return true;
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap favicon) {
                if (url != null && isInstagram(Uri.parse(url))) {
                    injectThemeAndFilter(v);
                }
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (url != null && isInstagram(Uri.parse(url))) {
                    injectThemeAndFilter(v);
                    pushConfigToWeb();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress >= 100) {
                    loadProgressBar.animate()
                            .scaleX(1f)
                            .setDuration(120)
                            .withEndAction(() -> {
                                loadProgressBar.setVisibility(View.INVISIBLE);
                                loadProgressBar.setScaleX(0f);
                            })
                            .start();
                } else {
                    loadProgressBar.setVisibility(View.VISIBLE);
                    loadProgressBar.animate().scaleX(Math.max(0.08f, newProgress / 100f)).setDuration(100).start();
                }
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    startActivityForResult(p.createIntent(), PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
    }

    private void configureActions() {
        homeLogoGroup.setOnClickListener(v -> {
            haptic(v);
            bounce(v);
            showIosSettingsSheet();
        });

        btnTopLeftCreate.setOnClickListener(v -> {
            haptic(v);
            bounce(v);
            web.evaluateJavascript(
                "(function(){" +
                "var b=document.querySelector('svg[aria-label=\"New post\"],svg[aria-label=\"Create\"]');" +
                "if(b&&b.closest('a,button,[role=\"button\"]')){b.closest('a,button,[role=\"button\"]').click();return;}" +
                "location.href='/create/select/';" +
                "})();", null);
        });

        btnBack.setOnClickListener(v -> {
            haptic(v);
            bounce(v);
            if (web.canGoBack()) {
                web.goBack();
            } else {
                navigate("/");
            }
        });

        btnFocusToggle.setOnClickListener(v -> {
            haptic(v);
            bounce(v);
            focusMode = !focusMode;
            prefs.edit().putBoolean(KEY_FOCUS, focusMode).apply();
            updateFocusUi();
            pushConfigToWeb();
        });

        btnFocusToggle.setOnLongClickListener(v -> {
            haptic(v);
            showIosSettingsSheet();
            return true;
        });

        btnActivity.setOnClickListener(v -> {
            haptic(v);
            bounce(v);
            navigate("/accounts/activity/");
        });

        // 2026 Instagram iOS Floating Liquid Glass Tab Order: Home, Reels, DMs, Search, Profile
        tabHome.setOnClickListener(v -> {
            haptic(v);
            bounce(iconHome);
            expandTabBar();
            if ("/".equals(currentPath)) {
                web.evaluateJavascript("window.scrollTo({top:0,behavior:'smooth'});", null);
            } else {
                moveBubbleTo(tabHome, true);
                navigate("/");
            }
        });

        tabReels.setOnClickListener(v -> {
            haptic(v);
            bounce(iconReels);
            expandTabBar();
            moveBubbleTo(tabReels, true);
            navigate("/reels/");
        });

        tabDirect.setOnClickListener(v -> {
            haptic(v);
            bounce(iconDirect);
            expandTabBar();
            moveBubbleTo(tabDirect, true);
            navigate("/direct/inbox/");
        });

        tabSearch.setOnClickListener(v -> {
            haptic(v);
            bounce(iconSearch);
            expandTabBar();
            moveBubbleTo(tabSearch, true);
            navigate("/explore/");
        });

        tabProfile.setOnClickListener(v -> {
            haptic(v);
            bounce(iconProfile);
            expandTabBar();
            moveBubbleTo(tabProfile, true);
            navigate(detectedProfilePath);
        });
    }

    private void navigate(String path) {
        String safe = path.startsWith("http") ? path : "https://www.instagram.com" + path;
        web.loadUrl(safe);
    }

    private void updateFocusUi() {
        if (focusMode) {
            btnFocusToggle.setBackgroundResource(R.drawable.bg_focus_pill_on);
            iconFocusToggle.setImageResource(R.drawable.ic_focus_on);
            labelFocusToggle.setText("Focus");
            labelFocusToggle.setTextColor(getResources().getColor(R.color.ios_blue, getTheme()));
        } else {
            btnFocusToggle.setBackgroundResource(R.drawable.bg_focus_pill_off);
            iconFocusToggle.setImageResource(R.drawable.ic_focus_off);
            labelFocusToggle.setText("All");
            labelFocusToggle.setTextColor(getResources().getColor(R.color.ios_text_primary, getTheme()));
        }
        tabReels.setVisibility((focusMode && hideReels) ? View.GONE : View.VISIBLE);
        floatingPillContainer.post(() -> moveBubbleTo(activeTabView, true));
    }

    private void updateTabState(String path) {
        currentPath = path == null ? "/" : path;
        boolean isHome = "/".equals(currentPath);
        boolean isSearch = currentPath.startsWith("/explore");
        boolean isReels = currentPath.startsWith("/reels");
        boolean isDirect = currentPath.startsWith("/direct");
        boolean isActivity = currentPath.startsWith("/accounts/activity");
        boolean isProfile = currentPath.equals(detectedProfilePath)
                || (currentPath.matches("^/[A-Za-z0-9._]+/$") && !isSearch && !isReels);

        iconHome.setImageResource(isHome ? R.drawable.ic_home_filled : R.drawable.ic_home_outline);
        iconReels.setImageResource(isReels ? R.drawable.ic_reels_filled : R.drawable.ic_reels_outline);
        iconDirect.setImageResource(isDirect ? R.drawable.ic_dm_filled : R.drawable.ic_dm_outline);
        iconSearch.setImageResource(isSearch ? R.drawable.ic_search_filled : R.drawable.ic_search_outline);
        btnActivity.setImageResource(isActivity ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);

        if (profileBitmapActive != null && profileBitmapIdle != null) {
            iconProfile.setImageBitmap(isProfile ? profileBitmapActive : profileBitmapIdle);
        } else {
            iconProfile.setImageResource(isProfile ? R.drawable.ic_profile_filled : R.drawable.ic_profile_outline);
        }

        View nextTab = tabHome;
        if (isReels && tabReels.getVisibility() == View.VISIBLE) nextTab = tabReels;
        else if (isDirect) nextTab = tabDirect;
        else if (isSearch) nextTab = tabSearch;
        else if (isProfile) nextTab = tabProfile;

        activeTabView = nextTab;
        moveBubbleTo(nextTab, true);

        // Contextual floating Liquid Glass top header (hidden on Reels for full-bleed screenshot look)
        if (isReels) {
            topScrim.setVisibility(View.GONE);
            topBar.setVisibility(View.GONE);
            loadProgressBar.setVisibility(View.INVISIBLE);
        } else if (isHome) {
            topScrim.setVisibility(View.VISIBLE);
            topBar.setVisibility(View.VISIBLE);
            btnTopLeftCreate.setVisibility(View.VISIBLE);
            btnBack.setVisibility(View.GONE);
            homeLogoGroup.setVisibility(View.VISIBLE);
            topBarTitle.setVisibility(View.GONE);
            btnActivity.setVisibility(View.VISIBLE);
        } else {
            topScrim.setVisibility(View.VISIBLE);
            topBar.setVisibility(View.VISIBLE);
            btnTopLeftCreate.setVisibility(View.GONE);
            btnBack.setVisibility(View.VISIBLE);
            homeLogoGroup.setVisibility(View.GONE);
            topBarTitle.setVisibility(View.VISIBLE);
            btnActivity.setVisibility(isActivity ? View.VISIBLE : View.GONE);

            if (isSearch) {
                topBarTitle.setText("Search");
            } else if (isDirect) {
                topBarTitle.setText("Messages");
            } else if (isActivity) {
                topBarTitle.setText("Notifications");
            } else if (currentPath.startsWith("/create")) {
                topBarTitle.setText("New Post");
            } else if (currentPath.matches("^/[A-Za-z0-9._]+/$")) {
                topBarTitle.setText(currentPath.replace("/", ""));
            } else {
                topBarTitle.setText("Instagram");
            }
        }
    }

    // Spring-slide the Liquid Glass active bubble behind the selected tab
    private void moveBubbleTo(View tab, boolean animate) {
        if (tab == null || tab.getVisibility() != View.VISIBLE) return;
        floatingPillContainer.post(() -> {
            int w = tab.getWidth();
            if (w <= 0) return;
            ViewGroup.LayoutParams lp = activeTabBubble.getLayoutParams();
            if (lp.width != w) {
                lp.width = w;
                activeTabBubble.setLayoutParams(lp);
            }
            float targetX = tab.getX();
            if (animate) {
                activeTabBubble.animate()
                        .translationX(targetX)
                        .setDuration(300)
                        .setInterpolator(new OvershootInterpolator(1.25f))
                        .start();
            } else {
                activeTabBubble.setTranslationX(targetX);
            }
        });
    }

    // iOS 26 Instagram-style shrink-on-scroll for the floating Liquid Glass capsule
    private void setTabBarCollapsed(boolean collapsed) {
        if (collapsed == isTabBarCollapsed) return;
        isTabBarCollapsed = collapsed;
        floatingPillContainer.setPivotX(floatingPillContainer.getWidth() / 2f);
        floatingPillContainer.setPivotY(floatingPillContainer.getHeight());
        if (collapsed) {
            floatingPillContainer.animate()
                    .scaleX(0.86f)
                    .scaleY(0.86f)
                    .translationY(dp(8))
                    .alpha(0.88f)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            floatingPillContainer.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(340)
                    .setInterpolator(new OvershootInterpolator(1.1f))
                    .start();
        }
    }

    private void expandTabBar() {
        setTabBarCollapsed(false);
    }

    private void showIosSettingsSheet() {
        Dialog dialog = new Dialog(this, R.style.Theme_PrismInsta_iOSSheet);
        dialog.setContentView(R.layout.dialog_ios_settings);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
        }

        Switch swMaster = dialog.findViewById(R.id.switchFocusMaster);
        Switch swReels = dialog.findViewById(R.id.switchHideReels);
        Switch swHome = dialog.findViewById(R.id.switchHideHomeFeed);
        Switch swExplore = dialog.findViewById(R.id.switchHideExplore);

        swMaster.setChecked(focusMode);
        swReels.setChecked(hideReels);
        swHome.setChecked(hideHomeFeed);
        swExplore.setChecked(hideExplore);

        dialog.findViewById(R.id.rowFocusMaster).setOnClickListener(v -> {
            haptic(v);
            focusMode = !focusMode;
            swMaster.setChecked(focusMode);
            prefs.edit().putBoolean(KEY_FOCUS, focusMode).apply();
            updateFocusUi();
            pushConfigToWeb();
        });

        dialog.findViewById(R.id.rowHideReels).setOnClickListener(v -> {
            haptic(v);
            hideReels = !hideReels;
            swReels.setChecked(hideReels);
            prefs.edit().putBoolean(KEY_HIDE_REELS, hideReels).apply();
            updateFocusUi();
            pushConfigToWeb();
        });

        dialog.findViewById(R.id.rowHideHomeFeed).setOnClickListener(v -> {
            haptic(v);
            hideHomeFeed = !hideHomeFeed;
            swHome.setChecked(hideHomeFeed);
            prefs.edit().putBoolean(KEY_HIDE_HOME, hideHomeFeed).apply();
            pushConfigToWeb();
        });

        dialog.findViewById(R.id.rowHideExplore).setOnClickListener(v -> {
            haptic(v);
            hideExplore = !hideExplore;
            swExplore.setChecked(hideExplore);
            prefs.edit().putBoolean(KEY_HIDE_EXPLORE, hideExplore).apply();
            pushConfigToWeb();
        });

        dialog.findViewById(R.id.btnSheetReload).setOnClickListener(v -> {
            haptic(v);
            dialog.dismiss();
            web.reload();
        });

        dialog.findViewById(R.id.btnSheetCancel).setOnClickListener(v -> {
            haptic(v);
            dialog.dismiss();
        });

        dialog.show();
    }

    private void injectThemeAndFilter(WebView v) {
        String configJson = buildConfigJson();
        String js = "window.__prismConfig=" + configJson + ";"
                + filterJs
                + "\nif(window.__prismInjectCss){window.__prismInjectCss(" + JSONObject.quote(iosDarkCss) + ");}";
        v.evaluateJavascript(js, null);
    }

    private void pushConfigToWeb() {
        String js = "if(window.__prismApplyConfig){window.__prismApplyConfig(" + buildConfigJson() + ");}";
        web.evaluateJavascript(js, null);
    }

    private String buildConfigJson() {
        return "{\"focusMode\":" + focusMode
                + ",\"hideReels\":" + hideReels
                + ",\"hideHomeFeed\":" + hideHomeFeed
                + ",\"hideExplore\":" + hideExplore + "}";
    }

    private void bounce(View v) {
        v.animate().cancel();
        v.setScaleX(0.84f);
        v.setScaleY(0.84f);
        v.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240)
                .setInterpolator(new OvershootInterpolator(2.6f))
                .start();
    }

    private void haptic(View v) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void loadAvatarAsync(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isEmpty() || avatarUrl.equals(loadedAvatarUrl)) return;
        loadedAvatarUrl = avatarUrl;
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(avatarUrl).openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                try (InputStream in = conn.getInputStream()) {
                    Bitmap raw = BitmapFactory.decodeStream(in);
                    if (raw == null) return;
                    Bitmap idle = createCircularAvatar(raw, false);
                    Bitmap active = createCircularAvatar(raw, true);
                    runOnUiThread(() -> {
                        profileBitmapIdle = idle;
                        profileBitmapActive = active;
                        updateTabState(currentPath);
                    });
                }
            } catch (Exception ignored) { }
        }).start();
    }

    private Bitmap createCircularAvatar(Bitmap src, boolean activeRing) {
        int size = 96;
        Bitmap scaled = Bitmap.createScaledBitmap(src, size, size, true);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        float radius = size / 2f;
        float imgRadius = activeRing ? radius - 10f : radius - 4f;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawCircle(radius, radius, imgRadius, paint);

        if (activeRing) {
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(5f);
            ring.setColor(Color.parseColor("#F5F5F5"));
            canvas.drawCircle(radius, radius, radius - 3f, ring);
        }
        return out;
    }

    private final class PrismBridge {
        @JavascriptInterface
        public void onRouteChanged(String path, boolean fullscreen) {
            runOnUiThread(() -> {
                updateTabState(path);
                expandTabBar();
                if (fullscreen) {
                    topScrim.setVisibility(View.GONE);
                    topBar.setVisibility(View.GONE);
                    bottomBlurContainer.setVisibility(View.GONE);
                    floatingPillContainer.setVisibility(View.GONE);
                } else {
                    bottomBlurContainer.setVisibility(View.VISIBLE);
                    floatingPillContainer.setVisibility(View.VISIBLE);
                }
            });
        }

        @JavascriptInterface
        public void onTabBarCollapse(boolean collapsed) {
            runOnUiThread(() -> setTabBarCollapsed(collapsed));
        }

        @JavascriptInterface
        public void onProfileDetected(String profilePath, String avatarUrl) {
            runOnUiThread(() -> {
                if (profilePath != null && profilePath.startsWith("/")) {
                    detectedProfilePath = profilePath;
                }
                loadAvatarAsync(avatarUrl);
            });
        }

        @JavascriptInterface
        public void onToggleFocusFromWeb() {
            runOnUiThread(() -> {
                focusMode = false;
                prefs.edit().putBoolean(KEY_FOCUS, false).apply();
                updateFocusUi();
                pushConfigToWeb();
            });
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name);
             Scanner s = new Scanner(in, StandardCharsets.UTF_8.name())) {
            return s.useDelimiter("\\A").hasNext() ? s.next() : "";
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean matches(String host, String domain) {
        return host != null && (host.equals(domain) || host.endsWith("." + domain));
    }

    private static boolean isInstagram(Uri u) {
        return "https".equals(u.getScheme()) && matches(u.getHost(), "instagram.com");
    }

    private static boolean isAllowed(Uri u) {
        return isInstagram(u)
                || ("https".equals(u.getScheme()) && matches(u.getHost(), "facebook.com"));
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (glassHelper != null) glassHelper.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (glassHelper != null) glassHelper.stop();
        CookieManager.getInstance().flush();
    }
}
