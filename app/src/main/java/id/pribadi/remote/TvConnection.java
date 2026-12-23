package id.pribadi.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import javax.net.ssl.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Each installation owns a private client identity in app-internal storage. */
final class TvConnection {
    interface Listener {
        void status(String text);
        void pairing();
        void ready();
        void error(String text);
        void notice(String text);
    }
    private final Context context;
    private final Listener listener;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService writer=Executors.newSingleThreadExecutor();
    private volatile SSLSocket socket;
    private volatile SSLSocket pairingSocket;
    private volatile boolean closed=true;
    private volatile boolean ready;
    private volatile int imeCounter, fieldCounter;
    private volatile boolean hasImeCounter,hasFieldCounter;
    private volatile int generation;
    private String lastShortcut;
    private final ArrayDeque<PendingCommand> pending=new ArrayDeque<>();
    private final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor();
    private volatile long lastReceived;
    private static final class PendingCommand {
        final byte[] data;
        final long expires;
        PendingCommand(byte[] data) {this.data=data;expires=System.currentTimeMillis()+2500;}
    }
    private String host;
    private int features=615;
    private X509Certificate clientCert;
    private byte[] pendingServerCert;

    TvConnection(Context context, Listener listener) {
        this.context=context;
        this.listener=listener;
        prefs=context.getSharedPreferences("tv",Context.MODE_PRIVATE);
        watchdog.scheduleAtFixedRate(() -> {
            if(ready && System.currentTimeMillis()-lastReceived>45000) closeSocket(socket);
        },10,10,TimeUnit.SECONDS);
    }
    void connect(String address) {
        disconnect();
        closed=false;
        host=address;
        int session=generation;
        worker.execute(() -> {
            int attempt=0;
            while(!closed && session==generation) {
                try {
                    listener.status(attempt==0 ? "Menghubungkan ke TV..." : "Menyambung ulang...");
                    socket=open(prefs.getInt("remotePort",6466),false);
                    readRemote(session);
                    return;
                } catch(Exception error) {
                    if(closed || session!=generation) return;
                    closeSocket(socket);
                    ready=false;
                    android.util.Log.w("ChanghongConnection","Remote connection interrupted",error);
                    if(prefs.getString("server:"+host,null)==null) {
                        startPairing();
                        return;
                    }
                    if(++attempt>=10) {
                        listener.error("TV belum terjangkau. Ketuk Hubungkan untuk mencoba lagi.");
                        return;
                    }
                    try {Thread.sleep(Math.min(3000L,750L*attempt));}
                    catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
                }
            }
        });
    }
    void pairAgain(String address) {
        disconnect();
        closed=false;
        host=address;
        worker.execute(this::startPairing);
    }
    private SSLSocket open(int port,boolean pairing) throws Exception {
        final String targetHost=host;
        ClientIdentity identity=ClientIdentity.load(context);
        clientCert=identity.certificate;
        PrivateKey key=identity.key;
        X509ExtendedKeyManager manager=new X509ExtendedKeyManager() {
            public String[] getClientAliases(String type,java.security.Principal[] issuers){return new String[]{"remote"};}
            public String chooseClientAlias(String[] types,java.security.Principal[] issuers,java.net.Socket s){return "remote";}
            public String[] getServerAliases(String type,java.security.Principal[] issuers){return null;}
            public String chooseServerAlias(String type,java.security.Principal[] issuers,java.net.Socket s){return null;}
            public X509Certificate[] getCertificateChain(String alias){return new X509Certificate[]{clientCert};}
            public PrivateKey getPrivateKey(String alias){return key;}
        };
        X509TrustManager trust=new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] certs,String auth){}
            public void checkServerTrusted(X509Certificate[] certs,String auth) throws java.security.cert.CertificateException {
                if(certs.length==0) throw new java.security.cert.CertificateException("Sertifikat kosong");
                byte[] encoded=certs[0].getEncoded();
                if(pairing) { pendingServerCert=encoded; return; }
                String pin=prefs.getString("server:"+targetHost,null);
                if(pin==null) {
                    for(Map.Entry<String,?> entry:prefs.getAll().entrySet()) {
                        if(entry.getKey().startsWith("server:") && entry.getValue() instanceof String) {
                            byte[] known=Base64.decode((String)entry.getValue(),Base64.NO_WRAP);
                            if(MessageDigest.isEqual(known,encoded)) {
                                prefs.edit().putString("server:"+targetHost,(String)entry.getValue()).apply();
                                return;
                            }
                        }
                    }
                }
                if(pin==null || !MessageDigest.isEqual(Base64.decode(pin,Base64.NO_WRAP),encoded))
                    throw new java.security.cert.CertificateException("TV perlu dipasangkan");
            }
        };
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(new KeyManager[]{manager},new TrustManager[]{trust},new SecureRandom());
        SSLSocket result=(SSLSocket)tls.getSocketFactory().createSocket();
        if(pairing) pairingSocket=result; else socket=result;
        result.connect(new InetSocketAddress(targetHost,port),6000);
        result.setTcpNoDelay(true);
        result.setSoTimeout(15000);
        result.startHandshake();
        if(!pairing) result.setSoTimeout(0);
        lastReceived=System.currentTimeMillis();
        return result;
    }
    private synchronized void send(SSLSocket target,byte[] message) throws IOException {
        if(target==null || target.isClosed()) throw new IOException("TV terputus");
        OutputStream out=target.getOutputStream();
        out.write(Wire.var(message.length));
        out.write(message);
        out.flush();
    }
    private Map<Integer,Object> receive(SSLSocket source) throws IOException {
        InputStream in=source.getInputStream();
        long size=Wire.readVar(in);
        if(size<0 || size>1048576) throw new IOException("Pesan terlalu besar");
        byte[] packet=in.readNBytes((int)size);
        if(packet.length!=size) throw new EOFException();
        return Wire.parse(packet);
    }
    private byte[] pairingMessage(int field,byte[] message) {
        return Wire.join(Wire.number(1,2),Wire.number(2,200),Wire.bytes(field,message));
    }
    private void expectPair(int field) throws IOException {
        Map<Integer,Object> response=receive(pairingSocket);
        if(Wire.integer(response,2)!=200 || !response.containsKey(field))
            throw new IOException("Pairing ditolak TV");
    }
    private void startPairing() {
        try {
            listener.status("Meminta kode pairing...");
            pairingSocket=open(prefs.getInt("pairPort",6467),true);
            send(pairingSocket,pairingMessage(10,Wire.join(Wire.text(1,"atvremote"),Wire.text(2,"Remote Changhong HP"))));
            expectPair(11);
            byte[] encoding=Wire.join(Wire.number(1,3),Wire.number(2,6));
            send(pairingSocket,pairingMessage(20,Wire.join(Wire.bytes(1,encoding),Wire.number(3,1))));
            expectPair(20);
            send(pairingSocket,pairingMessage(30,Wire.join(Wire.bytes(1,encoding),Wire.number(2,1))));
            expectPair(31);
            pairingSocket.setSoTimeout(120000);
            listener.pairing();
        } catch(Exception error) {
            closeSocket(pairingSocket);
            if(!closed) {
                android.util.Log.e("ChanghongPair", "Pairing connection failed", error);
                listener.error("Pairing gagal. "+error.getClass().getSimpleName());
            }
        }
    }
    private byte[] unsigned(BigInteger number) {
        byte[] bytes=number.toByteArray();
        return bytes[0]==0 ? Arrays.copyOfRange(bytes,1,bytes.length):bytes;
    }
    void finishPair(String code) {
        worker.execute(() -> {
            try {
                if(!code.matches("[0-9A-Fa-f]{6}")) throw new IOException("Kode harus 6 karakter");
                X509Certificate server=(X509Certificate)pairingSocket.getSession().getPeerCertificates()[0];
                RSAPublicKey client=(RSAPublicKey)clientCert.getPublicKey();
                RSAPublicKey tv=(RSAPublicKey)server.getPublicKey();
                MessageDigest hash=MessageDigest.getInstance("SHA-256");
                hash.update(unsigned(client.getModulus()));
                hash.update(unsigned(client.getPublicExponent()));
                hash.update(unsigned(tv.getModulus()));
                hash.update(unsigned(tv.getPublicExponent()));
                hash.update(new byte[]{(byte)Integer.parseInt(code.substring(2,4),16),(byte)Integer.parseInt(code.substring(4,6),16)});
                byte[] secret=hash.digest();
                if((secret[0]&255)!=Integer.parseInt(code.substring(0,2),16))
                    throw new IOException("Kode tidak cocok. Pasangkan ulang.");
                send(pairingSocket,pairingMessage(40,Wire.bytes(1,secret)));
                expectPair(41);
                prefs.edit().putString("server:"+host,Base64.encodeToString(pendingServerCert,Base64.NO_WRAP)).apply();
                closeSocket(pairingSocket);
                connect(host);
            } catch(Exception error) {
                closeSocket(pairingSocket);
                if(!closed) listener.error(error.getMessage()==null ? "Pairing gagal":error.getMessage());
            }
        });
    }
    private void readRemote(int session) throws Exception {
        imeCounter=0;fieldCounter=0;hasImeCounter=false;hasFieldCounter=false;
        while(!closed && session==generation) {
            Map<Integer,Object> msg=receive(socket);
            lastReceived=System.currentTimeMillis();
            if(msg.containsKey(1)) {
                features=Wire.integer(Wire.child(msg,1),1)&615;
                byte[] device=Wire.join(Wire.number(3,1),Wire.text(4,"1"),Wire.text(5,"id.pribadi.remote"),Wire.text(6,"0.1"));
                send(socket,Wire.bytes(1,Wire.join(Wire.number(1,features),Wire.bytes(2,device))));
            }
            if(msg.containsKey(2)) send(socket,Wire.bytes(2,Wire.number(1,features)));
            if(msg.containsKey(8)) send(socket,Wire.bytes(9,Wire.number(1,Wire.integer(Wire.child(msg,8),1))));
            if(msg.containsKey(40) && !ready) {
                ready=true;
                listener.ready();
                flushPending();
            }
            if(msg.containsKey(20)) {
                Map<Integer,Object> ime=Wire.child(msg,20);
                imeCounter=Wire.integer(Wire.child(ime,1),1);
                fieldCounter=Wire.integer(Wire.child(ime,2),1);
                hasImeCounter=imeCounter!=0;hasFieldCounter=fieldCounter!=0;
            }
            if(msg.containsKey(22)) {
                Map<Integer,Object> show=Wire.child(msg,22);
                if(show.containsKey(2)){fieldCounter=Wire.integer(Wire.child(show,2),1);hasFieldCounter=true;}
            }
            if(msg.containsKey(21)) {
                Map<Integer,Object> ime=Wire.child(msg,21);
                if(!hasImeCounter)imeCounter=Wire.integer(ime,1);
                if(!hasFieldCounter)fieldCounter=Wire.integer(ime,2);
            }
            if(msg.containsKey(3)) {
                if("wifi".equals(lastShortcut) || "bluetooth".equals(lastShortcut)) {
                    key(176);
                    listener.notice("Setelan TV dibuka. Pilih jaringan atau aksesori. Pintasan langsung membutuhkan Pendamping Remote.");
                } else {
                    listener.notice("Pintasan belum tersedia. Pasang Pendamping Remote di TV. Tombol arah dan volume tetap dapat digunakan.");
                }
                lastShortcut=null;
            }
        }
    }
    private void command(byte[] data) {
        if(closed) {listener.notice("Buka koneksi TV melalui Hubungkan.");return;}
        if(!ready) {
            synchronized(pending) {
                if(pending.size()<12) pending.addLast(new PendingCommand(data));
            }
            listener.notice("Sedang menyambung ulang ke TV...");
            return;
        }
        int session=generation;
        SSLSocket target=socket;
        writer.execute(() -> {
            if(session!=generation || !ready) return;
            try {send(target,data);}
            catch(Exception error) {
                ready=false;
                closeSocket(target);
                listener.status("Menyambung ulang...");
            }
        });
    }
    private void flushPending() {
        ArrayList<PendingCommand> commands=new ArrayList<>();
        synchronized(pending) {
            while(!pending.isEmpty()) commands.add(pending.removeFirst());
        }
        for(PendingCommand command:commands) {
            if(command.expires>=System.currentTimeMillis()) command(command.data);
        }
    }
    void key(int key) { command(Wire.bytes(10,Wire.join(Wire.number(1,key),Wire.number(2,3)))); }
    void launch(String target) {
        lastShortcut=target;
        command(Wire.bytes(90,Wire.text(1,"changhongremote://open?target="+target)));
    }
    void openChannels(String certificate) {
        command(Wire.bytes(90,Wire.text(1,"changhongremote://open?target=channels&client="+android.net.Uri.encode(certificate))));
    }
    void tune(long channel) {
        command(Wire.bytes(90,Wire.text(1,"changhongremote://open?target=tune&id="+channel)));
    }
    void openControl(String certificate) {
        command(Wire.bytes(90,Wire.text(1,"changhongremote://open?target=control&client="+android.net.Uri.encode(certificate))));
    }
    void openPreview(String certificate) {
        command(Wire.bytes(90,Wire.text(1,"changhongremote://open?target=preview&client="+android.net.Uri.encode(certificate))));
    }
    boolean text(String text) {
        if(text.isEmpty())return false;
        if(!ready) {
            listener.notice("Teks belum dikirim. Tunggu koneksi TV tersambung.");
            return false;
        }
        if((features&4)==0 || !hasFieldCounter) {
            listener.notice("Pilih kolom teks di TV terlebih dahulu, lalu tekan Kirim lagi.");
            return false;
        }
        android.util.Log.i("RemoteKeyboard","Sending to field "+fieldCounter+" with IME "+imeCounter);
        byte[] value=Wire.join(Wire.number(1,text.length()),Wire.number(2,text.length()),Wire.text(3,text));
        command(Wire.bytes(21,Wire.join(Wire.number(1,imeCounter),Wire.number(2,fieldCounter),
            Wire.bytes(3,Wire.join(Wire.number(1,1),Wire.bytes(2,value))))));
        return true;
    }
    void disconnect() {
        generation++;
        closed=true;
        ready=false;
        synchronized(pending) {pending.clear();}
        closeSocket(socket);
        closeSocket(pairingSocket);
    }
    void shutdown() {disconnect();worker.shutdownNow();writer.shutdownNow();watchdog.shutdownNow();}
    private static void closeSocket(SSLSocket socket) {
        SocketCloser.close(socket);
    }
}
