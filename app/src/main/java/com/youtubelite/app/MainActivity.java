package com.youtubelite.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PictureInPictureParams;
import android.os.Build;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.Toast;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends Activity {
    private static final String HOME = "https://m.youtube.com/";
    private static final double[] SPEEDS = {0.5, 1, 1.25, 1.5, 1.75, 2, 2.25, 2.5, 3, 3.5, 4};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> adHosts = new HashSet<>(Arrays.asList(
            "doubleclick.net", "googleadservices.com", "googlesyndication.com",
            "adservice.google.com", "pagead2.googlesyndication.com"));
    private SharedPreferences prefs;
    private FrameLayout root, browserContainer;
    private LinearLayout controls;
    private WebView web;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private boolean restoring;
    private boolean playing;
    private boolean inPip;
    private boolean serviceRunning;
    private float touchDownX, touchDownY;
    private double speed = 1.0;

    private final Runnable syncPosition = new Runnable() {
        @Override public void run() {
            if (web != null && isYouTube(web.getUrl())) {
                pollPlaying();
                web.evaluateJavascript("(function(){var v=document.querySelector('video');return v&&Number.isFinite(v.currentTime)?String(v.currentTime):''})()", value -> {
                    if (value != null && !value.equals("null") && !value.equals("\"\"")) {
                        try {
                            float seconds = Float.parseFloat(value.replace("\"", ""));
                            if (seconds >= 0) prefs.edit().putFloat("position", seconds).apply();
                        } catch (NumberFormatException ignored) { }
                    }
                });
            }
            handler.postDelayed(this, 4000);
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        speed = Double.longBitsToDouble(prefs.getLong("speed", Double.doubleToLongBits(1.0)));
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setBackgroundColor(Color.rgb(23, 23, 23));
        // No visible toolbar: YouTube uses the entire screen.
        // In fullscreen, no custom toolbar to hide.
        browserContainer = new FrameLayout(this);
        page.addView(browserContainer, new LinearLayout.LayoutParams(-1, 0, 1));
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        browserContainer.addView(web, new FrameLayout.LayoutParams(-1, -1));
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptCookie(true);
        final GestureDetector gesture = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(MotionEvent event) {
                if (touchDownX < dp(115) && touchDownY < dp(105)) showLiteSettings();
            }
        });
        web.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) { touchDownX = event.getX(); touchDownY = event.getY(); }
            gesture.onTouchEvent(event);
            return false;
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (isShortsUrl(url) && prefs.getBoolean("shorts", true)) { view.stopLoading(); view.loadUrl(HOME); }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                return !isYouTube(url) && !isGoogleLogin(url);
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null) {
                    String h = host.toLowerCase(java.util.Locale.ROOT);
                    for (String blocked : adHosts) {
                        if (h.equals(blocked) || h.endsWith("." + blocked)) {
                            return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
                        }
                    }
                }
                return null;
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!isYouTube(url)) return;
                if (url.contains("/watch") && !url.contains("/shorts/")) {
                    String previous = prefs.getString("lastUrl", "");
                    if (!previous.equals(url))
                        prefs.edit().putString("lastUrl", url).putFloat("position", 0).apply();
                }
                injectSettings();
                if (restoring) {
                    restoring = false;
                    float seconds = prefs.getFloat("position", 0);
                    view.evaluateJavascript("(function(){var n=0;var t=setInterval(function(){var v=document.querySelector('video');if(v){v.currentTime=" + seconds + ";clearInterval(t)}if(++n>20)clearInterval(t)},500)})()", null);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                fullscreen = view;
                fullscreenCallback = callback;
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
                controls.setVisibility(View.GONE);
            }
            @Override public void onHideCustomView() { closeFullscreen(); }
        });
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else { web.loadUrl(HOME); }
        if (!prefs.getBoolean("tipShown", false)) {
            Toast.makeText(this, "Hold the YouTube logo for Lite settings", Toast.LENGTH_LONG).show();
            prefs.edit().putBoolean("tipShown", true).apply();
        }
        handler.postDelayed(syncPosition, 4000);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private Button button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void showLiteSettings() {
        String[] actions = {"Playback speed: " + formatSpeed(speed) + "x", "Focus mode", "Resume last video",
            "Home", "Picture-in-Picture: " + (prefs.getBoolean("pip", true) ? "On" : "Off"),
            "Background audio: " + (prefs.getBoolean("background", true) ? "On" : "Off")};
        new AlertDialog.Builder(this).setTitle("YouTube Lite settings").setItems(actions, (d, choice) -> {
            switch (choice) {
                case 0: showSpeedPicker(); break;
                case 1: showFocusPicker(); break;
                case 2: {
                    String url = prefs.getString("lastUrl", HOME);
                    if (isYouTube(url) && !isShortsUrl(url)) {
                        restoring = true; web.loadUrl(url);
                    }
                    break;
                }
                case 3: web.loadUrl(HOME); break;
                case 4: prefs.edit().putBoolean("pip", !prefs.getBoolean("pip", true)).apply(); break;
                case 5:
                    prefs.edit().putBoolean("background", !prefs.getBoolean("background", true)).apply();
                    if (!prefs.getBoolean("background", true)) stopPlaybackService();
                    break;
            }
        }).show();
    }

    private boolean isShortsUrl(String url) {
        try { return url != null && android.net.Uri.parse(url).getPath().startsWith("/shorts"); }
        catch (Exception e) { return false; }
    }

    private void pollPlaying() {
        web.evaluateJavascript("(function(){var v=document.querySelector('video');return !!(v&&!v.paused&&!v.ended&&v.readyState>=2)})()", result -> {
            playing = "true".equals(result);
            if (playing && prefs.getBoolean("background", true) && !serviceRunning) {
                try {
                    android.content.Intent intent = new android.content.Intent(this, PlaybackService.class);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
                    else startService(intent);
                    serviceRunning = true;
                } catch (Exception ignored) { }
            } else if ((!playing || !prefs.getBoolean("background", true)) && serviceRunning && !inPip) {
                stopPlaybackService();
            }
        });
    }

    private void stopPlaybackService() {
        stopService(new android.content.Intent(this, PlaybackService.class));
        serviceRunning = false;
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= 26 && playing && prefs.getBoolean("pip", true)) {
            try {
                PictureInPictureParams params = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9)).build();
                enterPictureInPictureMode(params);
            } catch (RuntimeException ignored) { }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean active, android.content.res.Configuration configuration) {
        super.onPictureInPictureModeChanged(active, configuration);
        inPip = active;
        if (web != null) web.evaluateJavascript("(function(){document.documentElement.classList.toggle('yl-pip'," + active + ")})()", null);
    }

    private String formatSpeed(double value) {
        return value == (long) value ? Long.toString((long) value) : Double.toString(value);
    }

    private void setSpeed(double value) {
        speed = value;
        prefs.edit().putLong("speed", Double.doubleToLongBits(value)).apply();
        web.evaluateJavascript("(function(){window.__ylSpeed=" + value + ";var v=document.querySelector('video');if(v)v.playbackRate=" + value + "})()", null);
        injectSettings();
    }

    private void showSpeedPicker() {
        String[] labels = new String[SPEEDS.length];
        for (int i = 0; i < SPEEDS.length; i++) labels[i] = formatSpeed(SPEEDS[i]) + "x";
        new AlertDialog.Builder(this).setTitle("Playback speed (up to 4x)")
            .setSingleChoiceItems(labels, indexOfSpeed(), (dialog, which) -> {
                setSpeed(SPEEDS[which]);
                dialog.dismiss();
            }).setNegativeButton("Cancel", null).show();
    }

    private int indexOfSpeed() {
        for (int i = 0; i < SPEEDS.length; i++) if (SPEEDS[i] == speed) return i;
        return 1;
    }

    private void showFocusPicker() {
        String[] keys = {"shorts", "home", "recommendations", "comments", "autoplay"};
        String[] labels = {"Hide Shorts", "Hide home recommendations", "Hide suggested videos", "Hide comments", "Disable autoplay"};
        boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) checked[i] = prefs.getBoolean(keys[i], true);
        new AlertDialog.Builder(this).setTitle("Focus mode")
            .setMultiChoiceItems(labels, checked, (dialog, index, value) -> checked[index] = value)
            .setPositiveButton("Apply", (dialog, which) -> {
                SharedPreferences.Editor edit = prefs.edit();
                for (int i = 0; i < keys.length; i++) edit.putBoolean(keys[i], checked[i]);
                edit.apply();
                injectSettings();
            }).setNegativeButton("Cancel", null).show();
    }

    private void injectSettings() {
        if (web == null || !isYouTube(web.getUrl())) return;
        try (InputStream stream = getAssets().open("focus.js")) {
            byte[] bytes = new byte[stream.available()];
            int read = stream.read(bytes);
            if (read > 0) {
                web.evaluateJavascript(new String(bytes, 0, read, StandardCharsets.UTF_8), null);
            }
        } catch (Exception ignored) { }
        String settings = "(function(){window.__ylSpeed=" + speed +
            ";window.__ylOptions={shorts:" + prefs.getBoolean("shorts", true) +
            ",home:" + prefs.getBoolean("home", true) +
            ",recommendations:" + prefs.getBoolean("recommendations", true) +
            ",comments:" + prefs.getBoolean("comments", true) +
            ",autoplay:" + prefs.getBoolean("autoplay", true) +
            "};if(window.__ylApply)window.__ylApply();})()";
        web.evaluateJavascript(settings, null);
    }

    private boolean isYouTube(String url) {
        if (url == null) return false;
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            String host = uri.getHost();
            return "https".equalsIgnoreCase(uri.getScheme()) && host != null &&
                (host.equals("youtube.com") || host.endsWith(".youtube.com") || host.equals("youtu.be"));
        } catch (Exception ignored) { return false; }
    }

    private boolean isGoogleLogin(String url) {
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && "accounts.google.com".equalsIgnoreCase(uri.getHost());
        } catch (Exception ignored) { return false; }
    }

    private void closeFullscreen() {
        if (fullscreen == null) return;
        root.removeView(fullscreen);
        fullscreen = null;
        // Fullscreen player is restored to the normal YouTube screen.
        if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
        fullscreenCallback = null;
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) closeFullscreen();
        else if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (web != null) web.saveState(out);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(syncPosition);
        stopPlaybackService();
        if (web != null) {
            browserContainer.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
