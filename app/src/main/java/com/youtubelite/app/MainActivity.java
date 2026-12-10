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
    private String adScript = "", focusScript = "";
    private boolean detailsPending;
    private int pageGeneration;
    private long lastSavedAt, lastPublishedAt;
    private long lastPublishedPosition;
    private float lastPublishedRate = -1;
    private int lastPublishedState = -1;
    private final android.util.LruCache<String, android.graphics.Bitmap> artworkCache = new android.util.LruCache<String, android.graphics.Bitmap>(768 * 1024) {
        @Override protected int sizeOf(String key, android.graphics.Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private boolean useEarlyScript;
    private android.media.session.MediaSession mediaSession;
    private int videoWidth = 16, videoHeight = 9;
    private Rect videoRect;
    private String videoTitle = "YouTube Lite";
    private String videoArtist = "YouTube Lite", artworkKey = "";
    private android.graphics.Bitmap artwork, publishedArtwork;
    private String publishedTitle = "", publishedArtist = "";
    private long publishedDuration = Long.MIN_VALUE;
    private final java.util.concurrent.ExecutorService artworkWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private WebView browseWeb;
    private FrameLayout miniControls;
    private android.widget.ImageButton miniPlay;
    private float miniX = -1, miniY = -1;
    private int miniWidth, miniHeight;
    private int normalWebWidth;
    private boolean pipTransition;
    private long mediaRevision;
    private String browseOnlyScript = "";
    private boolean miniActive, miniGesture, miniConsumed;
    private float miniDownX, miniDownY;
    private String browseResumeUrl = HOME;
    private long durationMs = -1, positionMs;
    private float actualRate = 1f;
    private boolean inPip;
    private boolean serviceRunning;
    private float touchDownX, touchDownY;
    private double speed = 1.0;

    private final Runnable syncPosition = new Runnable() {
        @Override public void run() {
            if (web != null && isYouTube(web.getUrl())) pollMediaDetails();
            handler.postDelayed(this, hasVideo || backgroundArmed || inPip ? 2000 : 5000);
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
        initMediaSession();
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
        focusScript = readAsset("focus.js");
        browseOnlyScript = readAsset("browse.js");
        web.setBackgroundColor(Color.BLACK);
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        browserContainer.addView(web, new FrameLayout.LayoutParams(-1, -1));
        browserContainer.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,orr,ob)->{
            if(web==null)return;
            if(inPip&&fullscreen==null){if(miniActive)applyMiniLayout();else applyExternalPipLayout();}
            else if(!miniActive&&!pipTransition&&r-l>dp(280))normalWebWidth=r-l;
        });
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setSupportMultipleWindows(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptCookie(true);
        Set<String> origins = new HashSet<>(Arrays.asList("https://youtube.com", "https://*.youtube.com"));
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(web, "YLMedia", origins, (view, message, sourceOrigin, isMainFrame, reply) -> {
                if (!isMainFrame || !isYouTube(sourceOrigin.toString())) return;
                String state = message.getData();
                mediaRevision++;
                mediaStatus = state;
                if ("playing".equals(state)) { updatePlaybackState(true, true); pollMediaDetails(); }
                else if ("paused".equals(state)) { updatePlaybackState(false, true); pollMediaDetails(); }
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
            if (handleMiniGesture(event)) return true;
            if (event.getAction() == MotionEvent.ACTION_DOWN) { touchDownX = event.getX(); touchDownY = event.getY(); }
            gesture.onTouchEvent(event);
            return false;
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                pageGeneration++; detailsPending = false;
                backgroundArmed = false;
                leaving = false;
                videoRect = null; videoWidth = 16; videoHeight = 9; durationMs = -1; positionMs = 0; videoTitle = "YouTube Lite"; videoArtist = "YouTube Lite"; artworkKey = ""; artwork = null;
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
                if (miniActive) exitMiniPlayer(false);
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
            "Android Picture-in-Picture settings", "Minimize video"};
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
                case 8: openPipSettings(); break;
                case 9: enterMiniPlayer(); break;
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
        return prefs != null && ((prefs.getBoolean("background", true) && backgroundArmed) || ((miniActive || inPip || pipTransition) && playing));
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

    private void pollPlaying() { pollMediaDetails(); }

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
        if (!videoPresent || (!nowPlaying && activityVisible && !leaving && !inPip && !miniActive)) { backgroundArmed = false; if (!nowPlaying) lastPlayingAt = 0; }
        if (changed&&!pipTransition) updatePipParams();
        if (changed && miniPlay != null) { miniPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play); miniPlay.setContentDescription(playing ? "Pause" : "Play"); }
        updateMediaSession();
        if (keepRendererActive()) {
            if (!serviceRunning && activityVisible) {
                try {
                    startForegroundService(PlaybackService.intent(this, mediaSession.getSessionToken(), videoTitle, playing, keepRendererActive()));
                    serviceRunning = true;
                } catch (RuntimeException e) { mediaStatus = "Service error: " + e.getClass().getSimpleName(); }
            }
        } else if (serviceRunning && (!videoPresent || !prefs.getBoolean("background", true))) stopPlaybackService();
        if (serviceRunning) PlaybackService.refresh(this, mediaSession.getSessionToken(), videoTitle, videoArtist, artwork, playing, keepRendererActive());
    }

    private void stopPlaybackService() {
        stopService(new android.content.Intent(this, PlaybackService.class));
        serviceRunning = false;
    }

    static Rational safeAspectRatio(int w, int h) {
        if (w <= 0 || h <= 0) return new Rational(16,9);
        double r = (double) w / h;
        if (r > 2.39) return new Rational(239,100);
        if (r < 1.0 / 2.39) return new Rational(100,239);
        return new Rational(w,h);
    }

    private void initMediaSession() {
        mediaSession = new android.media.session.MediaSession(this, "YouTubeLite");
        mediaSession.setFlags(android.media.session.MediaSession.FLAG_HANDLES_MEDIA_BUTTONS |
            android.media.session.MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        android.content.Intent launch = new android.content.Intent(this, MainActivity.class)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        mediaSession.setSessionActivity(android.app.PendingIntent.getActivity(this, 10, launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE));
        mediaSession.setCallback(new android.media.session.MediaSession.Callback() {
            @Override public void onPlay() { mediaCommand("play", 0); }
            @Override public void onPause() { mediaCommand("pause", 0); }
            @Override public void onStop() { mediaCommand("pause", 0); }
            @Override public void onSeekTo(long pos) { mediaCommand("seek", pos / 1000.0); }
            @Override public void onFastForward() { mediaCommand("relative", 10); }
            @Override public void onRewind() { mediaCommand("relative", -10); }
        }, handler);
    }

    private void mediaCommand(String command, double value) {
        if (web == null || !hasVideo || !isYouTube(web.getUrl())) return;
        mediaRevision++;
        if ("pause".equals(command)) {
            backgroundArmed = false; lastPlayingAt = 0;
        }
        web.evaluateJavascript("if(window.__ylMediaCommand)window.__ylMediaCommand(" +
            org.json.JSONObject.quote(command) + "," + value + ")", null);
    }

    private void pollMediaDetails() {
        if (web == null || detailsPending || !isYouTube(web.getUrl())) return;
        detailsPending = true;
        final int generation = pageGeneration;
        final long revision = mediaRevision;
        web.evaluateJavascript("(function(){var v=window.__ylVideo?window.__ylVideo():document.querySelector('video');if(!v)return null;var r=v.getBoundingClientRect();return {active:!v.paused&&!v.ended,w:v.videoWidth,h:v.videoHeight,x:r.left,y:r.top,rw:r.width,rh:r.height,vw:window.innerWidth,vh:window.innerHeight,d:Number.isFinite(v.duration)?v.duration:-1,p:v.currentTime,rate:v.playbackRate,title:(document.title||'YouTube Lite').replace(/ - YouTube$/,''),id:new URL(location.href).searchParams.get('v')||'',artist:(navigator.mediaSession&&navigator.mediaSession.metadata&&navigator.mediaSession.metadata.artist)||((window.ytInitialPlayerResponse||{}).videoDetails||{}).author||''}})()", result -> {
            if (generation != pageGeneration || isDestroyed()) return;
            detailsPending = false;
            if ("null".equals(result) || result == null) { if(revision==mediaRevision) updatePlaybackState(false, false); return; }
            try {
                org.json.JSONObject data = new org.json.JSONObject(result);
                int w=data.optInt("w"),h=data.optInt("h");
                boolean ratioChanged=w>0&&h>0&&(w!=videoWidth||h!=videoHeight);
                if(w>0&&h>0){videoWidth=w;videoHeight=h;}
                durationMs=data.optDouble("d",-1)<0?-1:(long)(data.optDouble("d")*1000);
                positionMs=(long)(Math.max(0,data.optDouble("p",0))*1000);
                actualRate=(float)data.optDouble("rate",1);
                videoTitle=data.optString("title","YouTube Lite");
                videoArtist=data.optString("artist",""); if(videoArtist.isEmpty())videoArtist="YouTube Lite";
                requestArtwork(data.optString("id",""));
                Rect oldRect = videoRect == null ? null : new Rect(videoRect);
                if(!inPip&&fullscreen==null&&web.getWidth()>0&&data.optDouble("vw",0)>0){
                    double scale=(double)web.getWidth()/data.optDouble("vw")*web.getScaleX();
                    double scaleY=(double)web.getHeight()/Math.max(1,data.optDouble("vh",web.getHeight()))*web.getScaleY();
                    int[] loc=new int[2];web.getLocationOnScreen(loc);
                    Rect r=new Rect(loc[0]+(int)(data.optDouble("x")*scale),loc[1]+(int)(data.optDouble("y")*scaleY),
                        loc[0]+(int)((data.optDouble("x")+data.optDouble("rw"))*scale),
                        loc[1]+(int)((data.optDouble("y")+data.optDouble("rh"))*scaleY));
                    Rect visible=new Rect();
                    if(web.getGlobalVisibleRect(visible)&&r.intersect(visible)&&!r.isEmpty()) videoRect=r; else videoRect=null;
                }
                if(revision==mediaRevision) updatePlaybackState(data.optBoolean("active"),true);
                else updateMediaSession();
                if(ratioChanged||(!inPip&&!java.util.Objects.equals(oldRect,videoRect)))updatePipParams();
                savePosition(false);
            } catch(Exception ignored){}
        });
    }

    private void updateMediaSession() {
        if(mediaSession==null)return;
        if(mediaSession.isActive()!=hasVideo)mediaSession.setActive(hasVideo);
        if(!hasVideo){if(lastPublishedState!=-1)mediaSession.setMetadata(null);publishedTitle="";publishedDuration=Long.MIN_VALUE;publishedArtwork=null;lastPublishedState=-1;return;}
        if (!videoTitle.equals(publishedTitle) || !videoArtist.equals(publishedArtist) || durationMs != publishedDuration || artwork != publishedArtwork) {
            android.media.MediaMetadata.Builder meta=new android.media.MediaMetadata.Builder()
                .putString(android.media.MediaMetadata.METADATA_KEY_TITLE,videoTitle)
                .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST,videoArtist);
            if(durationMs>=0)meta.putLong(android.media.MediaMetadata.METADATA_KEY_DURATION,durationMs);
            if(artwork!=null)meta.putBitmap(android.media.MediaMetadata.METADATA_KEY_ART,artwork)
                .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART,artwork);
            mediaSession.setMetadata(meta.build());
            publishedTitle=videoTitle;publishedArtist=videoArtist;publishedDuration=durationMs;publishedArtwork=artwork;
        }
        long actions=android.media.session.PlaybackState.ACTION_PLAY|android.media.session.PlaybackState.ACTION_PAUSE|
            android.media.session.PlaybackState.ACTION_PLAY_PAUSE|android.media.session.PlaybackState.ACTION_STOP|
            android.media.session.PlaybackState.ACTION_SEEK_TO|android.media.session.PlaybackState.ACTION_FAST_FORWARD|
            android.media.session.PlaybackState.ACTION_REWIND;
        int state=playing?android.media.session.PlaybackState.STATE_PLAYING:android.media.session.PlaybackState.STATE_PAUSED;
        float rate=playing?actualRate:0f;
        long now=android.os.SystemClock.elapsedRealtime();
        long predicted=lastPublishedPosition+(long)((now-lastPublishedAt)*lastPublishedRate);
        if(state!=lastPublishedState||rate!=lastPublishedRate||Math.abs(positionMs-predicted)>1500||now-lastPublishedAt>=15000){
            mediaSession.setPlaybackState(new android.media.session.PlaybackState.Builder().setActions(actions)
                .setState(state,positionMs,rate,now).build());
            lastPublishedState=state;lastPublishedRate=rate;lastPublishedPosition=positionMs;lastPublishedAt=now;
        }
    }

    static String thumbnailUrl(String id) {
        return id!=null&&id.matches("[A-Za-z0-9_-]{11}") ? "https://i.ytimg.com/vi/"+id+"/hqdefault.jpg" : null;
    }
    private void requestArtwork(String id) {
        String url=thumbnailUrl(id);
        String key=url==null?"":url;
        if(key.equals(artworkKey))return;
        artworkKey=key; artwork=artworkCache.get(key);
        if(artwork!=null||url==null||artworkWorker.isShutdown())return;
        artworkWorker.execute(()->{
            android.graphics.Bitmap image=null;
            java.net.HttpURLConnection conn=null;
            try {
                conn=(java.net.HttpURLConnection)new java.net.URL(url).openConnection();
                conn.setConnectTimeout(5000);conn.setReadTimeout(5000);conn.setInstanceFollowRedirects(false);
                if(conn.getResponseCode()==200){
                    try(InputStream in=conn.getInputStream();java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                        byte[] buf=new byte[8192];int n;
                        while((n=in.read(buf))!=-1){if(out.size()+n>1024*1024)throw new java.io.IOException("Oversize thumbnail");out.write(buf,0,n);}
                        byte[] bytes=out.toByteArray();
                        android.graphics.BitmapFactory.Options bounds=new android.graphics.BitmapFactory.Options();bounds.inJustDecodeBounds=true;
                        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
                        if(bounds.outWidth>0&&bounds.outHeight>0&&bounds.outWidth<=2048&&bounds.outHeight<=2048){
                            android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inSampleSize=2;
                            image=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                        }
                    }
                }
            }catch(Exception ignored){}finally{if(conn!=null)conn.disconnect();}
            final android.graphics.Bitmap result=image;
            handler.post(()->{if(!isDestroyed()&&result!=null)artworkCache.put(key,result);if(!isDestroyed()&&key.equals(artworkKey)){artwork=result;updateMediaSession();if(serviceRunning)PlaybackService.refresh(this,mediaSession.getSessionToken(),videoTitle,videoArtist,artwork,playing,keepRendererActive());}});
        });
    }

    private void savePosition(boolean force) {
        if(web==null||!hasVideo||!isWatchUrl(web.getUrl()))return;
        long now=android.os.SystemClock.elapsedRealtime();
        if(!force&&now-lastSavedAt<10000)return;
        String url=web.getUrl();
        prefs.edit().putString("lastUrl",url).putFloat("position",positionMs/1000f).apply();
        lastSavedAt=now;
    }

    private boolean handleMiniGesture(MotionEvent event) {
        if(inPip||fullscreen!=null||miniActive)return false;
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
            miniConsumed=false;miniDownX=event.getRawX();miniDownY=event.getRawY();
            miniGesture=hasVideo&&videoRect!=null&&videoRect.contains((int)miniDownX,(int)miniDownY)
                &&miniDownY<videoRect.bottom-dp(25);
        }else if(event.getActionMasked()==MotionEvent.ACTION_MOVE&&miniGesture&&!miniConsumed){
            float dx=event.getRawX()-miniDownX,dy=event.getRawY()-miniDownY;
            if(Math.abs(dx)>dp(45)||dy< -dp(25))miniGesture=false;
            else if(dy>dp(70)){
                miniConsumed=true;miniGesture=false;
                MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);web.onTouchEvent(cancel);cancel.recycle();
                handler.post(this::enterMiniPlayer);return true;
            }
        }else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL){
            boolean result=miniConsumed;miniGesture=false;miniConsumed=false;return result;
        }
        return miniConsumed;
    }
    private boolean isWatchUrl(String url) {
        if(!isYouTube(url))return false;
        Uri u=Uri.parse(url);return "/watch".equals(u.getPath())&&u.getQueryParameter("v")!=null;
    }
    @SuppressLint("SetJavaScriptEnabled")
    private void enterMiniPlayer() {
        if(miniActive||inPip||fullscreen!=null||!hasVideo||web==null)return;
        if(web.getWidth()>dp(280))normalWebWidth=web.getWidth();
        miniActive=true;
        miniX=-1; miniY=-1;
        web.evaluateJavascript("if(window.__ylSetMiniMode)window.__ylSetMiniMode(true)",null);
        browseWeb=new WebView(this);
        browseWeb.setBackgroundColor(Color.BLACK);
        WebSettings settings=browseWeb.getSettings();
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setSupportMultipleWindows(false);
        if(WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            WebViewCompat.addDocumentStartJavaScript(browseWeb,adScript+"\n"+browseOnlyScript,new HashSet<>(Arrays.asList("https://youtube.com","https://*.youtube.com")));
        browseWeb.setWebViewClient(new WebViewClient(){
            private boolean select(String url){
                if(isWatchUrl(url)){handler.post(()->{if(miniActive){exitMiniPlayer(false);web.loadUrl(url);}});return true;}
                return false;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){
                if(!req.isForMainFrame())return false;
                String url=req.getUrl().toString();
                if(select(url))return true;
                return !isYouTube(url)|| (prefs.getBoolean("shorts",true)&&isShortsUrl(url));
            }
            @Override public void doUpdateVisitedHistory(WebView view,String url,boolean reload){
                if(select(url))return;
                if(isYouTube(url)&&!isShortsUrl(url))browseResumeUrl=url;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){
                String host=req.getUrl().getHost();
                if(host!=null){host=host.toLowerCase(java.util.Locale.ROOT);for(String blocked:adHosts)if(host.equals(blocked)||host.endsWith("."+blocked))return emptyResponse();}
                return null;
            }
            @Override public void onPageFinished(WebView view,String url){
                if(!isYouTube(url)||select(url))return;
                view.evaluateJavascript("window.__ylOptions={shorts:"+prefs.getBoolean("shorts",true)+",home:"+prefs.getBoolean("home",true)+",recommendations:"+prefs.getBoolean("recommendations",true)+",comments:"+prefs.getBoolean("comments",true)+",autoplay:true};"+focusScript+";"+adScript+";"+browseOnlyScript,null);
            }
        });
        browserContainer.addView(browseWeb,0,new FrameLayout.LayoutParams(-1,-1));
        miniControls=new FrameLayout(this);
        miniControls.setBackground(rounded(0x00000000,12));
        miniControls.setClipToOutline(true);
        View touchSurface=new View(this);
        touchSurface.setContentDescription("Move or expand video");
        touchSurface.setOnClickListener(v->exitMiniPlayer(false));
        miniControls.addView(touchSurface,new FrameLayout.LayoutParams(-1,-1));
        touchSurface.setOnTouchListener(new View.OnTouchListener(){
            float x,y,startX,startY; boolean dragged;
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        x=e.getRawX();y=e.getRawY();startX=miniX;startY=miniY;dragged=false;return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx=e.getRawX()-x,dy=e.getRawY()-y;
                        if(Math.abs(dx)>dp(6)||Math.abs(dy)>dp(6))dragged=true;
                        if(dragged)moveMini(startX+dx,startY+dy);return true;
                    case MotionEvent.ACTION_UP:
                        if(!dragged)v.performClick();else snapMini();return true;
                    case MotionEvent.ACTION_CANCEL:return true;
                    default:return true;
                }
            }
        });
        miniPlay=miniButton(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",()->mediaCommand(playing?"pause":"play",0));
        FrameLayout.LayoutParams pp=new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.BOTTOM|Gravity.START);pp.leftMargin=dp(6);pp.bottomMargin=dp(6);
        miniControls.addView(miniPlay,pp);
        android.widget.ImageButton close=miniButton(android.R.drawable.ic_menu_close_clear_cancel,"Close video",()->exitMiniPlayer(true));
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(32),dp(32),Gravity.TOP|Gravity.END);cp.topMargin=dp(4);cp.rightMargin=dp(4);miniControls.addView(close,cp);
        android.widget.ImageButton expand=miniButton(android.R.drawable.ic_menu_crop,"Expand video",()->exitMiniPlayer(false));
        FrameLayout.LayoutParams ep=new FrameLayout.LayoutParams(dp(32),dp(32),Gravity.TOP|Gravity.START);ep.topMargin=dp(4);ep.leftMargin=dp(4);miniControls.addView(expand,ep);
        browserContainer.addView(miniControls,new FrameLayout.LayoutParams(-1,-1));
        applyMiniLayout();
        browseWeb.loadUrl(isYouTube(browseResumeUrl)&&!isWatchUrl(browseResumeUrl)?browseResumeUrl:HOME);
    }
    private GradientDrawable rounded(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private android.widget.ImageButton miniButton(int icon,String label,Runnable click){
        android.widget.ImageButton b=new android.widget.ImageButton(this);
        b.setImageResource(icon);b.setImageTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        b.setBackground(rounded(0x99000000,18));b.setPadding(dp(7),dp(7),dp(7),dp(7));b.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        b.setContentDescription(label);b.setOnClickListener(v->click.run());return b;
    }
    private void moveMini(float x,float y){
        int pad=dp(8);
        float maxX=Math.max(pad,browserContainer.getWidth()-miniWidth-pad);
        float maxY=Math.max(pad,browserContainer.getHeight()-miniHeight-pad);
        miniX=Math.max(pad,Math.min(maxX,x));miniY=Math.max(pad,Math.min(maxY,y));
        web.setTranslationX(miniX);web.setTranslationY(miniY);
        miniControls.setTranslationX(miniX);miniControls.setTranslationY(miniY);
    }
    private void snapMini(){
        float maxX=Math.max(dp(8),browserContainer.getWidth()-miniWidth-dp(8));
        float maxY=Math.max(dp(8),browserContainer.getHeight()-miniHeight-dp(8));
        moveMini(miniX+miniWidth/2f<browserContainer.getWidth()/2f?dp(8):maxX,
            miniY+miniHeight/2f<browserContainer.getHeight()/2f?dp(8):maxY);
        pollMediaDetails();
    }
    private void applyMiniLayout(){
        if(!miniActive||web==null)return;
        if(inPip){
            browseWeb.onPause();browseWeb.setVisibility(View.GONE);miniControls.setVisibility(View.GONE);
            web.setClipToOutline(false);applyExternalPipLayout();web.bringToFront();
        }else{
            int parentW=browserContainer.getWidth(),parentH=browserContainer.getHeight();
            miniWidth=Math.min(dp(212),Math.max(dp(120),(int)(parentW*0.55f)));
            float ratio=Math.max(0.75f,Math.min(2.39f,(float)videoWidth/Math.max(1,videoHeight)));
            miniHeight=Math.max(dp(86),Math.min(dp(230),(int)(miniWidth/ratio)));
            browseWeb.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));browseWeb.setVisibility(View.VISIBLE);browseWeb.onResume();
            fitCompactWeb(miniWidth,miniHeight);
            web.setBackground(rounded(Color.BLACK,Math.max(12,(int)(12/Math.max(.1f,web.getScaleX())))));web.setClipToOutline(true);
            miniControls.setLayoutParams(new FrameLayout.LayoutParams(miniWidth,miniHeight,Gravity.TOP|Gravity.LEFT));
            miniControls.setVisibility(View.VISIBLE);web.bringToFront();miniControls.bringToFront();
            if(miniX<0||miniY<0)moveMini(parentW-miniWidth-dp(8),parentH-miniHeight-dp(64));else moveMini(miniX,miniY);
        }
        web.evaluateJavascript("if(window.__ylPipLayout)window.__ylPipLayout(true)",null);
    }
    // Keep a normal-width viewport even when the native window is tiny.
    private void fitCompactWeb(int width,int height){
        if(web==null||width<=0||height<=0)return;
        int logicalW=Math.max(dp(360),normalWebWidth);
        int logicalH=Math.max(1,Math.round((float)logicalW*height/width));
        android.view.ViewGroup.LayoutParams lp=web.getLayoutParams();
        if(lp.width!=logicalW||lp.height!=logicalH)web.setLayoutParams(new FrameLayout.LayoutParams(logicalW,logicalH,Gravity.TOP|Gravity.LEFT));
        web.setPivotX(0);web.setPivotY(0);
        web.setScaleX((float)width/logicalW);web.setScaleY((float)height/logicalH);
    }
    private void applyExternalPipLayout(){
        if(web==null||fullscreen!=null)return;
        int w=browserContainer.getWidth(),h=browserContainer.getHeight();
        if(w<=0||h<=0)return;
        fitCompactWeb(w,h);web.setTranslationX(0);web.setTranslationY(0);web.setClipToOutline(false);
    }
    private void restoreNormalWeb(){
        if(web==null)return;
        web.setScaleX(1f);web.setScaleY(1f);web.setTranslationX(0);web.setTranslationY(0);web.setClipToOutline(false);web.setBackgroundColor(Color.BLACK);
        web.setLayoutParams(new FrameLayout.LayoutParams(-1,-1));
    }
    @Override public void onConfigurationChanged(Configuration newConfig){
        super.onConfigurationChanged(newConfig);
        if(miniActive&&!inPip)browserContainer.post(()->{if(miniActive&&!inPip)applyMiniLayout();});
    }
    private void destroyBrowse(){
        if(browseWeb!=null){browserContainer.removeView(browseWeb);browseWeb.stopLoading();browseWeb.destroy();browseWeb=null;}
        if(miniControls!=null){browserContainer.removeView(miniControls);miniControls=null;miniPlay=null;}
    }
    private void exitMiniPlayer(boolean close){
        if(!miniActive)return;
        miniActive=false;String target=browseResumeUrl;destroyBrowse();
        restoreNormalWeb();
        web.evaluateJavascript("if(window.__ylPipLayout)window.__ylPipLayout(false);if(window.__ylSetMiniMode)window.__ylSetMiniMode(false)",null);
        if(close){mediaCommand("pause",0);web.loadUrl(isYouTube(target)&&!isWatchUrl(target)?target:HOME);}
        updatePipParams();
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
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder().setAspectRatio(safeAspectRatio(videoWidth, videoHeight));
        Rect rect = new Rect();
        View player = fullscreen != null ? fullscreen : web;
        if (fullscreen == null && videoRect != null && !videoRect.isEmpty() && !inPip) builder.setSourceRectHint(new Rect(videoRect));
        else if (player != null && player.getGlobalVisibleRect(rect) && !rect.isEmpty()) builder.setSourceRectHint(rect);
        if (Build.VERSION.SDK_INT >= 31) builder.setAutoEnterEnabled(automatic).setSeamlessResizeEnabled(false);
        return builder.build();
    }

    private void updatePipParams() {
        if (!pipSupported() || isFinishing() || isDestroyed() || inPip || isInPictureInPictureMode()) return;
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
        if(!miniActive&&web!=null&&web.getWidth()>dp(280))normalWebWidth=web.getWidth();
        setPipTransition(true);
        try {
            boolean entered = enterPictureInPictureMode(pipParams(false));
            pipStatus = entered ? "Entry accepted" : "Android rejected entry";
            if (!entered) { leaving = false; setNativeBackground(false); setPipTransition(false); }
            return entered;
        } catch (RuntimeException e) {
            pipStatus = "Entry: " + e.getClass().getSimpleName();
            leaving = false; setNativeBackground(false); setPipTransition(false);
            return false;
        }
    }

    @Override public boolean onPictureInPictureRequested() {
        return recentlyPlaying() && enterPipIfPossible();
    }

    private void setPipTransition(boolean enabled){
        if(pipTransition==enabled)return;
        pipTransition=enabled;
        if(web!=null)web.evaluateJavascript("if(window.__ylSetPipMode)window.__ylSetPipMode("+enabled+")",null);
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        prepareDeparture();
        if(recentlyPlaying()&&prefs.getBoolean("pip",true)&&pipAllowed())setPipTransition(true);
        if (Build.VERSION.SDK_INT < 31 && recentlyPlaying() && prefs.getBoolean("pip", true)) enterPipIfPossible();
    }

    @Override protected void onPause() {
        savePosition(true);
        if (recentlyPlaying()) prepareDeparture();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        activityVisible = true;
        leaving = inPip || isInPictureInPictureMode();
        if(!leaving)setPipTransition(false);
        setNativeBackground(leaving);
        if (web != null) { web.onResume(); pollPlaying(); }
        if (browseWeb != null && !inPip) browseWeb.onResume();
        updatePipParams();
    }

    @Override protected void onStop() {
        activityVisible = false;
        if(!inPip&&!isInPictureInPictureMode())setPipTransition(false);
        if (browseWeb != null) browseWeb.onPause();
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

    @Override public void onPictureInPictureModeChanged(boolean active, android.content.res.Configuration configuration) {
        super.onPictureInPictureModeChanged(active, configuration);
        inPip = active;
        pipStatus = active ? "Entered PiP" : "Exited PiP";
        setPipTransition(active);
        if (active) { leaving = true; setNativeBackground(true); }
        else { leaving = false; setNativeBackground(false); }
        if (miniActive) applyMiniLayout();
        else if (web != null) {
            if(active&&fullscreen==null)applyExternalPipLayout();else if(!active)restoreNormalWeb();
            web.evaluateJavascript("if(window.__ylPipLayout)window.__ylPipLayout(" + (active && fullscreen == null) + ")", null);
        }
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
        web.evaluateJavascript(focusScript, null);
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
        else if (miniActive) { if (browseWeb != null && browseWeb.canGoBack()) browseWeb.goBack(); else exitMiniPlayer(false); }
        else if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if (web != null) web.saveState(out);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        savePosition(true);
        backgroundArmed = false;
        artworkWorker.shutdownNow();
        artworkCache.evictAll();
        destroyBrowse();
        if (mediaSession != null) { mediaSession.setActive(false); mediaSession.release(); }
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
