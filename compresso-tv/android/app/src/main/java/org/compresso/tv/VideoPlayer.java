package org.compresso.tv;
import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.Toast;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
public class VideoPlayer extends Activity {
 private ExoPlayer player; private PlayerView view; private long position=0; private long pressed=-1; private int held=0;
 @Override public void onCreate(Bundle b){super.onCreate(b);view=new PlayerView(this);setContentView(view);view.setFocusable(true);view.requestFocus();}
 @Override protected void onStart(){super.onStart();player=new ExoPlayer.Builder(this).build();view.setPlayer(player);
 player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(1280,720).build());
 player.addListener(new Player.Listener(){@Override public void onPlayerError(PlaybackException e){Toast.makeText(VideoPlayer.this,"Fuente no disponible: "+e.getErrorCodeName(),Toast.LENGTH_LONG).show();}});
 player.setMediaItem(MediaItem.fromUri(getIntent().getStringExtra("url")));player.seekTo(position);player.prepare();player.play();}
 @Override protected void onStop(){if(player!=null){position=player.getCurrentPosition();view.setPlayer(null);player.release();player=null;}pressed=-1;held=0;super.onStop();}
 @Override public boolean dispatchKeyEvent(KeyEvent e){int k=e.getKeyCode();if(player!=null&&(k==KeyEvent.KEYCODE_MEDIA_FAST_FORWARD||k==KeyEvent.KEYCODE_MEDIA_REWIND)){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){pressed=e.getEventTime();held=k;return true;}if(e.getAction()==KeyEvent.ACTION_UP){if(!e.isCanceled()&&held==k&&pressed>=0&&player.isCurrentMediaItemSeekable()){long delta=e.getEventTime()-pressed>=3000?60000:15000;long dest=player.getCurrentPosition()+(k==KeyEvent.KEYCODE_MEDIA_REWIND?-delta:delta);long duration=player.getDuration();player.seekTo(Math.max(0,duration>0?Math.min(duration,dest):dest));}pressed=-1;held=0;return true;}return true;}return super.dispatchKeyEvent(e);}
 @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus){pressed=-1;held=0;}}
}
