package com.youtubelite.app;
import android.app.Instrumentation;
import android.content.Context;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.webkit.WebView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class PlaybackInstrumentedTest {
    private Object field(MainActivity a,String name){
        try{Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(a);}
        catch(Exception e){throw new AssertionError(e);}
    }
    private String js(ActivityScenario<MainActivity> scenario,String source)throws Exception{
        AtomicReference<String> result=new AtomicReference<>();CountDownLatch done=new CountDownLatch(1);
        scenario.onActivity(a->((WebView)field(a,"web")).evaluateJavascript(source,v->{result.set(v);done.countDown();}));
        assertTrue("WebView JavaScript response",done.await(10,TimeUnit.SECONDS));return result.get();
    }
    private void waitFor(ActivityScenario<MainActivity> scenario,String expr)throws Exception{
        for(int i=0;i<40;i++){if("true".equals(js(scenario,expr)))return;SystemClock.sleep(500);}
        fail("Timed out: "+expr+"; "+js(scenario,"JSON.stringify({url:location.href,media:!!window.__ylMediaCommand,pip:!!window.__ylPipLayout,ready:document.querySelector(\'video\')?.readyState,error:document.querySelector(\'video\')?.error?.code})"));
    }
    @Test public void aspectRatioBounds(){
        assertEquals(new android.util.Rational(16,9),MainActivity.safeAspectRatio(1920,1080));
        assertEquals(new android.util.Rational(9,16),MainActivity.safeAspectRatio(1080,1920));
        assertEquals(new android.util.Rational(239,100),MainActivity.safeAspectRatio(10000,10));
    }
    @Test public void webViewMediaSessionAndPipLayout()throws Exception{
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context target=inst.getTargetContext();
        target.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putBoolean("tipShown",true).putBoolean("pip",false).putBoolean("background",true).commit();
        byte[] clip=OfflineFixture.read(inst.getContext());
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->OfflineFixture.attach(a,clip));
            waitFor(scenario,"!!window.__ylMediaCommand && !!window.__ylPipLayout && !!document.querySelector('video') && document.querySelector('video').readyState>=2");
            js(scenario,"document.querySelector('video').play();true");waitFor(scenario,"!document.querySelector('video').paused");
            SystemClock.sleep(2500);
            scenario.onActivity(a->{MediaSession session=(MediaSession)field(a,"mediaSession");assertTrue(session.isActive());assertEquals(PlaybackState.STATE_PLAYING,session.getController().getPlaybackState().getState());session.getController().getTransportControls().pause();});
            waitFor(scenario,"document.querySelector('video').paused");
            scenario.onActivity(a->((MediaSession)field(a,"mediaSession")).getController().getTransportControls().play());
            waitFor(scenario,"!document.querySelector('video').paused");
            assertEquals("true",js(scenario,"(function(){var n=document.createElement('ytm-pivot-bar-renderer');n.innerHTML='<ytm-pivot-bar-item-renderer tab-identifier=\"pivot-shorts\">Shorts</ytm-pivot-bar-item-renderer><ytm-pivot-bar-item-renderer>Home</ytm-pivot-bar-item-renderer><ytm-pivot-bar-item-renderer>فيديوهات قصيرة</ytm-pivot-bar-item-renderer>';document.body.appendChild(n);window.__ylOptions.shorts=true;window.__ylApply();var t=n.children;var on=getComputedStyle(t[0]).display==='none'&&getComputedStyle(t[2]).display==='none'&&getComputedStyle(t[1]).display!=='none';window.__ylOptions.shorts=false;window.__ylApply();var off=getComputedStyle(t[0]).display!=='none'&&getComputedStyle(t[2]).display!=='none';n.remove();window.__ylOptions.shorts=true;window.__ylApply();return on&&off})()"));
            assertEquals("true",js(scenario,"window.__ylPipLayout(true);(function(){var v=document.querySelector('video'),r=v.getBoundingClientRect();return Math.abs(r.width-innerWidth)<3&&Math.abs(r.height-innerHeight)<3&&getComputedStyle(v).objectFit==='contain'&&getComputedStyle(v.parentElement).overflow==='visible'})()"));
            assertEquals("true",js(scenario,"window.__ylPipLayout(false);!document.documentElement.classList.contains('yl-pip')&&!document.querySelector('video').classList.contains('yl-pip-video')"));
            assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",MainActivity.thumbnailUrl("dQw4w9WgXcQ"));
            assertNull(MainActivity.thumbnailUrl("../invalid"));
            scenario.onActivity(a->{try{
                Field f=MainActivity.class.getDeclaredField("artwork");f.setAccessible(true);f.set(a,android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888));
                java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("updateMediaSession");m.setAccessible(true);m.invoke(a);
                assertNotNull(((MediaSession)field(a,"mediaSession")).getController().getMetadata().getBitmap(android.media.MediaMetadata.METADATA_KEY_ART));
                m=MainActivity.class.getDeclaredMethod("enterMiniPlayer");m.setAccessible(true);m.invoke(a);
                assertEquals(Boolean.TRUE,field(a,"miniActive"));assertNotNull(field(a,"browseWeb"));
            }catch(Exception e){throw new AssertionError(e);}});
            waitFor(scenario,"document.documentElement.classList.contains('yl-pip')");
            assertEquals("true",js(scenario,"!document.querySelector('video').paused"));
            double miniStart=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            assertEquals("true",js(scenario,"(function(){var v=document.querySelector('video');for(var i=0;i<10;i++)v.pause();return !v.paused})()"));
            scenario.onActivity(a->{try{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("moveMini",float.class,float.class);m.setAccessible(true);m.invoke(a,24f,24f);assertTrue(((WebView)field(a,"web")).getTranslationX()>=0);}catch(Exception e){throw new AssertionError(e);}});
            SystemClock.sleep(3500);
            assertTrue("Mini video keeps advancing while moved",Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"))>miniStart);
            scenario.onActivity(a->{try{
                java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("exitMiniPlayer",boolean.class);m.setAccessible(true);m.invoke(a,false);
                assertEquals(Boolean.FALSE,field(a,"miniActive"));assertNull(field(a,"browseWeb"));
            }catch(Exception e){throw new AssertionError(e);}});
            waitFor(scenario,"!document.documentElement.classList.contains('yl-pip')");
            // Test a real OS transition as well as layout, with the same media element.
            assertTrue("Emulator PiP support",target.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE));
            target.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putBoolean("pip",true).commit();
            scenario.onActivity(a->{
                try{
                    java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("enterPipIfPossible");m.setAccessible(true);
                    assertEquals(Boolean.TRUE,m.invoke(a));
                }catch(Exception e){throw new AssertionError(e);}
            });
            AtomicReference<Boolean> pip=new AtomicReference<>(false);
            for(int i=0;i<20&&!pip.get();i++){SystemClock.sleep(500);scenario.onActivity(a->pip.set(a.isInPictureInPictureMode()));}
            assertTrue("Android entered PiP",pip.get());
            waitFor(scenario,"document.documentElement.classList.contains('yl-pip')");
            assertEquals("true",js(scenario,"(function(){var v=document.querySelector('video'),r=v.getBoundingClientRect();return Math.abs(r.width-innerWidth)<3&&Math.abs(r.height-innerHeight)<3&&getComputedStyle(v).objectFit==='contain'})()"));
            assertEquals("true",js(scenario,"(function(){var v=document.querySelector('video');for(var i=0;i<10;i++)v.pause();return !v.paused})()"));
            double p1=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            SystemClock.sleep(2000);
            double p2=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            assertTrue("Playback advances in PiP",p2>p1);
            js(scenario,"window.__ylMediaCommand('pause',0);true");waitFor(scenario,"document.querySelector('video').paused");
            js(scenario,"window.__ylMediaCommand('play',0);true");waitFor(scenario,"!document.querySelector('video').paused");
            target.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putBoolean("pip",false).commit();
            target.startActivity(new android.content.Intent(target,MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            for(int i=0;i<20&&pip.get();i++){SystemClock.sleep(500);scenario.onActivity(a->pip.set(a.isInPictureInPictureMode()));}
            assertFalse("Android exited PiP",pip.get());
            js(scenario,"document.querySelector('video').currentTime=0;document.querySelector('video').play();true");
            try(android.os.ParcelFileDescriptor fd=inst.getUiAutomation().executeShellCommand("input keyevent KEYCODE_HOME")){}
            SystemClock.sleep(1500);
            double bg1=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            SystemClock.sleep(2000);
            double bg2=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            assertTrue("Playback advances while backgrounded",bg2>bg1);
        }
    }
}