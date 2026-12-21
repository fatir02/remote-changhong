package id.pribadi.tv;

import android.content.Context;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Creates a standard self-signed client certificate using platform crypto APIs. */
final class ClientIdentity {
    final PrivateKey key;
    final X509Certificate certificate;
    private ClientIdentity(PrivateKey key,X509Certificate certificate) {
        this.key=key;this.certificate=certificate;
    }
    static ClientIdentity load(Context context) throws Exception {
        File file=new File(context.getFilesDir(),"identity.p12");
        android.content.SharedPreferences prefs=context.getSharedPreferences("identity",0);
        String password=prefs.getString("password",null);
        if(password==null) {
            byte[] random=new byte[32];new SecureRandom().nextBytes(random);
            password=android.util.Base64.encodeToString(random,android.util.Base64.NO_WRAP);
            if(!prefs.edit().putString("password",password).commit())throw new IOException("Identitas gagal disimpan");
        }
        KeyStore store=KeyStore.getInstance("PKCS12");
        if(file.exists()) {
            try(InputStream in=new FileInputStream(file)){store.load(in,password.toCharArray());}
        } else {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair=generator.generateKeyPair();
            byte[] algorithm=der(48,Wire.join(der(6,new byte[]{42,(byte)134,72,(byte)134,(byte)247,13,1,1,11}),der(5,new byte[0])));
            byte[] name=der(48,der(49,der(48,Wire.join(der(6,new byte[]{85,4,3}),der(12,"Remote Changhong HP".getBytes(StandardCharsets.UTF_8))))));
            SimpleDateFormat format=new SimpleDateFormat("yyMMddHHmmss'Z'",Locale.US);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            byte[] validity=der(48,Wire.join(
                der(23,format.format(new Date(System.currentTimeMillis()-86400000L)).getBytes(StandardCharsets.US_ASCII)),
                der(23,format.format(new Date(System.currentTimeMillis()+315360000000L)).getBytes(StandardCharsets.US_ASCII))));
            byte[] serial=new BigInteger(120,new SecureRandom()).add(BigInteger.ONE).toByteArray();
            byte[] tbs=der(48,Wire.join(der(2,serial),algorithm,name,validity,name,pair.getPublic().getEncoded()));
            Signature signature=Signature.getInstance("SHA256withRSA");
            signature.initSign(pair.getPrivate());signature.update(tbs);
            byte[] encoded=der(48,Wire.join(tbs,algorithm,der(3,Wire.join(new byte[]{0},signature.sign()))));
            X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
            cert.verify(pair.getPublic());
            store.load(null,password.toCharArray());
            store.setKeyEntry("client",pair.getPrivate(),password.toCharArray(),new java.security.cert.Certificate[]{cert});
            File temporary=new File(context.getFilesDir(),"identity.tmp");
            try(OutputStream out=new FileOutputStream(temporary)){store.store(out,password.toCharArray());}
            if(!temporary.renameTo(file))throw new IOException("Identitas gagal disimpan");
        }
        return new ClientIdentity((PrivateKey)store.getKey("client",password.toCharArray()),(X509Certificate)store.getCertificate("client"));
    }
    javax.net.ssl.SSLServerSocket listen(int port,byte[] expected) throws Exception {
        javax.net.ssl.X509TrustManager trust=new javax.net.ssl.X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {throw new CertificateException();}
            public void checkClientTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                if(chain.length==0 || !MessageDigest.isEqual(chain[0].getEncoded(),expected))
                    throw new CertificateException("HP belum diizinkan");
            }
        };
        javax.net.ssl.X509ExtendedKeyManager manager=new javax.net.ssl.X509ExtendedKeyManager() {
            public String[] getClientAliases(String type,java.security.Principal[] issuers){return null;}
            public String chooseClientAlias(String[] types,java.security.Principal[] issuers,java.net.Socket socket){return null;}
            public String[] getServerAliases(String type,java.security.Principal[] issuers){return "RSA".equals(type)?new String[]{"tv"}:null;}
            public String chooseServerAlias(String type,java.security.Principal[] issuers,java.net.Socket socket){return "RSA".equals(type)?"tv":null;}
            public X509Certificate[] getCertificateChain(String alias){return new X509Certificate[]{certificate};}
            public PrivateKey getPrivateKey(String alias){return key;}
        };
        javax.net.ssl.SSLContext tls=javax.net.ssl.SSLContext.getInstance("TLS");
        tls.init(new javax.net.ssl.KeyManager[]{manager},new javax.net.ssl.TrustManager[]{trust},new SecureRandom());
        javax.net.ssl.SSLServerSocket server=(javax.net.ssl.SSLServerSocket)tls.getServerSocketFactory().createServerSocket(port,2);
        server.setNeedClientAuth(true);
        return server;
    }
    private static byte[] der(int tag,byte[] data) {
        byte[] length;
        if(data.length<128)length=new byte[]{(byte)data.length};
        else if(data.length<256)length=new byte[]{(byte)129,(byte)data.length};
        else length=new byte[]{(byte)130,(byte)(data.length>>>8),(byte)data.length};
        return Wire.join(new byte[]{(byte)tag},length,data);
    }
}
