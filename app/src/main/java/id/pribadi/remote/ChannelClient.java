package id.pribadi.remote;

import android.content.Context;
import android.util.Base64;
import javax.net.ssl.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

final class ChannelClient {
    static final class Channel {
        final long id;
        final String number,name;
        Channel(long id,String number,String name){this.id=id;this.number=number;this.name=name;}
        @Override public String toString(){return number.isEmpty()?name:number+" · "+name;}
    }
    interface Listener {void loaded(ArrayList<Channel> channels);void failed(String message);}
    private final Context context;
    private final TvConnection remote;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile SSLSocket socket;
    private volatile boolean closed;
    private volatile int generation;
    ChannelClient(Context context,TvConnection remote){this.context=context;this.remote=remote;}
    void load(String host,Listener listener) {
        closed=false;
        final int session=++generation;
        worker.execute(()->{
            try {
                ClientIdentity identity=ClientIdentity.load(context);
                String cert=Base64.encodeToString(identity.certificate.getEncoded(),Base64.URL_SAFE|Base64.NO_WRAP);
                remote.openChannels(cert);
                SSLSocketFactory factory=CompanionTls.factory(context,identity,host);
                long deadline=System.currentTimeMillis()+90000;
                while(!closed && session==generation && System.currentTimeMillis()<deadline) {
                    try {
                        socket=(SSLSocket)factory.createSocket();
                        socket.connect(new InetSocketAddress(host,8744),1800);
                        socket.setSoTimeout(12000);socket.setTcpNoDelay(true);socket.startHandshake();
                        break;
                    } catch(IOException error) {
                        closeSocket();
                        if(error instanceof SSLHandshakeException)throw error;
                        Thread.sleep(500);
                    }
                }
                if(closed || session!=generation)return;
                if(socket==null || !socket.isConnected())throw new IOException("Pendamping belum siap");
                CompanionTls.remember(context,host,socket);
                DataInputStream in=new DataInputStream(socket.getInputStream());
                int length=in.readInt();
                if(length<0||length>2097152)throw new IOException("Daftar tidak valid");
                byte[] data=new byte[length];in.readFully(data);
                JSONArray values=new JSONArray(new String(data,StandardCharsets.UTF_8));
                ArrayList<Channel> channels=new ArrayList<>();
                for(int index=0;index<values.length();index++) {
                    JSONObject value=values.getJSONObject(index);
                    channels.add(new Channel(value.getLong("id"),value.optString("number",""),value.getString("name")));
                }
                channels.sort((a,b)->{
                    double aNumber=numericOrder(a.number),bNumber=numericOrder(b.number);
                    int comparison=Double.compare(aNumber,bNumber);
                    return comparison!=0?comparison:a.toString().compareToIgnoreCase(b.toString());
                });
                if(!closed && session==generation)listener.loaded(channels);
            } catch(Exception error) {
                if(!closed && session==generation)listener.failed("Daftar saluran belum bisa dibaca. Pastikan Pendamping Remote terbaru dan izinkan daftar TV pada TV.");
            } finally {closeSocket();}
        });
    }
    private static double numericOrder(String number) {
        try {
            double value=Double.parseDouble(number);
            return Double.isFinite(value)?value:Double.POSITIVE_INFINITY;
        } catch(NumberFormatException invalid) {return Double.POSITIVE_INFINITY;}
    }
    private void closeSocket(){
        SSLSocket old=socket;socket=null;
        if(old!=null)try{old.close();}catch(IOException ignored){}
    }
    void cancel(){generation++;closed=true;closeSocket();}
    void shutdown(){cancel();worker.shutdownNow();}
}
