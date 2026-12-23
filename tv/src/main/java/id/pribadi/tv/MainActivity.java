package id.pribadi.tv;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.provider.Settings;
import android.widget.TextView;
import android.net.Uri;

public class MainActivity extends Activity {
    private String clientCertificate;
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if((request==42 || request==43) && results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)handleIntent();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=41)return;
        if(result!=RESULT_OK || data==null) {
            ((TextView)((android.view.ViewGroup)findViewById(android.R.id.content)).getChildAt(0)).setText("Berbagi layar dibatalkan. Remote tetap dapat digunakan.");
            return;
        }
        Intent service=new Intent(this,PreviewService.class);
        service.putExtra("consent",data);
        service.putExtra("client",clientCertificate);
        startForegroundService(service);
        finish();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        handleIntent();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent();
    }
    private void handleIntent() {
        TextView text = new TextView(this);
        text.setTextSize(25);
        text.setPadding(60,60,60,60);
        setContentView(text);
        Uri uri = getIntent().getData();
        if (uri == null) {
            text.setText("Pendamping Remote siap.\nGunakan aplikasi Remote Changhong di HP.");
            return;
        }
        String target = uri.getQueryParameter("target");
        Intent intent;
        switch (target == null ? "" : target) {
            case "channels":
                if(checkSelfPermission("android.permission.READ_TV_LISTINGS")!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    text.setText("Izinkan daftar saluran TV untuk menampilkan saluran di HP.");
                    requestPermissions(new String[]{"android.permission.READ_TV_LISTINGS"},43);return;
                }
                String channelClient=uri.getQueryParameter("client");
                if(channelClient==null || channelClient.length()>8192){text.setText("Identitas HP tidak valid.");return;}
                startForegroundService(new Intent(this,ChannelService.class).putExtra("client",channelClient));
                finish();return;
            case "tune":
                String channelId=uri.getQueryParameter("id");
                if(channelId==null || !channelId.matches("[0-9]{1,18}")){text.setText("Saluran tidak valid.");return;}
                intent=new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(android.media.tv.TvContract.buildChannelUri(Long.parseLong(channelId))
                    .buildUpon().appendQueryParameter("source","TvSearch").build(),"vnd.android.cursor.item/program");
                break;
            case "preview":
                clientCertificate=uri.getQueryParameter("client");
                if(clientCertificate==null || clientCertificate.length()>8192) {
                    text.setText("Identitas HP tidak valid.");return;
                }
                new android.app.AlertDialog.Builder(this)
                    .setTitle("Tampilkan layar di HP?")
                    .setMessage("Layar TV dibagikan ke HP yang meminta koneksi. Hentikan dari notifikasi Pendamping Remote atau tombol Hentikan di HP.")
                    .setPositiveButton("Lanjut",(d,w)->{
                        try {
                            android.media.projection.MediaProjectionManager manager=(android.media.projection.MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
                            startActivityForResult(manager.createScreenCaptureIntent(),41);
                        } catch(RuntimeException error) {text.setText("Berbagi layar tidak tersedia pada TV ini.");}
                    }).setNegativeButton("Batal",(d,w)->finish()).show();
                return;
            case "control":
                String controller=uri.getQueryParameter("client");
                if(controller==null || controller.length()>8192){text.setText("Identitas HP tidak valid.");return;}
                if(PointerService.connectControl(controller)){finish();return;}
                android.widget.Toast.makeText(this,"Aktifkan Kursor Remote di Aksesibilitas, lalu coba lagi dari HP.",android.widget.Toast.LENGTH_LONG).show();
                intent=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);break;
            case "pointer":
                intent=new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);break;
            case "wifi": intent = new Intent(Settings.ACTION_WIFI_SETTINGS); break;
            case "bluetooth":
                if(android.os.Build.VERSION.SDK_INT>=31 && checkSelfPermission("android.permission.BLUETOOTH_CONNECT")!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    text.setText("Izinkan perangkat di sekitar untuk membuka Bluetooth TV.");
                    requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"},42);return;
                }
                intent = new Intent("com.google.android.intent.action.CONNECT_INPUT"); break;
            case "settings": intent = new Intent(Settings.ACTION_SETTINGS); break;
            case "youtube": intent = app("com.google.android.youtube.tv"); break;
            case "netflix": intent = app("com.netflix.ninja"); break;
            case "spotify": intent = app("com.spotify.tv.android"); break;
            default: text.setText("Pintasan tidak dikenal."); return;
        }
        if (intent == null) {
            text.setText("Aplikasi belum terpasang di TV.");
            return;
        }
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            finish();
        } catch (RuntimeException error) {
            android.util.Log.e("RemoteShortcut","Cannot open "+target,error);
            text.setText("Menu ini belum tersedia di TV. Buka melalui Setelan TV.");
        }
    }
    private Intent app(String name) {
        Intent intent = getPackageManager().getLeanbackLaunchIntentForPackage(name);
        return intent != null ? intent : getPackageManager().getLaunchIntentForPackage(name);
    }
}
