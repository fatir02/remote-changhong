package id.pribadi.remote;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.net.nsd.*;
import java.net.*;
import java.util.*;

public class MainActivity extends Activity implements TvConnection.Listener {
    private final int background=Color.rgb(14,22,29), panel=Color.rgb(28,40,49);
    private final int ink=Color.rgb(239,244,243), muted=Color.rgb(161,181,188), accent=Color.rgb(137,231,192);
    private TextView status;
    private TvConnection connection;
    private ScreenPreview preview;
    private ChannelClient channelClient;
    private boolean channelsLoading;
    private Button channelButton;
    private TextView previewStatus;
    private ImageView previewImage;
    private BitmapHolder currentFrame;
    private float pointerX=.5f,pointerY=.5f,touchX,touchY;
    private long touchTime;
    private static final class BitmapHolder {
        final android.graphics.Bitmap bitmap;
        BitmapHolder(android.graphics.Bitmap bitmap){this.bitmap=bitmap;}
    }
    private android.content.SharedPreferences prefs;
    private NsdManager nsd;
    private NsdManager.DiscoveryListener discovery;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private AlertDialog pairingDialog;
    private LinearLayout controls;
    private boolean resumed;
    private final Runnable repeat=new Runnable() {
        @Override public void run() {
            if(repeatKey>=0) {connection.key(repeatKey);handler.postDelayed(this,120);}
        }
    };
    private int repeatKey=-1;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        prefs=getSharedPreferences("tv",MODE_PRIVATE);
        connection=new TvConnection(this,this);
        channelClient=new ChannelClient(this,connection);
        nsd=(NsdManager)getSystemService(NSD_SERVICE);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22),dp(24),dp(22),dp(26));
        scroll.addView(root);
        TextView title=label("Remote",34,ink);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        root.addView(title);
        TextView name=label("CHANGHONG · AI PONT",12,muted);
        name.setLetterSpacing(.12f);
        root.addView(name);
        LinearLayout connectRow=row(root,12);
        status=label("Belum terhubung",13,muted);
        connectRow.addView(status,new LinearLayout.LayoutParams(0,dp(48),1));
        Button choose=button("Hubungkan",panel,ink);
        choose.setOnClickListener(v -> settings());
        connectRow.addView(choose,new LinearLayout.LayoutParams(dp(115),dp(48)));
        controls=new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        root.addView(controls);
        LinearLayout apps=row(controls,14);
        shortcut(apps,"YouTube","youtube",Color.rgb(70,36,41));
        shortcut(apps,"Netflix","netflix",Color.rgb(62,35,43));
        shortcut(apps,"Spotify","spotify",Color.rgb(26,61,47));
        LinearLayout settings=row(controls,8);
        shortcut(settings,"Wi-Fi TV","wifi",panel);
        shortcut(settings,"Bluetooth TV","bluetooth",panel);
        shortcut(settings,"Setelan TV","settings",panel);
        LinearLayout top=row(controls,18);
        key(top,"Daya",26,false);
        key(top,"Input",178,false);
        key(top,"Hening",164,false);
        LinearLayout up=row(controls,18);
        space(up);
        key(up,"▲",19,true);
        space(up);
        LinearLayout middle=row(controls,6);
        key(middle,"◀",21,true);
        Button ok=key(middle,"OK",23,false);
        ok.setBackground(drawable(accent,24));
        ok.setBackgroundTintList(ColorStateList.valueOf(accent));
        ok.setTextColor(background);
        key(middle,"▶",22,true);
        LinearLayout down=row(controls,6);
        space(down);
        key(down,"▼",20,true);
        space(down);
        LinearLayout navigation=row(controls,14);
        key(navigation,"Kembali",4,false);
        key(navigation,"Beranda",3,false);
        key(navigation,"Aplikasi",284,false);
        LinearLayout volume=row(controls,18);
        key(volume,"Vol −",25,true);
        key(volume,"Vol +",24,true);
        key(volume,"CH −",167,true);
        key(volume,"CH +",166,true);
        LinearLayout channelRow=row(controls,10);
        channelButton=button("Saluran TV",panel,ink);
        channelButton.setOnClickListener(v->channels());
        add(channelRow,channelButton,54);
        LinearLayout tools=row(controls,10);
        Button keyboard=button("Keyboard HP",accent,background);
        keyboard.setOnClickListener(v -> keyboard());
        add(tools,keyboard,54);
        Button more=button("Lainnya",panel,ink);
        more.setOnClickListener(v -> more());
        add(tools,more,54);
        TextView hint=label("Tahan tombol arah atau volume untuk mengulang.",12,muted);
        hint.setPadding(0,dp(18),0,0);
        root.addView(hint);
        addPreview(root);
        setContentView(scroll);
    }
    @Override public void onResume() {
        super.onResume();
        resumed=true;
        String host=prefs.getString("host","");
        if(!host.isEmpty()) connection.connect(host);
        else discover();
    }
    @Override public void onPause() {
        resumed=false;
        handler.removeCallbacks(repeat);
        handler.removeCallbacksAndMessages(null);
        repeatKey=-1;
        stopDiscovery();
        connection.disconnect();
        channelClient.cancel();channelsLoading=false;
        channelButton.setEnabled(true);channelButton.setText("Saluran TV");
        if(preview!=null)preview.stop(false);
        if(pairingDialog!=null) pairingDialog.dismiss();
        super.onPause();
    }
    @Override public void onDestroy() {if(preview!=null)preview.shutdown();channelClient.shutdown();connection.shutdown();super.onDestroy();}
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private TextView label(String value,int size,int color) {
        TextView view=new TextView(this);
        view.setText(value);view.setTextSize(size);view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private GradientDrawable drawable(int color,int radius) {
        GradientDrawable drawable=new GradientDrawable();
        drawable.setColor(color);drawable.setCornerRadius(dp(radius));
        return drawable;
    }
    private Button button(String value,int color,int textColor) {
        Button button=new Button(this);
        button.setText(value);button.setTextSize(13);button.setAllCaps(false);
        button.setTextColor(textColor);button.setTypeface(Typeface.create("sans-serif-medium",0));
        button.setBackground(drawable(color,16));
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setPadding(dp(4),0,dp(4),0);
        button.setMinWidth(0);button.setMinimumWidth(0);
        button.setStateListAnimator(null);
        return button;
    }
    private LinearLayout row(LinearLayout parent,int margin) {
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(margin);
        parent.addView(row,params);
        return row;
    }
    private void add(LinearLayout row,View view,int height) {
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(height),1);
        if(row.getChildCount()>0) params.leftMargin=dp(8);
        row.addView(view,params);
    }
    private void space(LinearLayout row){add(row,new View(this),64);}
    private Button key(LinearLayout row,String name,int key,boolean repeatable) {
        Button button=button(name,panel,ink);
        button.setContentDescription(name);
        button.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            connection.key(key);
        });
        if(repeatable) button.setOnTouchListener((v,event) -> {
            if(event.getAction()==MotionEvent.ACTION_DOWN) {
                repeatKey=key;
                handler.postDelayed(repeat,400);
            }
            if(event.getAction()==MotionEvent.ACTION_UP || event.getAction()==MotionEvent.ACTION_CANCEL) {
                repeatKey=-1;handler.removeCallbacks(repeat);
            }
            return false;
        });
        add(row,button,64);
        return button;
    }
    private void shortcut(LinearLayout row,String name,String target,int color) {
        Button button=button(name,color,ink);
        button.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            connection.launch(target);
        });
        add(row,button,54);
    }
    private EditText input(String hint) {
        EditText edit=new EditText(this);
        edit.setTextColor(ink);
        edit.setHintTextColor(muted);
        edit.setHint(hint);
        edit.setSingleLine(true);
        edit.setPadding(dp(20),dp(16),dp(20),dp(16));
        return edit;
    }
    private void settings() {
        String[] options={"Cari TV di Wi-Fi","Masukkan alamat IP","Pasangkan ulang","Tentang pintasan","Jarak jauh melalui VPN"};
        new AlertDialog.Builder(this).setTitle("Koneksi TV").setItems(options,(dialog,index) -> {
            if(index==0) {stopDiscovery();discover();}
            if(index==1) {
                LinearLayout form=new LinearLayout(this);form.setOrientation(1);
                EditText ip=input("Alamat IP TV");
                ip.setText(prefs.getString("host",""));ip.setInputType(3);
                form.addView(ip);
                EditText remotePort=input("Port remote TV (6466)");
                remotePort.setInputType(2);remotePort.setText(""+prefs.getInt("remotePort",6466));form.addView(remotePort);
                EditText pairPort=input("Port pairing remote (6467)");
                pairPort.setInputType(2);pairPort.setText(""+prefs.getInt("pairPort",6467));form.addView(pairPort);
                TextView hint=label("Port remote berbeda dari port debugging Android. Biasanya gunakan 6466 dan 6467.",13,muted);
                hint.setPadding(dp(20),dp(8),dp(20),dp(8));form.addView(hint);
                AlertDialog edit=new AlertDialog.Builder(this).setTitle("Koneksi remote TV").setView(form)
                    .setPositiveButton("Hubungkan",null).setNegativeButton("Batal",null).create();
                edit.setOnShowListener(d->edit.getButton(-1).setOnClickListener(v->{
                    String host=ip.getText().toString().trim();
                    try {
                        String[] octets=host.split("\\.");
                        if(octets.length!=4)throw new IllegalArgumentException();
                        for(String octet:octets)if(Integer.parseInt(octet)<0 || Integer.parseInt(octet)>255)throw new IllegalArgumentException();
                        int rp=Integer.parseInt(remotePort.getText().toString());
                        int pp=Integer.parseInt(pairPort.getText().toString());
                        if(rp<1||rp>65535||pp<1||pp>65535)throw new IllegalArgumentException();
                        prefs.edit().putString("host",host).putInt("remotePort",rp).putInt("pairPort",pp).apply();
                        edit.dismiss();connection.connect(host);
                    } catch(IllegalArgumentException invalid){ip.setError("Periksa alamat IPv4 dan port 1–65535");}
                }));
                edit.show();
            }
            if(index==2) {
                String host=prefs.getString("host","");
                if(host.isEmpty()) discover();else connection.pairAgain(host);
            }
            if(index==4) remoteNetwork();
            if(index==3) new AlertDialog.Builder(this).setTitle("Pintasan TV")
                .setMessage("Pasang APK Pendamping Remote di TV untuk YouTube, Netflix, Spotify, Wi-Fi, Bluetooth, dan Setelan TV. Gunakan arah dan OK untuk semua menu pengaturan TV. Untuk mengetik, pilih kolom teks di TV terlebih dahulu.")
                .setPositiveButton("Mengerti",null).show();
        }).show();
    }
    private void remoteNetwork() {
        LinearLayout form=new LinearLayout(this);form.setOrientation(1);
        form.setPadding(dp(18),0,dp(18),0);
        TextView instructions=label("Aktifkan Tailscale pada HP dan TV, lalu masuk menggunakan akun yang sama. Masukkan alamat VPN TV. TV perlu tetap terhubung ke internet.",14,muted);
        form.addView(instructions);
        EditText ip=input("Alamat VPN TV");ip.setInputType(3);
        ip.setText(prefs.getString("vpnHost",""));form.addView(ip);
        Button vpn=button("Buka Tailscale",panel,ink);
        vpn.setOnClickListener(v->{
            Intent launch=getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn");
            if(launch==null)launch=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://tailscale.com/download/android"));
            try{startActivity(launch);}catch(RuntimeException unavailable){notice("Pasang Tailscale melalui Play Store.");}
        });
        form.addView(vpn,new LinearLayout.LayoutParams(-1,dp(50)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Kontrol beda jaringan").setView(form)
            .setPositiveButton("Hubungkan",null).setNegativeButton("Tutup",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{
            String host=ip.getText().toString().trim();
            try {
                String[] octets=host.split("\\.");
                if(octets.length!=4)throw new IllegalArgumentException();
                for(String octet:octets)if(Integer.parseInt(octet)<0||Integer.parseInt(octet)>255)throw new IllegalArgumentException();
                prefs.edit().putString("vpnHost",host).putString("host",host).apply();
                dialog.dismiss();connection.connect(host);
            } catch(IllegalArgumentException invalid){ip.setError("Masukkan alamat IPv4 VPN TV");}
        }));
        dialog.show();
    }
    private void keyboard() {
        LinearLayout box=new LinearLayout(this);
        box.setPadding(dp(16),0,dp(16),0);box.setOrientation(1);
        TextView hint=label("Pilih kolom pencarian atau teks di TV, lalu ketik di sini.",14,muted);
        box.addView(hint);
        EditText edit=input("Teks untuk TV");
        edit.setSingleLine(false);
        box.addView(edit);
        LinearLayout actions=row(box,8);
        Button erase=button("Hapus di TV",panel,ink);
        erase.setOnClickListener(v -> connection.key(67));
        add(actions,erase,48);
        Button enter=button("Enter",panel,ink);
        enter.setOnClickListener(v -> connection.key(66));
        add(actions,enter,48);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Keyboard HP").setView(box)
            .setPositiveButton("Kirim",null).setNegativeButton("Tutup",null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(-1).setOnClickListener(v -> {
                connection.text(edit.getText().toString());
                edit.setText("");
            });
            edit.requestFocus();
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        });
        dialog.show();
    }
    private void more() {
        String[] options={"Angka","Putar / jeda","Mundur","Maju","Menu","Panduan saluran"};
        int[] codes={0,85,89,90,82,172};
        new AlertDialog.Builder(this).setTitle("Kontrol lainnya").setItems(options,(d,index)->{
            if(index>0) {connection.key(codes[index]);return;}
            LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(20),0,dp(20),dp(20));
            for(int r=0;r<3;r++){
                LinearLayout row=row(box,8);
                for(int c=0;c<3;c++){int digit=r*3+c+1;key(row,""+digit,7+digit,false);}
            }
            LinearLayout row=row(box,8);
            key(row,"0",7,false);key(row,"Hapus",67,false);key(row,"OK",23,false);
            new AlertDialog.Builder(this).setTitle("Nomor saluran").setView(box).setNegativeButton("Tutup",null).show();
        }).show();
    }
    private void channels() {
        if(channelsLoading)return;
        String host=prefs.getString("host","");
        if(host.isEmpty()){notice("Hubungkan ke TV dahulu.");return;}
        channelsLoading=true;channelButton.setEnabled(false);channelButton.setText("Membaca saluran TV...");
        channelClient.load(host,new ChannelClient.Listener(){
            public void loaded(java.util.ArrayList<ChannelClient.Channel> channels) {
                runOnUiThread(()->{
                    channelsLoading=false;channelButton.setEnabled(true);channelButton.setText("Saluran TV");
                    if(!resumed)return;
                    if(channels.isEmpty()){notice("TV belum memberikan daftar saluran yang dapat ditampilkan.");return;}
                    LinearLayout box=new LinearLayout(MainActivity.this);box.setOrientation(1);box.setPadding(dp(16),0,dp(16),0);
                    EditText search=input("Cari nama saluran");box.addView(search);
                    ListView list=new ListView(MainActivity.this);
                    ArrayAdapter<ChannelClient.Channel> adapter=new ArrayAdapter<>(MainActivity.this,android.R.layout.simple_list_item_1,channels);
                    list.setAdapter(adapter);box.addView(list,new LinearLayout.LayoutParams(-1,dp(330)));
                    AlertDialog dialog=new AlertDialog.Builder(MainActivity.this).setTitle("Saluran TV · "+channels.size())
                        .setView(box).setNegativeButton("Tutup",null).create();
                    list.setOnItemClickListener((parent,view,position,id)->{
                        ChannelClient.Channel channel=adapter.getItem(position);
                        if(channel!=null)connection.tune(channel.id);
                        dialog.dismiss();
                    });
                    search.addTextChangedListener(new android.text.TextWatcher(){
                        public void beforeTextChanged(CharSequence text,int start,int count,int after){}
                        public void onTextChanged(CharSequence text,int start,int before,int count){adapter.getFilter().filter(text);}
                        public void afterTextChanged(android.text.Editable text){}
                    });
                    dialog.show();
                });
            }
            public void failed(String message){runOnUiThread(()->{
                channelsLoading=false;channelButton.setEnabled(true);channelButton.setText("Saluran TV");
                if(resumed)notice(message);
            });}
        });
    }
    private void addPreview(LinearLayout root) {
        TextView heading=label("Layar TV",22,ink);
        heading.setPadding(0,dp(26),0,dp(8));
        root.addView(heading);
        previewStatus=label("Pasang Pendamping Remote di TV untuk melihat layar dan memakai kursor.",13,muted);
        root.addView(previewStatus);
        previewImage=new ImageView(this) {
            @Override public void sendAccessibilityEventUnchecked(android.view.accessibility.AccessibilityEvent event) {
                // A live video frame is decorative for accessibility. Status and controls stay accessible.
            }
        };
        previewImage.setBackground(drawable(panel,16));
        previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams imageParams=new LinearLayout.LayoutParams(-1,dp(185));
        imageParams.topMargin=dp(12);
        root.addView(previewImage,imageParams);
        preview=new ScreenPreview(this,connection,new ScreenPreview.Listener(){
            public void status(String value){runOnUiThread(()->previewStatus.setText(value));}
            public void frame(android.graphics.Bitmap bitmap){
                runOnUiThread(()->{
                    if(!resumed){bitmap.recycle();return;}
                    BitmapHolder old=currentFrame;
                    currentFrame=new BitmapHolder(bitmap);
                    previewImage.setImageBitmap(bitmap);
                    if(old!=null)old.bitmap.recycle();
                });
            }
        });
        previewImage.setOnTouchListener(new View.OnTouchListener(){
            private float startX,startY;
            private long started;
            private boolean valid;
            private float[] position(View view,MotionEvent event) {
                if(currentFrame==null)return null;
                float width=currentFrame.bitmap.getWidth(),height=currentFrame.bitmap.getHeight();
                float scale=Math.min(view.getWidth()/width,view.getHeight()/height);
                float left=(view.getWidth()-width*scale)/2,top=(view.getHeight()-height*scale)/2;
                float x=(event.getX()-left)/(width*scale),y=(event.getY()-top)/(height*scale);
                if(x<0||x>1||y<0||y>1)return null;
                return new float[]{x,y};
            }
            public boolean onTouch(View view,MotionEvent event) {
                float[] point=position(view,event);
                if(event.getAction()==MotionEvent.ACTION_DOWN) {
                    valid=point!=null;
                    if(valid){startX=point[0];startY=point[1];started=System.currentTimeMillis();}
                    view.getParent().requestDisallowInterceptTouchEvent(true);
                }
                if(event.getAction()==MotionEvent.ACTION_UP) {
                    if(valid && point!=null) {
                        pointerX=point[0];pointerY=point[1];
                        float distance=(float)Math.hypot(point[0]-startX,point[1]-startY);
                        if(distance>.025f)preview.swipe(startX,startY,point[0],point[1],(int)(System.currentTimeMillis()-started));
                        else preview.pointer(point[0],point[1],true);
                        view.performClick();
                    }
                    valid=false;
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                }
                if(event.getAction()==MotionEvent.ACTION_CANCEL){valid=false;view.getParent().requestDisallowInterceptTouchEvent(false);}
                return true;
            }
        });
        LinearLayout actions=row(root,8);
        Button start=button("Lihat layar",accent,background);
        start.setOnClickListener(v->{
            String host=prefs.getString("host","");
            if(host.isEmpty()){notice("Hubungkan ke TV dahulu.");return;}
            if(preview.isRunning()){notice("Pratinjau sedang berjalan. Hentikan sebelum memulai lagi.");return;}
            preview.start(host);
        });
        add(actions,start,50);
        Button stop=button("Hentikan",panel,ink);
        stop.setOnClickListener(v->{preview.stop(true);previewStatus.setText("Berbagi layar dihentikan.");});
        add(actions,stop,50);
        LinearLayout pointerActions=row(root,8);
        Button enable=button("Aktifkan kursor TV",panel,ink);
        enable.setOnClickListener(v->connection.launch("pointer"));
        add(pointerActions,enable,50);
        Button click=button("Klik kursor",panel,ink);
        click.setOnClickListener(v->preview.pointer(pointerX,pointerY,true));
        add(pointerActions,click,50);
        TextView pad=label("Touchpad · geser untuk memindahkan kursor",13,muted);
        pad.setGravity(Gravity.CENTER);
        pad.setBackground(drawable(panel,16));
        LinearLayout.LayoutParams padParams=new LinearLayout.LayoutParams(-1,dp(110));
        padParams.topMargin=dp(10);root.addView(pad,padParams);
        pad.setOnTouchListener((view,event)->{
            if(event.getAction()==MotionEvent.ACTION_DOWN){touchX=event.getX();touchY=event.getY();touchTime=System.currentTimeMillis();}
            if(event.getAction()==MotionEvent.ACTION_MOVE){
                float dx=event.getX()-touchX,dy=event.getY()-touchY;
                pointerX=Math.max(0,Math.min(1,pointerX+dx/view.getWidth()));
                pointerY=Math.max(0,Math.min(1,pointerY+dy/view.getWidth()));
                touchX=event.getX();touchY=event.getY();
                preview.pointer(pointerX,pointerY,false);
            }
            if(event.getAction()==MotionEvent.ACTION_UP){
                if(System.currentTimeMillis()-touchTime<180)preview.pointer(pointerX,pointerY,true);
                view.performClick();
            }
            if(event.getAction()==MotionEvent.ACTION_DOWN)view.getParent().requestDisallowInterceptTouchEvent(true);
            if(event.getAction()==MotionEvent.ACTION_UP || event.getAction()==MotionEvent.ACTION_CANCEL)view.getParent().requestDisallowInterceptTouchEvent(false);
            return true;
        });
    }
    private void discover() {
        status("Mencari TV di Wi-Fi…");
        discovery=new NsdManager.DiscoveryListener() {
            public void onDiscoveryStarted(String type){}
            public void onDiscoveryStopped(String type){}
            public void onStartDiscoveryFailed(String type,int code){error("Pencarian gagal. Masukkan IP melalui Hubungkan.");stopDiscovery();}
            public void onStopDiscoveryFailed(String type,int code){}
            public void onServiceLost(NsdServiceInfo info){}
            public void onServiceFound(NsdServiceInfo info) {
                if(!info.getServiceName().toLowerCase(Locale.ROOT).contains("ai-pont")
                    && !info.getServiceName().toLowerCase(Locale.ROOT).contains("ai pont")) return;
                nsd.resolveService(info,new NsdManager.ResolveListener(){
                    public void onResolveFailed(NsdServiceInfo service,int code){error("TV ditemukan. Masukkan IP jika koneksi gagal.");}
                    public void onServiceResolved(NsdServiceInfo service){
                        String address=service.getHost().getHostAddress();
                        runOnUiThread(()->{
                            if(!resumed) return;
                            prefs.edit().putString("host",address).apply();
                            stopDiscovery();connection.connect(address);
                        });
                    }
                });
            }
        };
        try {nsd.discoverServices("_googlecast._tcp.",NsdManager.PROTOCOL_DNS_SD,discovery);}
        catch(RuntimeException error){error("Gunakan alamat IP melalui Hubungkan.");}
        handler.postDelayed(()->{stopDiscovery();},12000);
    }
    private void stopDiscovery(){
        if(discovery!=null){try{nsd.stopServiceDiscovery(discovery);}catch(RuntimeException ignored){}discovery=null;}
    }
    public void status(String text){runOnUiThread(()->status.setText(text));}
    public void ready(){status("● Terhubung · "+prefs.getString("host",""));}
    public void notice(String text){runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());}
    public void error(String text){
        runOnUiThread(()->{
            status.setText(text);
            Toast.makeText(this,text,Toast.LENGTH_LONG).show();
        });
    }
    public void pairing(){
        runOnUiThread(()->{
            if(!resumed)return;
            EditText code=input("6 karakter di layar TV");
            code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(),new android.text.InputFilter.LengthFilter(6)});
            pairingDialog=new AlertDialog.Builder(this).setTitle("Kode dari TV").setView(code)
                .setPositiveButton("Pasangkan",null)
                .setNegativeButton("Batal",(d,w)->connection.disconnect()).create();
            pairingDialog.setOnShowListener(d -> pairingDialog.getButton(-1).setOnClickListener(v -> {
                String value=code.getText().toString().trim();
                if(!value.matches("[0-9A-Fa-f]{6}")){code.setError("Masukkan 6 karakter dari TV");return;}
                connection.finishPair(value);pairingDialog.dismiss();status("Memasangkan…");
            }));
            pairingDialog.setOnCancelListener(d->connection.disconnect());
            pairingDialog.show();
        });
    }
}
