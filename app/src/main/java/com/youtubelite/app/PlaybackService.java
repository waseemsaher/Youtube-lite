package com.youtubelite.app;
import android.app.*;
import android.content.*;
import android.media.session.MediaSession;
import android.media.session.MediaController;
import android.os.*;
public class PlaybackService extends Service {
    private static final String CHANNEL="youtube_lite_playback";
    private static PlaybackService active;
    private PowerManager.WakeLock wakeLock;
    private MediaSession.Token token;
    private String title="";
    private boolean playing, awake;
    static Intent intent(Context c,MediaSession.Token token,String title,boolean playing,boolean awake){
        return new Intent(c,PlaybackService.class).putExtra("token",token).putExtra("title",title)
            .putExtra("playing",playing).putExtra("awake",awake);
    }
    static void refresh(Context c,MediaSession.Token token,String title,boolean playing,boolean awake){
        if(active!=null)active.update(token,title,playing,awake,false);
    }
    @Override public void onCreate(){
        super.onCreate();active=this;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,"Background playback",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        if(i.hasExtra("command")){
            if(token!=null){
                MediaController.TransportControls controls=new MediaController(this,token).getTransportControls();
                String cmd=i.getStringExtra("command");
                if("play".equals(cmd))controls.play();else if("pause".equals(cmd))controls.pause();
                else if("rewind".equals(cmd))controls.rewind();else if("forward".equals(cmd))controls.fastForward();
            }
            return START_NOT_STICKY;
        }
        update(i.getParcelableExtra("token"),i.getStringExtra("title"),i.getBooleanExtra("playing",false),i.getBooleanExtra("awake",false),true);
        return START_NOT_STICKY;
    }
    private PendingIntent action(String cmd,int code){
        return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).putExtra("command",cmd),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private void update(MediaSession.Token next,String name,boolean nowPlaying,boolean keepAwake,boolean first){
        if(!first&&java.util.Objects.equals(token,next)&&java.util.Objects.equals(title,name)&&playing==nowPlaying&&awake==keepAwake)return;
        token=next;title=name;playing=nowPlaying;awake=keepAwake;
        Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.MediaStyle style=new Notification.MediaStyle().setShowActionsInCompactView(0,1,2);
        if(token!=null)style.setMediaSession(token);
        Notification notification=new Notification.Builder(this,CHANNEL).setContentTitle(title==null?"YouTube Lite":title)
            .setContentText("YouTube Lite").setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pending).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing).setStyle(style)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_rew,"Back 10 seconds",action("rewind",1)).build())
            .addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,
                playing?"Pause":"Play",action(playing?"pause":"play",2)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_ff,"Forward 10 seconds",action("forward",3)).build()).build();
        if(first)startForeground(75,notification);else getSystemService(NotificationManager.class).notify(75,notification);
        if(keepAwake){
            if(wakeLock==null){wakeLock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"YouTubeLite:playback");wakeLock.setReferenceCounted(false);}
            if(!wakeLock.isHeld())wakeLock.acquire();
        }else if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
    }
    @Override public void onDestroy(){
        if(active==this)active=null;
        if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}