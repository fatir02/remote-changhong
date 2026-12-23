package id.pribadi.remote;

import android.content.Context;
import android.graphics.*;
import android.util.Base64;
import javax.net.ssl.*;
import java.net.*;
import java.io.*;
import java.security.*;
import java.security.cert.*;
import java.util.concurrent.*;

final class ScreenPreview {
    interface Listener {
        void status(String text);
        void frame(Bitmap bitmap);
    }
    private final Context context;
    private final Listener listener;
    private final TvConnection remote;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean stopped=true;
    private volatile SSLSocket socket;
    private final java.util.ArrayDeque<Touch> touches=new java.util.ArrayDeque<>();
    private static final class Touch {
        final int type,duration;
        final float x1,y1,x2,y2;
        Touch(int type,float x1,float y1,float x2,float y2,int duration) {
            this.type=type;this.x1=x1;this.y1=y1;this.x2=x2;this.y2=y2;this.duration=duration;
        }
    }
    private volatile boolean stopCapture;
    ScreenPreview(Context context,TvConnection remote,Listener listener) {
        this.context=context;this.remote=remote;this.listener=listener;
    }
    boolean isRunning(){return !stopped;}
    void start(String host) {
        if(!stopped)return;
        synchronized(this){touches.clear();}
        stopped=false;
        stopCapture=false;
        worker.execute(()->run(host));
    }
    private void run(String host) {
        try {
            ClientIdentity identity=ClientIdentity.load(context);
            String cert=Base64.encodeToString(identity.certificate.getEncoded(),Base64.URL_SAFE|Base64.NO_WRAP);
            remote.openPreview(cert);
            listener.status("Setujui berbagi layar di TV. Pendamping Remote harus terpasang.");
            SSLSocketFactory factory=CompanionTls.factory(context,identity,host);
            long deadline=System.currentTimeMillis()+60000;
            while(!stopped && System.currentTimeMillis()<deadline) {
                try {
                    socket=(SSLSocket)factory.createSocket();
                    socket.connect(new InetSocketAddress(host,8743),1800);
                    socket.setSoTimeout(6000);
                    socket.setTcpNoDelay(true);
                    socket.startHandshake();
                    break;
                } catch(IOException error) {
                    closeSocket();
                    if(error instanceof SSLHandshakeException)throw error;
                    Thread.sleep(1000);
                }
            }
            if(stopped)return;
            if(socket==null || !socket.isConnected())throw new IOException("Pendamping belum siap");
            CompanionTls.remember(context,host,socket);
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            listener.status("Layar langsung · ketuk gambar untuk klik. Konten terlindungi dapat tampil hitam.");
            long measuredAt=System.nanoTime();
            int frameCount=0;
            while(!stopped) {
                if(stopCapture){out.writeByte(4);out.flush();break;}
                Touch touch=takeTouch();
                if(touch!=null) {
                    out.writeByte(touch.type);out.writeFloat(touch.x1);out.writeFloat(touch.y1);
                    if(touch.type==5){out.writeFloat(touch.x2);out.writeFloat(touch.y2);out.writeInt(touch.duration);}
                    out.flush();
                    if(!in.readBoolean())listener.status("Aktifkan Kursor Remote di Aksesibilitas TV untuk memakai kursor.");
                }
                long requestedAt=System.nanoTime();
                out.writeByte(1);out.flush();
                int length=in.readInt();
                if(length<0 || length>2097152)throw new IOException("Ukuran gambar tidak valid");
                byte[] frame=new byte[length];in.readFully(frame);
                if(length>0) {
                    Bitmap image=BitmapFactory.decodeByteArray(frame,0,length);
                    if(image!=null){listener.frame(image);frameCount++;}
                }
                long elapsed=System.nanoTime()-measuredAt;
                if(elapsed>=2000000000L){
                    String stats=frameCount==0 ?
                        "Tidak ada bingkai baru · layar diam atau konten dilindungi" :
                        String.format(java.util.Locale.US,"Layar langsung · %.0f FPS · jaringan %d ms",
                            frameCount*1000000000d/elapsed,(System.nanoTime()-requestedAt)/1000000);
                    listener.status(stats);
                    android.util.Log.i("PreviewStats",stats);
                    measuredAt=System.nanoTime();frameCount=0;
                }
                // Include download/decode time in the 60 Hz budget instead of adding 16 ms to every frame.
                long remaining=16666667L-(System.nanoTime()-requestedAt);
                if(remaining>0)TimeUnit.NANOSECONDS.sleep(remaining);
            }
        } catch(Exception error) {
            android.util.Log.w("RemotePreview","Preview connection failed",error);
            if(!stopped)listener.status("Pratinjau belum tersedia. Pasang pendamping dan setujui izin layar di TV.");
        } finally {
            closeSocket();
            stopped=true;
        }
    }
    private synchronized Touch takeTouch(){return touches.pollFirst();}
    synchronized void pointer(float x,float y,boolean click) {
        if(stopped){listener.status("Mulai layar TV terlebih dahulu untuk memakai kursor.");return;}
        if(!click) touches.removeIf(touch->touch.type==2);
        if(touches.size()<12)touches.addLast(new Touch(click?3:2,x,y,0,0,0));
    }
    synchronized void swipe(float x1,float y1,float x2,float y2,int duration) {
        if(!stopped && touches.size()<12)touches.addLast(new Touch(5,x1,y1,x2,y2,duration));
    }
    void stop(boolean remoteStop) {
        if(remoteStop && socket!=null && socket.isConnected()) {
            stopCapture=true;
            return;
        }
        stopped=true;closeSocket();
    }
    private void closeSocket() {
        SSLSocket old=socket;socket=null;
        SocketCloser.close(old);
    }
    void shutdown(){stop(false);worker.shutdownNow();}
}
