package id.pribadi.remote;

import android.content.Context;
import android.util.Base64;
import javax.net.ssl.*;
import java.net.Socket;
import java.security.*;
import java.security.cert.*;

final class CompanionTls {
    static SSLSocketFactory factory(Context context,ClientIdentity identity,String host) throws Exception {
            SSLContext tls=SSLContext.getInstance("TLS");
            android.content.SharedPreferences prefs=context.getSharedPreferences("preview",0);
            KeyManager keyManager=new X509ExtendedKeyManager() {
                public String[] getClientAliases(String type,java.security.Principal[] issuers){return new String[]{"phone"};}
                public String chooseClientAlias(String[] types,java.security.Principal[] issuers,Socket socket){return "phone";}
                public String[] getServerAliases(String type,java.security.Principal[] issuers){return null;}
                public String chooseServerAlias(String type,java.security.Principal[] issuers,Socket socket){return null;}
                public X509Certificate[] getCertificateChain(String alias){return new X509Certificate[]{identity.certificate};}
                public PrivateKey getPrivateKey(String alias){return identity.key;}
            };
            // First connection follows explicit consent on TV. Subsequent connections pin its certificate.
            X509TrustManager trust=new X509TrustManager(){
                public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
                public void checkClientTrusted(X509Certificate[] chain,String auth) throws CertificateException {throw new CertificateException();}
                public void checkServerTrusted(X509Certificate[] chain,String auth) throws CertificateException {
                    if(chain.length==0)throw new CertificateException("Sertifikat kosong");
                    String encoded=Base64.encodeToString(chain[0].getEncoded(),Base64.NO_WRAP);
                    String pinned=prefs.getString(host,null);
                    if(pinned!=null && !pinned.equals(encoded))throw new CertificateException("Identitas pendamping berubah");
                }
            };
            tls.init(new KeyManager[]{keyManager},new TrustManager[]{trust},new SecureRandom());
        return tls.getSocketFactory();
    }
    static void remember(Context context,String host,SSLSocket socket) throws Exception {
        X509Certificate server=(X509Certificate)socket.getSession().getPeerCertificates()[0];
        context.getSharedPreferences("preview",0).edit()
            .putString(host,Base64.encodeToString(server.getEncoded(),Base64.NO_WRAP)).apply();
    }
}
