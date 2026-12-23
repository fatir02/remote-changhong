package id.pribadi.tv;

import android.os.*;
import android.util.Base64;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Independent authenticated input channel; no MediaProjection or image encoding. */
final class ControlServer {
    private final PointerService service;
    private final String certificate;
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean closed;
    private volatile SSLServerSocket server;
    private volatile SSLSocket peer;
    ControlServer(PointerService service,String certificate){this.service=service;this.certificate=certificate;}
    void start(){new Thread(this::run,"TV input").start();}
    private void run(){
        try {
            byte[] expected=Base64.decode(certificate,Base64.URL_SAFE|Base64.NO_WRAP);
            if(expected.length>8192)throw new IOException("Invalid identity");
            SSLServerSocket listening=ClientIdentity.load(service).listen(8745,expected);
            server=listening;
            if(closed){listening.close();return;}
            listening.setSoTimeout(60000);
            while(!closed){
                try(SSLSocket socket=(SSLSocket)listening.accept()) {
                    peer=socket;socket.setTcpNoDelay(true);socket.setSoTimeout(15000);socket.startHandshake();android.util.Log.i("RemoteInput","Authenticated controller connected");
                    DataInputStream in=new DataInputStream(socket.getInputStream());
                    DataOutputStream out=new DataOutputStream(socket.getOutputStream());
                    while(!closed){
                        int command=in.readUnsignedByte();
                        boolean ok=true;
                        if(command==2 || command==3){
                            float x=in.readFloat(),y=in.readFloat();
                            if(!Float.isFinite(x)||!Float.isFinite(y))throw new IOException("Invalid position");
                            PointerService.move(x,y,command==3);
                        } else if(command==6){
                            int length=in.readInt();
                            if(length<0 || length>65536)throw new IOException("Text too long");
                            byte[] bytes=new byte[length];in.readFully(bytes);
                            String text=new String(bytes,StandardCharsets.UTF_8);
                            boolean[] result={false};CountDownLatch done=new CountDownLatch(1);
                            main.post(()->{try{result[0]=service.replaceFocusedText(text);}finally{done.countDown();}});
                            ok=done.await(2,TimeUnit.SECONDS)&&result[0];
                            android.util.Log.i("RemoteInput","Focused text action accepted="+ok);
                        } else if(command==4){PointerService.hide();return;}
                        else if(command!=7)throw new IOException("Invalid command");
                        out.writeBoolean(ok);out.flush();
                    }
                } catch(IOException rejected){if(closed)return;}
            }
        } catch(Exception error){if(!closed)android.util.Log.w("RemoteInput","Input session ended",error);}
        finally{close();}
    }
    void close(){
        closed=true;
        try{if(server!=null)server.close();}catch(IOException ignored){}
        SocketCloser.close(peer);
    }
}
