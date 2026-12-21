package id.pribadi.tv;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.os.*;
import android.util.*;
import javax.net.ssl.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

public class ChannelService extends Service {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile SSLServerSocket server;
    private volatile SSLSocket peer;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable expire=this::stopSelf;
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        NotificationManager notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        notifications.createNotificationChannel(new NotificationChannel("channels","Daftar saluran TV",NotificationManager.IMPORTANCE_LOW));
        startForeground(8,new Notification.Builder(this,"channels")
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size).setContentTitle("Mengirim daftar saluran ke HP")
            .setContentText("Saluran dari TV ini").build());
        handler.removeCallbacks(expire);handler.postDelayed(expire,90000);
        if(server!=null)return START_NOT_STICKY;
        String certificate=intent.getStringExtra("client");
        worker.execute(()->serve(certificate));
        return START_NOT_STICKY;
    }
    private void serve(String certificate) {
        try {
            byte[] expected=Base64.decode(certificate,Base64.URL_SAFE|Base64.NO_WRAP);
            if(expected.length>8192)throw new IOException("Identitas tidak valid");
            server=ClientIdentity.load(this).listen(8744,expected);
            server.setSoTimeout(80000);
            while(!Thread.currentThread().isInterrupted()) {
                try(SSLSocket socket=(SSLSocket)server.accept()) {
                    peer=socket;socket.setSoTimeout(6000);socket.setTcpNoDelay(true);socket.startHandshake();
                    JSONArray channels=loadChannels();
                    byte[] data=channels.toString().getBytes(StandardCharsets.UTF_8);
                    DataOutputStream out=new DataOutputStream(socket.getOutputStream());
                    out.writeInt(data.length);out.write(data);out.flush();
                    Log.i("ChannelCatalog","Delivered "+channels.length()+" channels");
                    break;
                } catch(SSLException rejected) {Log.w("ChannelCatalog","Unrecognized client");}
            }
        } catch(Exception error) {Log.e("ChannelCatalog","Unable to read channel list",error);}
        finally {handler.post(this::stopSelf);}
    }
    private JSONArray loadChannels() throws Exception {
        String[] columns={TvContract.Channels._ID,TvContract.Channels.COLUMN_DISPLAY_NUMBER,
            TvContract.Channels.COLUMN_DISPLAY_NAME,TvContract.Channels.COLUMN_TYPE,TvContract.Channels.COLUMN_BROWSABLE};
        JSONArray list=new JSONArray();
        try(Cursor cursor=getContentResolver().query(TvContract.Channels.CONTENT_URI,columns,null,null,null)) {
            if(cursor==null)return list;
            while(cursor.moveToNext()) {
                if(TvContract.Channels.TYPE_PREVIEW.equals(cursor.getString(3)) || cursor.getInt(4)==0)continue;
                String name=cursor.getString(2);
                if(name==null || name.trim().isEmpty())continue;
                JSONObject channel=new JSONObject();
                channel.put("id",cursor.getLong(0));
                channel.put("number",cursor.getString(1));
                channel.put("name",name.trim());
                list.put(channel);
            }
        }
        return list;
    }
    @Override public void onDestroy(){
        handler.removeCallbacksAndMessages(null);
        try{if(server!=null)server.close();}catch(IOException ignored){}
        try{if(peer!=null)peer.close();}catch(IOException ignored){}
        worker.shutdownNow();
        super.onDestroy();
    }
}
