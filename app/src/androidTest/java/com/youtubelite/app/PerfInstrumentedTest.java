package com.youtubelite.app;
import android.content.Context;
import android.os.*;
import android.webkit.WebView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
@RunWith(AndroidJUnit4.class)
public class PerfInstrumentedTest {
    private String js(ActivityScenario<MainActivity> scenario,String code)throws Exception{
        AtomicReference<String> val=new AtomicReference<>();CountDownLatch latch=new CountDownLatch(1);
        scenario.onActivity(a->{try{java.lang.reflect.Field f=MainActivity.class.getDeclaredField("web");f.setAccessible(true);((WebView)f.get(a)).evaluateJavascript(code,v->{val.set(v);latch.countDown();});}catch(Exception e){throw new AssertionError(e);}});
        assertTrue(latch.await(10,TimeUnit.SECONDS));return val.get();
    }
    @Test public void sameOfflineVideoBenchmark()throws Exception{
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context c=inst.getTargetContext();c.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putBoolean("tipShown",true).putBoolean("pip",false).commit();
        byte[] bytes=OfflineFixture.read(inst.getContext());
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            long start=SystemClock.elapsedRealtime();scenario.onActivity(a->OfflineFixture.attach(a,bytes));
            boolean ready=false;
            for(int i=0;i<80;i++){if("true".equals(js(scenario,"!!document.querySelector('video')&&document.querySelector('video').readyState>=2&&!!window.__ylMediaCommand"))){ready=true;break;}SystemClock.sleep(250);}
            assertTrue("Offline fixture ready",ready);
            long load=SystemClock.elapsedRealtime()-start;
            js(scenario,"document.querySelector('video').play();true");SystemClock.sleep(2000);
            long cpu=android.os.Process.getElapsedCpuTime(),clock=SystemClock.elapsedRealtime();
            double p1=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            SystemClock.sleep(10000);
            long cpuMs=android.os.Process.getElapsedCpuTime()-cpu,elapsed=SystemClock.elapsedRealtime()-clock;
            double p2=Double.parseDouble(js(scenario,"document.querySelector('video').currentTime"));
            long pss=Debug.getPss();
            assertTrue("Video plays",p2>p1);
            android.util.Log.i("YLBenchmark","RESULT fixture_ready_ms="+load+" main_process_cpu_ms="+cpuMs+" sample_ms="+elapsed+" main_process_pss_kib="+pss+" played_seconds="+(p2-p1));
        }
    }
}