package id.pribadi.tv;

import android.app.*;
import android.os.*;
import android.content.*;
import android.media.*;
import android.media.projection.*;
import android.hardware.display.*;
import android.graphics.*;
import android.util.*;
import javax.net.ssl.*;
import java.io.*;
import java.nio.*;
import java.security.*;
import java.security.cert.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** A capture session explicitly approved on the TV, served over mutual TLS. */
public class PreviewService extends Service {
    private final ExecutorService network=Executors.newCachedThreadPool();
    private final AtomicBoolean running=new AtomicBoolean();
    private volatile byte[] jpeg;
    private volatile SSLSocket client;
    private SSLServerSocket server;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread captureThread;
    private Handler captureHandler;
    private boolean captureScheduled;
    private long lastFrame,lastClient;
    // Keep CPU encoding below roughly half a core; never queue old frames.
    private long encodeAverageNanos;
    private Bitmap rawFrame,outputFrame;
    private Canvas frameCanvas;
    private final ByteArrayOutputStream encodedFrame=new ByteArrayOutputStream(65536);
    private Handler main;
    private final Runnable idleCheck=new Runnable() {
        public void run() {
            if(System.currentTimeMillis()-lastClient>60000) {stopSelf();return;}
            main.postDelayed(this,10000);
        }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if(intent==null || "stop".equals(intent.getAction())) {stopSelf();return START_NOT_STICKY;}
        if(running.get())return START_NOT_STICKY;
        NotificationManager notifications=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        notifications.createNotificationChannel(new NotificationChannel("preview","Layar TV ke HP",NotificationManager.IMPORTANCE_LOW));
        Intent stop=new Intent(this,PreviewService.class).setAction("stop");
        PendingIntent stopAction=PendingIntent.getService(this,0,stop,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification=new Notification.Builder(this,"preview")
            .setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Layar TV sedang dibagikan")
            .setContentText("Pendamping Remote · ketuk Hentikan untuk mengakhiri")
            .addAction(new Notification.Action.Builder(null,"Hentikan",stopAction).build()).build();
        startForeground(7,notification);
        try {
            byte[] expected=Base64.decode(intent.getStringExtra("client"),Base64.URL_SAFE|Base64.NO_WRAP);
            if(expected.length>8192)throw new IOException("Sertifikat tidak valid");
            ClientIdentity identity=ClientIdentity.load(this);
            server=identity.listen(8743,expected);
            running.set(true);
            main=new Handler(Looper.getMainLooper());
            lastClient=System.currentTimeMillis();
            main.postDelayed(idleCheck,10000);
            MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            Intent consent=intent.getParcelableExtra("consent");
            projection=manager.getMediaProjection(Activity.RESULT_OK,consent);
            if(projection==null)throw new IOException("Izin layar tidak tersedia");
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onStop(){stopSelf();}
            },main);
            captureThread=new HandlerThread("TV capture");
            captureThread.start();
            DisplayMetrics metrics=new DisplayMetrics();
            ((android.view.WindowManager)getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(metrics);
            int width=480;
            int height=Math.max(2,Math.round(480f*metrics.heightPixels/metrics.widthPixels));
            reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);
            captureHandler=new Handler(captureThread.getLooper());
            reader.setOnImageAvailableListener(source->{
                if(captureScheduled || !running.get())return;
                captureScheduled=true;
                long interval=Math.max(16666667L,encodeAverageNanos*2);
                long remaining=interval-(System.nanoTime()-lastFrame);
                long delay=Math.max(0,(remaining+999999)/1000000);
                captureHandler.postDelayed(()->{
                    captureScheduled=false;
                    if(running.get())capture(source,width,height);
                },delay);
            },captureHandler);
            display=projection.createVirtualDisplay("Remote preview",width,height,metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,null);
            network.execute(this::accept);
        } catch(Exception error) {
            Log.e("TVPreview","Capture session failed",error);
            android.widget.Toast.makeText(this,"Layar TV gagal dibagikan. Cek dukungan dan izin TV.",android.widget.Toast.LENGTH_LONG).show();
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void capture(ImageReader source,int width,int height) {
        try(Image image=source.acquireLatestImage()) {
            if(image==null)return;
            if(client==null)return;
            lastFrame=System.nanoTime();
            Image.Plane plane=image.getPlanes()[0];
            int padded=plane.getRowStride()/plane.getPixelStride();
            if(rawFrame==null || rawFrame.getWidth()!=padded) {
                if(rawFrame!=null)rawFrame.recycle();
                rawFrame=Bitmap.createBitmap(padded,height,Bitmap.Config.ARGB_8888);
            }
            if(outputFrame==null) {
                outputFrame=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
                frameCanvas=new Canvas(outputFrame);
            }
            plane.getBuffer().rewind();
            rawFrame.copyPixelsFromBuffer(plane.getBuffer());
            frameCanvas.drawBitmap(rawFrame,0,0,null);
            encodedFrame.reset();
            outputFrame.compress(Bitmap.CompressFormat.JPEG,45,encodedFrame);
            jpeg=encodedFrame.toByteArray();
            long cost=System.nanoTime()-lastFrame;
            encodeAverageNanos=encodeAverageNanos==0?cost:(encodeAverageNanos*7+cost)/8;
        } catch(RuntimeException error) {Log.w("TVPreview","Frame unavailable",error);}
    }
    private void accept() {
        while(running.get()) {
            try {
                SSLSocket incoming=(SSLSocket)server.accept();
                incoming.setSoTimeout(8000);
                incoming.setTcpNoDelay(true);
                network.execute(()->serve(incoming));
            } catch(IOException error) {if(running.get())Log.w("TVPreview","Accept failed",error);}
        }
    }
    private void serve(SSLSocket socket) {
        try(SSLSocket peer=socket) {
            peer.startHandshake();
            SSLSocket previous=client;
            client=peer;
            if(previous!=null)try{previous.close();}catch(IOException ignored){}
            DataInputStream in=new DataInputStream(peer.getInputStream());
            DataOutputStream out=new DataOutputStream(peer.getOutputStream());
            byte[] previousFrame=null;
            while(running.get() && peer==client) {
                int command=in.readUnsignedByte();
                lastClient=System.currentTimeMillis();
                if(command==1) {
                    byte[] frame=jpeg;
                    if(frame==null || frame==previousFrame)frame=new byte[0];
                    else previousFrame=frame;
                    out.writeInt(frame.length);out.write(frame);out.flush();
                } else if(command==2 || command==3) {
                    float x=in.readFloat(),y=in.readFloat();
                    if(!Float.isFinite(x)||!Float.isFinite(y))throw new IOException("Posisi tidak valid");
                    PointerService.move(x,y,command==3);
                    out.writeBoolean(PointerService.available());out.flush();
                } else if(command==5) {
                    float x1=in.readFloat(),y1=in.readFloat(),x2=in.readFloat(),y2=in.readFloat();
                    int duration=in.readInt();
                    if(!Float.isFinite(x1)||!Float.isFinite(y1)||!Float.isFinite(x2)||!Float.isFinite(y2))
                        throw new IOException("Posisi tidak valid");
                    PointerService.swipe(x1,y1,x2,y2,duration);
                    out.writeBoolean(PointerService.available());out.flush();
                } else if(command==4) {
                    main.post(this::stopSelf);return;
                } else throw new IOException("Perintah tidak dikenal");
            }
        } catch(IOException error) {if(running.get())Log.d("TVPreview","Viewer disconnected");}
    }
    @Override public void onDestroy() {
        running.set(false);
        if(main!=null)main.removeCallbacksAndMessages(null);
        try{if(server!=null)server.close();}catch(IOException ignored){}
        SocketCloser.close(client);
        if(captureHandler!=null) {
            captureHandler.removeCallbacksAndMessages(null);
            captureHandler.post(()->{
                if(rawFrame!=null){rawFrame.recycle();rawFrame=null;}
                if(outputFrame!=null){outputFrame.recycle();outputFrame=null;}
            });
        }
        if(display!=null)display.release();
        if(reader!=null)reader.close();
        if(projection!=null)projection.stop();
        if(captureThread!=null)captureThread.quitSafely();
        network.shutdownNow();
        PointerService.hide();
        super.onDestroy();
    }
}
