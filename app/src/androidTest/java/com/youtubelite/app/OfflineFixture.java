package com.youtubelite.app;
import android.webkit.*;
import java.io.*;
import java.util.*;
final class OfflineFixture extends WebViewClient {
    static final String PAGE="https://m.youtube.com/watch?v=fixture";
    static final String MEDIA="https://m.youtube.com/yl-fixture.mp4";
    final byte[] video;
    final Runnable ready;
    OfflineFixture(byte[] video,Runnable ready){this.video=video;this.ready=ready;}
    static byte[] read(android.content.Context c)throws Exception{
        try(InputStream in=c.getAssets().open("fixture.mp4");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);return out.toByteArray();
        }
    }
    @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest req){
        String url=req.getUrl().toString();
        if(PAGE.equals(url)){
            String html="<html><head><meta name='viewport' content='width=device-width, initial-scale=1'><title>Fixture - YouTube</title></head><body><div style='width:120px;height:70px;overflow:hidden;transform:translateX(10px)'><video autoplay loop muted playsinline preload='auto' style='width:320px;height:180px' src='"+MEDIA+"'></video></div><p>Other content</p></body></html>";
            return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(html.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
        if(MEDIA.equals(url)){
            int start=0,end=video.length-1;String range=req.getRequestHeaders().get("Range");
            if(range==null)range=req.getRequestHeaders().get("range");
            if(range!=null&&range.startsWith("bytes=")){
                try{String[] parts=range.substring(6).split("-",2);if(!parts[0].isEmpty())start=Integer.parseInt(parts[0]);if(parts.length>1&&!parts[1].isEmpty())end=Math.min(end,Integer.parseInt(parts[1]));}catch(Exception e){start=0;end=video.length-1;}
            }
            if(start<0||start>end||start>=video.length)return new WebResourceResponse("text/plain","UTF-8",416,"Range Not Satisfiable",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            Map<String,String> headers=new HashMap<>();headers.put("Accept-Ranges","bytes");headers.put("Content-Length",String.valueOf(end-start+1));
            if(range!=null)headers.put("Content-Range","bytes "+start+"-"+end+"/"+video.length);
            return new WebResourceResponse("video/mp4",null,range==null?200:206,range==null?"OK":"Partial Content",headers,new ByteArrayInputStream(video,start,end-start+1));
        }
        return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
    }
    @Override public void onPageFinished(WebView view,String url){if(PAGE.equals(url))ready.run();}
    static void attach(MainActivity a,byte[] bytes){
        try{
            java.lang.reflect.Field f=MainActivity.class.getDeclaredField("web");f.setAccessible(true);WebView w=(WebView)f.get(a);
            w.stopLoading();w.setWebViewClient(new OfflineFixture(bytes,()->{
                try{java.lang.reflect.Method m=MainActivity.class.getDeclaredMethod("injectSettings");m.setAccessible(true);m.invoke(a);}catch(Exception e){throw new AssertionError(e);}
            }));
            w.loadUrl(PAGE);
        }catch(Exception e){throw new AssertionError(e);}
    }
}