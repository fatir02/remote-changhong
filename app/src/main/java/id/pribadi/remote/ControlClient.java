package id.pribadi.remote;

import android.content.Context;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.net.ssl.*;

final class ControlClient {
    interface Result {void complete(boolean success);}
    private final Context context;
    private final TvConnection remote;
    private final java.util.function.Consumer<String> status;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final LinkedBlockingDeque<Task> tasks=new LinkedBlockingDeque<>(24);
    private volatile SSLSocket socket;
    private volatile boolean running;
    private boolean shutdown;
    private static final class Task {
        int command;float x,y;String text;Result result;
        Task(int command){this.command=command;}
    }
    ControlClient(Context context,TvConnection remote,java.util.function.Consumer<String> status){this.context=context;this.remote=remote;this.status=status;}
    synchronized void start(String host){
        if(running || shutdown)return;
        if(host.isEmpty()){status.accept("Hubungkan ke TV dahulu.");return;}
        running=true;worker.execute(()->run(host));
    }
    synchronized void pointer(String host,float x,float y,boolean click){
        start(host);
        Task task=new Task(click?3:2);task.x=x;task.y=y;
        // Preserve clicks; replace unsent motion with the newest position.
        tasks.removeIf(old->old.command==2);
        if(!tasks.offer(task))status.accept("Kontrol sibuk. Coba lagi.");
    }
    synchronized void text(String host,String text,Result result){
        if(text.getBytes(StandardCharsets.UTF_8).length>65536){result.complete(false);return;}
        start(host);
        if(!running){result.complete(false);return;}
        Task task=new Task(6);task.text=text;task.result=result;
        if(!tasks.offer(task))result.complete(false);
    }
    synchronized void stop(){
        if(running){tasks.removeIf(task->task.command==2);tasks.offerFirst(new Task(4));}
    }
    private void run(String host){
        try {
            ClientIdentity identity=ClientIdentity.load(context);
            remote.openControl(Base64.encodeToString(identity.certificate.getEncoded(),Base64.URL_SAFE|Base64.NO_WRAP));
            SSLSocketFactory factory=CompanionTls.factory(context,identity,host);
            long deadline=System.currentTimeMillis()+12000;
            while(running){
                try {
                    SSLSocket peer=(SSLSocket)factory.createSocket();socket=peer;
                    peer.connect(new InetSocketAddress(host,8745),1500);
                    peer.setTcpNoDelay(true);peer.setSoTimeout(4000);peer.startHandshake();
                    CompanionTls.remember(context,host,peer);android.util.Log.i("RemoteInput","Authenticated input connected");break;
                } catch(IOException error){
                    closeSocket();
                    if(error instanceof SSLHandshakeException || System.currentTimeMillis()>deadline)throw error;
                    Thread.sleep(250);
                }
            }
            if(!running)return;
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            status.accept("Kursor dan teks siap · tanpa transmisi layar");
            while(running){
                Task task=tasks.poll(5,TimeUnit.SECONDS);
                if(!running)break;
                if(task==null)task=new Task(7);
                try {
                    out.writeByte(task.command);
                    if(task.command==2 || task.command==3){out.writeFloat(task.x);out.writeFloat(task.y);}
                    if(task.command==6){byte[] data=task.text.getBytes(StandardCharsets.UTF_8);out.writeInt(data.length);out.write(data);}
                    out.flush();
                    if(task.command==4){running=false;status.accept("Kursor dimatikan.");break;}
                    boolean ok=in.readBoolean();
                    if(task.command==6)android.util.Log.i("RemoteInput","Text action accepted="+ok);
                    if(task.result!=null)task.result.complete(ok);
                    if(task.command==6 && !ok)status.accept("Pilih kolom teks yang bisa diedit di TV, lalu kirim lagi.");
                } catch(Exception error){if(task.result!=null)task.result.complete(false);throw error;}
            }
        } catch(Exception error){android.util.Log.w("RemoteInput","Input connection failed",error);if(running)status.accept("Kontrol belum tersambung. Aktifkan Kursor Remote di Aksesibilitas TV, lalu coba lagi.");}
        finally{
            closeSocket();
            synchronized(this){running=false;Task task;while((task=tasks.poll())!=null)if(task.result!=null)task.result.complete(false);}
        }
    }
    private void closeSocket(){SSLSocket old=socket;socket=null;SocketCloser.close(old);}
    synchronized void shutdown(){shutdown=true;running=false;closeSocket();worker.shutdownNow();}
}
