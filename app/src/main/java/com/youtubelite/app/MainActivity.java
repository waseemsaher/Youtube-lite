package com.youtubelite.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Rect;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import android.content.pm.ActivityInfo;
import android.view.WindowManager;
import android.graphics.drawable.GradientDrawable;
import android.content.res.Configuration;
import android.net.Uri;
import android.app.DownloadManager;
import android.os.Environment;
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
    private int previousOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private WebView web;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCallback;
    private boolean restoring;
    private boolean playing;
    private boolean hasVideo;
    private boolean activityVisible = true;
    private boolean backgroundArmed;
    private boolean leaving;
    private long lastPlayingAt;
    private String pipStatus = "Not attempted";
    private String mediaStatus = "No video";
    private String playbackScript = "";
    private String adScript = "";
    private boolean useEarlyScript;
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
            handler.postDelayed(this, 2000);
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
        // No custom toolbar. YouTube occupies the whole display.
        browserContainer = new FrameLayout(this);
        page.addView(browserContainer, new LinearLayout.LayoutParams(-1, 0, 1));
        web = new PlaybackWebView(this);
        playbackScript = readAsset("playback.js");
        adScript = readAsset("ads.js");
        web.setBackgroundColor(Color.BLACK);
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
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
        Set<String> origins = new HashSet<>(Arrays.asList("https://youtube.com", "https://*.youtube.com"));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "YLMedia", origins, (view, message, sourceOrigin, isMainFrame, reply) -> {
                if (!isMainFrame || !isYouTube(sourceOrigin.toString())) return;
                String state = message.getData();
                mediaStatus = state;
                if ("playing".equals(state)) updatePlaybackState(true, true);
                else if ("paused".equals(state)) updatePlaybackState(false, true);
                else if ("empty".equals(state)) updatePlaybackState(false, false);
                else if ("recovery-failed".equals(state)) { backgroundArmed = false; stopPlaybackService(); }
                else if ("user-paused".equals(state)) { backgroundArmed = false; updatePlaybackState(false, true); }
            });
        }
        useEarlyScript = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (useEarlyScript) WebViewCompat.addDocumentStartJavaScript(web,
            "window.__ylBackground=" + prefs.getBoolean("background", true) + ";" + playbackScript + "\n" + adScript, origins);
        final GestureDetector gesture = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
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
                backgroundArmed = false;
                leaving = false;
                updatePlaybackState(false, false);
                if (isShortsUrl(url) && prefs.getBoolean("shorts", true)) { view.stopLoading(); view.loadUrl(HOME); }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (isShortsUrl(url) && prefs.getBoolean("shorts", true)) {
                    view.loadUrl(HOME);
                    return true;
                }
                return !isYouTube(url) && !isGoogleLogin(url);
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null) {
                    String path = request.getUrl().getPath();
                    if (isYouTube(request.getUrl().toString()) && path != null && (path.startsWith("/pagead/") || path.startsWith("/api/stats/ads") || path.startsWith("/get_midroll_info") || path.startsWith("/ptracking"))) return emptyResponse();
                    String h = host.toLowerCase(java.util.Locale.ROOT);
                    for (String blocked : adHosts) {
                        if (h.equals(blocked) || h.endsWith("." + blocked)) {
                            return emptyResponse();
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
                previousOrientation = getRequestedOrientation();
                if (!inPip) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                updatePipParams();
            }
            @Override public void onHideCustomView() { closeFullscreen(); }
        });
        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else { web.loadUrl(HOME); }
        if (!prefs.getBoolean("tipShown", false)) {
            Toast.makeText(this, "Hold the YouTube logo for Lite settings", Toast.LENGTH_LONG).show();
            prefs.edit().putBoolean("tipShown", true).apply();
        }
        handler.postDelayed(syncPosition, 1000);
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
        String[] actions = {"Reload", "Playback speed: " + formatSpeed(speed) + "x", "Focus mode",
            "Resume last video", "Home", "Enter Picture-in-Picture",
            "Picture-in-Picture: " + (prefs.getBoolean("pip", true) ? "On" : "Off"),
            "Background audio: " + (prefs.getBoolean("background", true) ? "On" : "Off"),
            "Download direct file URL (not YouTube streams)", "Playback diagnostics", "Android Picture-in-Picture settings"};
        new AlertDialog.Builder(this).setTitle("YouTube Lite settings").setItems(actions, (d, choice) -> {
            switch (choice) {
                case 0: web.reload(); break;
                case 1: showSpeedPicker(); break;
                case 2: showFocusPicker(); break;
                case 3: {
                    String url = prefs.getString("lastUrl", HOME);
                    if (isYouTube(url) && !isShortsUrl(url)) { restoring = true; web.loadUrl(url); }
                    break;
                }
                case 4: web.loadUrl(HOME); break;
                case 5: enterPipIfPossible(); break;
                case 6: prefs.edit().putBoolean("pip", !prefs.getBoolean("pip", true)).apply(); updatePipParams(); break;
                case 7:
                    prefs.edit().putBoolean("background", !prefs.getBoolean("background", true)).apply();
                    if (!prefs.getBoolean("background", true)) { backgroundArmed = false; stopPlaybackService(); }
                    injectSettings(); updatePlaybackState(playing, hasVideo);
                    break;
                case 8: showDirectDownloadDialog(); break;
                case 9: showDiagnostics(); break;
                case 10: openPipSettings(); break;
            }
        }).show();
    }

    private boolean isShortsUrl(String url) {
        try { return url != null && android.net.Uri.parse(url).getPath().startsWith("/shorts"); }
        catch (Exception e) { return false; }
    }

    private WebResourceResponse emptyResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 204, "No Content",
                java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private String readAsset(String name) {
        try (InputStream input = getAssets().open(name);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n;
            while ((n = input.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private boolean keepRendererActive() {
        return prefs != null && prefs.getBoolean("background", true) && backgroundArmed;
    }

    private final class PlaybackWebView extends WebView {
        PlaybackWebView(android.content.Context context) { super(context); }
        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(keepRendererActive() ? View.VISIBLE : visibility);
        }
        @Override protected void onVisibilityChanged(View changedView, int visibility) {
            super.onVisibilityChanged(changedView, keepRendererActive() ? View.VISIBLE : visibility);
        }
    }

    private void pollPlaying() {
        if (web == null) return;
        web.evaluateJavascript("(function(){var v=document.querySelector('video');return v?(v.paused||v.ended?'paused':'playing'):'empty'})()", result -> {
            if (org.json.JSONObject.quote("playing").equals(result)) updatePlaybackState(true, true);
            else if (org.json.JSONObject.quote("paused").equals(result)) updatePlaybackState(false, true);
            else if (org.json.JSONObject.quote("empty").equals(result)) updatePlaybackState(false, false);
        });
    }

    private boolean recentlyPlaying() {
        return playing || (hasVideo && lastPlayingAt > 0 &&
            android.os.SystemClock.elapsedRealtime() - lastPlayingAt < 2500);
    }

    private void updatePlaybackState(boolean nowPlaying, boolean videoPresent) {
        if (isFinishing() || isDestroyed()) return;
        boolean changed = playing != nowPlaying || hasVideo != videoPresent;
        playing = nowPlaying;
        hasVideo = videoPresent;
        if (nowPlaying) lastPlayingAt = android.os.SystemClock.elapsedRealtime();
        if (nowPlaying && prefs.getBoolean("background", true)) backgroundArmed = true;
        if (!videoPresent || (!nowPlaying && activityVisible && !leaving && !inPip)) { backgroundArmed = false; if (!nowPlaying) lastPlayingAt = 0; }
        if (changed) updatePipParams();
        if (keepRendererActive()) {
            if (!serviceRunning && activityVisible) {
                try {
                    startForegroundService(new android.content.Intent(this, PlaybackService.class));
                    serviceRunning = true;
                } catch (RuntimeException e) { mediaStatus = "Service error: " + e.getClass().getSimpleName(); }
            }
        } else if (serviceRunning) stopPlaybackService();
    }

    private void stopPlaybackService() {
        stopService(new android.content.Intent(this, PlaybackService.class));
        serviceRunning = false;
    }

    private boolean pipSupported() {
        return getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private boolean pipAllowed() {
        try {
            android.app.AppOpsManager ops = getSystemService(android.app.AppOpsManager.class);
            int mode = ops.checkOpNoThrow("android:picture_in_picture", android.os.Process.myUid(), getPackageName());
            return mode == android.app.AppOpsManager.MODE_ALLOWED || mode == android.app.AppOpsManager.MODE_DEFAULT;
        } catch (RuntimeException e) { return true; }
    }

    private PictureInPictureParams pipParams(boolean automatic) {
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder().setAspectRatio(new Rational(16,9));
        Rect rect = new Rect();
        View player = fullscreen != null ? fullscreen : web;
        if (player != null && player.getGlobalVisibleRect(rect) && !rect.isEmpty()) builder.setSourceRectHint(rect);
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(automatic).setSeamlessResizeEnabled(false);
        return builder.build();
    }

    private void updatePipParams() {
        if (!pipSupported() || isFinishing() || isDestroyed()) return;
        try { setPictureInPictureParams(pipParams(!inPip && recentlyPlaying() && prefs.getBoolean("pip", true) && pipAllowed())); }
        catch (RuntimeException e) { pipStatus = "Params: " + e.getClass().getSimpleName(); }
    }

    private void setNativeBackground(boolean enabled) {
        if (web != null) web.evaluateJavascript(
            "if(window.__ylSetNativeBackground)window.__ylSetNativeBackground(" + enabled + ")", null);
    }

    private void prepareDeparture() {
        leaving = true;
        if (recentlyPlaying() && prefs.getBoolean("background", true)) {
            backgroundArmed = true;
            setNativeBackground(true);
        }
    }

    private boolean enterPipIfPossible() {
        if (!pipSupported()) {
            pipStatus = "Device lacks PiP feature";
            Toast.makeText(this, pipStatus, Toast.LENGTH_LONG).show();
            return false;
        }
        if (!pipAllowed()) {
            pipStatus = "Blocked in Android settings";
            Toast.makeText(this, "Allow Picture-in-Picture in Android settings", Toast.LENGTH_LONG).show();
            return false;
        }
        if (!prefs.getBoolean("pip", true) || (!hasVideo && fullscreen == null &&
            (web == null || !String.valueOf(web.getUrl()).contains("/watch")))) return false;
        if (isInPictureInPictureMode()) return true;
        prepareDeparture();
        try {
            boolean entered = enterPictureInPictureMode(pipParams(false));
            pipStatus = entered ? "Entry accepted" : "Android rejected entry";
            if (!entered) { leaving = false; setNativeBackground(false); }
            return entered;
        } catch (RuntimeException e) {
            pipStatus = "Entry: " + e.getClass().getSimpleName();
            leaving = false; setNativeBackground(false);
            return false;
        }
    }

    @Override public boolean onPictureInPictureRequested() {
        return recentlyPlaying() && enterPipIfPossible();
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        prepareDeparture();
        if (recentlyPlaying() && prefs.getBoolean("pip", true)) enterPipIfPossible();
    }

    @Override protected void onPause() {
        if (recentlyPlaying()) prepareDeparture();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        activityVisible = true;
        leaving = false;
        setNativeBackground(false);
        if (web != null) { web.onResume(); pollPlaying(); }
        updatePipParams();
    }

    @Override protected void onStop() {
        activityVisible = false;
        if (web != null && !inPip && !keepRendererActive()) web.onPause();
        super.onStop();
    }

    private void openPipSettings() {
        try {
            startActivity(new android.content.Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS",
                Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            startActivity(new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName())));
        }
    }

    private void showDiagnostics() {
        android.content.pm.PackageInfo provider = WebView.getCurrentWebViewPackage();
        String report = "Android API: " + Build.VERSION.SDK_INT +
            "\nWebView: " + (provider == null ? "unknown" : provider.versionName) +
            "\nPiP supported: " + pipSupported() + "\nPiP allowed: " + pipAllowed() +
            "\nPiP result: " + pipStatus + "\nMedia: " + mediaStatus +
            "\nPlaying: " + playing + "\nBackground armed: " + backgroundArmed +
            "\nForeground service requested: " + serviceRunning;
        new AlertDialog.Builder(this).setTitle("Playback diagnostics").setMessage(report)
            .setPositiveButton("Copy", (d,w) -> {
                android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("YouTube Lite diagnostics", report));
            }).setNeutralButton("PiP settings", (d,w) -> openPipSettings())
            .setNegativeButton("Close", null).show();
    }

    private void showDirectDownloadDialog() {
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setHint("https://example.com/video.mp4");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Download a direct media file")
            .setMessage("Only direct HTTPS file URLs you have permission to save. YouTube watch links cannot be downloaded this way.")
            .setView(field).setPositiveButton("Download", (dialog, which) -> {
                try {
                    Uri uri = Uri.parse(field.getText().toString().trim());
                    if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                        || isYouTube(uri.toString())) throw new IllegalArgumentException();
                    DownloadManager.Request request = new DownloadManager.Request(uri);
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        "YouTubeLite-" + System.currentTimeMillis() + ".mp4");
                    DownloadManager manager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                    manager.enqueue(request);
                    Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Please enter a valid direct HTTPS file URL", Toast.LENGTH_LONG).show();
                }
            }).setNegativeButton("Cancel", null).show();
    }

    @Override public void onPictureInPictureModeChanged(boolean active, android.content.res.Configuration configuration) {
        super.onPictureInPictureModeChanged(active, configuration);
        inPip = active;
        pipStatus = active ? "Entered PiP" : "Exited PiP";
        if (active) { leaving = true; setNativeBackground(true); }
        else { leaving = false; setNativeBackground(false); }
        if (web != null) web.evaluateJavascript("(function(){document.documentElement.classList.toggle('yl-pip'," + (active && fullscreen == null) + ")})()", null);
        if (!active) updatePipParams();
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
        web.evaluateJavascript("window.__ylBackground=" + prefs.getBoolean("background", true) + ";" + playbackScript + "\n" + adScript, null);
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
        setRequestedOrientation(previousOrientation);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (fullscreenCallback != null) fullscreenCallback.onCustomViewHidden();
        fullscreenCallback = null;
        updatePipParams();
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
        backgroundArmed = false;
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
