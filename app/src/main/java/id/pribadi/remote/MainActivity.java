package id.pribadi.remote;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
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
    private View statusDot;
    private View previewSection;
    private TextView previewPlaceholder;
    private boolean previewRequested;
    private ScrollView contentScroll;
    private TvConnection connection;
    private ScreenPreview preview;
    private ControlClient inputControl;
    private EditText voiceTarget;
    private ChannelClient channelClient;
    private boolean channelsLoading;
    private Button channelButton;
    private TextView previewStatus;
    private ImageView previewImage;
    private BitmapHolder currentFrame;
    private final Object frameLock=new Object();
    private android.graphics.Bitmap pendingFrame;
    private boolean framePosted;
    private float pointerX=.5f,pointerY=.5f,touchX,touchY;
    private long touchTime;
    private float touchDistance;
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
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(background);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        prefs=getSharedPreferences("tv",MODE_PRIVATE);
        connection=new TvConnection(this,this);
        channelClient=new ChannelClient(this,connection);
        nsd=(NsdManager)getSystemService(NSD_SERVICE);
        int side=dp(20)+Math.max(0,(getResources().getDisplayMetrics().widthPixels-dp(600))/2);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(Build.VERSION.SDK_INT>=30) {
                android.graphics.Insets bars=insets.getInsets(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            } else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header=new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(side,dp(8),side,dp(12));
        LinearLayout titleGroup=new LinearLayout(this);
        titleGroup.setOrientation(LinearLayout.VERTICAL);
        TextView title=label("Remote TV",24,ink);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        titleGroup.addView(title);
        titleGroup.addView(label("Changhong · AI PONT",13,muted));
        header.addView(titleGroup,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton screen=iconButton("Layar TV dan kursor",R.drawable.ic_cast,panel,ink);
        screen.setOnClickListener(v->contentScroll.smoothScrollTo(0,previewSection.getTop()));
        LinearLayout.LayoutParams screenParams=new LinearLayout.LayoutParams(dp(48),dp(48));
        screenParams.rightMargin=dp(8);
        header.addView(screen,screenParams);
        ImageButton more=iconButton("Kontrol lainnya",R.drawable.ic_more,panel,ink);
        more.setOnClickListener(v->more());
        header.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(header);
        contentScroll=new ScrollView(this);
        contentScroll.setFillViewport(false);
        contentScroll.setClipToPadding(false);
        contentScroll.setVerticalScrollBarEnabled(false);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(side,0,side,dp(24));
        contentScroll.addView(body);
        root.addView(contentScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout connectionRow=row(body,0);
        connectionRow.setGravity(Gravity.CENTER_VERTICAL);
        connectionRow.setPadding(dp(14),dp(10),dp(10),dp(10));
        connectionRow.setBackground(drawable(panel,16));
        statusDot=new View(this);
        statusDot.setBackground(drawable(muted,6));
        LinearLayout.LayoutParams dotParams=new LinearLayout.LayoutParams(dp(8),dp(8));
        dotParams.rightMargin=dp(10);
        connectionRow.addView(statusDot,dotParams);
        status=label("Belum terhubung",13,muted);
        status.setMaxLines(3);
        connectionRow.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        Button choose=button("Sambung",Color.rgb(43,65,69),ink);
        choose.setOnClickListener(v->settings());
        LinearLayout.LayoutParams chooseParams=new LinearLayout.LayoutParams(dp(110),dp(48));
        chooseParams.leftMargin=dp(10);
        connectionRow.addView(choose,chooseParams);
        controls=new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        body.addView(controls);
        LinearLayout apps=row(controls,16);
        shortcut(apps,"YouTube","youtube",Color.rgb(63,34,40));
        shortcut(apps,"Netflix","netflix",Color.rgb(60,32,39));
        shortcut(apps,"Spotify","spotify",Color.rgb(26,54,43));
        LinearLayout settings=row(controls,8);
        shortcutIcon(settings,"Wi-Fi",R.drawable.ic_wifi,"wifi");
        shortcutIcon(settings,"Bluetooth",R.drawable.ic_bluetooth,"bluetooth");
        shortcutIcon(settings,"Setelan TV",R.drawable.ic_settings,"settings");
        LinearLayout power=row(controls,18);
        iconKey(power,"Daya",R.drawable.ic_power,26,false);
        iconKey(power,"Input",R.drawable.ic_input,178,false);
        iconKey(power,"Hening",R.drawable.ic_mute,164,false);
        addDpad(controls);
        LinearLayout navigation=row(controls,12);
        iconKey(navigation,"Kembali",R.drawable.ic_back,4,false);
        iconKey(navigation,"Beranda",R.drawable.ic_home,3,false);
        iconKey(navigation,"Aplikasi",R.drawable.ic_apps,284,false);
        LinearLayout adjustments=row(controls,16);
        addAdjustment(adjustments,"Volume",25,24);
        addAdjustment(adjustments,"Channel",167,166);
        addPreview(body);
        LinearLayout footer=new LinearLayout(this);
        footer.setPadding(side,dp(10),side,dp(10));
        footer.setBackgroundColor(Color.rgb(19,32,39));
        Button keyboard=button("Keyboard",accent,background);
        keyboard.setContentDescription("Keyboard HP");
        addLeadingIcon(keyboard,R.drawable.ic_keyboard,background);
        keyboard.setOnClickListener(v->keyboard());
        add(footer,keyboard,56);
        channelButton=button("Saluran TV",panel,ink);
        addLeadingIcon(channelButton,R.drawable.ic_channels,ink);
        channelButton.setOnClickListener(v->channels());
        add(footer,channelButton,56);
        root.addView(footer);
        setContentView(root);
        root.requestApplyInsets();
    }
    private void addDpad(LinearLayout parent) {
        FrameLayout pad=new FrameLayout(this);
        pad.setBackground(drawable(Color.rgb(27,43,51),120));
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(dp(224),dp(224));
        layout.gravity=Gravity.CENTER_HORIZONTAL;
        layout.topMargin=dp(12);
        parent.addView(pad,layout);
        dpadKey(pad,"Atas",R.drawable.ic_up,19,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        dpadKey(pad,"Bawah",R.drawable.ic_down,20,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dpadKey(pad,"Kiri",R.drawable.ic_left,21,Gravity.LEFT|Gravity.CENTER_VERTICAL);
        dpadKey(pad,"Kanan",R.drawable.ic_right,22,Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        Button ok=button("OK",accent,background);
        ok.setTextSize(19);
        ok.setContentDescription("Pilih atau OK");
        ok.setBackground(ripple(accent,40));
        bindKey(ok,23,false);
        FrameLayout.LayoutParams center=new FrameLayout.LayoutParams(dp(80),dp(80),Gravity.CENTER);
        pad.addView(ok,center);
    }
    private void dpadKey(FrameLayout parent,String name,int resource,int key,int gravity) {
        ImageButton button=iconButton(name,resource,Color.TRANSPARENT,ink);
        bindKey(button,key,true);
        FrameLayout.LayoutParams layout=new FrameLayout.LayoutParams(dp(56),dp(56),gravity);
        layout.setMargins(dp(4),dp(4),dp(4),dp(4));
        parent.addView(button,layout);
    }
    private void addAdjustment(LinearLayout parent,String title,int minus,int plus) {
        LinearLayout group=new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams groupParams=new LinearLayout.LayoutParams(0,-2,1);
        if(parent.getChildCount()>0)groupParams.leftMargin=dp(12);
        parent.addView(group,groupParams);
        TextView label=label(title,12,muted);
        label.setPadding(dp(4),0,0,dp(6));
        group.addView(label);
        LinearLayout buttons=new LinearLayout(this);
        group.addView(buttons);
        ImageButton down=iconButton(title+" turun",R.drawable.ic_remove,panel,ink);
        bindKey(down,minus,true);add(buttons,down,52);
        ImageButton up=iconButton(title+" naik",R.drawable.ic_add,panel,ink);
        bindKey(up,plus,true);add(buttons,up,52);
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
        synchronized(frameLock){if(pendingFrame!=null)pendingFrame.recycle();pendingFrame=null;framePosted=false;}
        repeatKey=-1;
        stopDiscovery();
        connection.disconnect();
        channelClient.cancel();channelsLoading=false;
        channelButton.setEnabled(true);channelButton.setText("Saluran TV");
        previewRequested=false;
        if(preview!=null)preview.stop(false);
        if(pairingDialog!=null) pairingDialog.dismiss();
        super.onPause();
    }
    @Override public void onDestroy() {if(preview!=null)preview.shutdown();if(inputControl!=null)inputControl.shutdown();channelClient.shutdown();connection.shutdown();super.onDestroy();}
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
    private Drawable ripple(int color,int radius) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(40,145,229,191)),
            drawable(color,radius),drawable(Color.WHITE,radius));
    }
    private Drawable icon(int resource,int color,int size) {
        Drawable image=getDrawable(resource).mutate();
        image.setTint(color);
        image.setBounds(0,0,dp(size),dp(size));
        return image;
    }
    private Button button(String value,int color,int textColor) {
        Button button=new Button(this);
        button.setText(value);button.setTextSize(14);button.setAllCaps(false);
        button.setTextColor(textColor);
        button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        button.setBackgroundTintList(null);
        button.setBackground(ripple(color,16));
        button.setPadding(dp(10),dp(4),dp(10),dp(4));
        button.setMinWidth(0);button.setMinimumWidth(0);
        button.setMinHeight(dp(48));button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null);
        button.setMaxLines(2);
        return button;
    }
    private ImageButton iconButton(String name,int resource,int color,int textColor) {
        ImageButton button=new ImageButton(this);
        button.setContentDescription(name);
        button.setTooltipText(name);
        button.setImageDrawable(icon(resource,textColor,24));
        button.setBackground(ripple(color,16));
        button.setPadding(dp(12),dp(12),dp(12),dp(12));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return button;
    }
    private void addLeadingIcon(Button button,int resource,int color) {
        button.setCompoundDrawables(icon(resource,color,20),null,null,null);
        button.setCompoundDrawablePadding(dp(8));
    }
    private void iconKey(LinearLayout row,String name,int resource,int key,boolean repeatable) {
        Button button=button(name,panel,ink);
        button.setTextSize(12);
        button.setCompoundDrawables(null,icon(resource,ink,22),null,null);
        button.setCompoundDrawablePadding(dp(3));
        button.setContentDescription(name);
        bindKey(button,key,repeatable);
        add(row,button,60);
    }
    private void shortcutIcon(LinearLayout row,String name,int resource,String target) {
        Button button=button(name,panel,ink);
        button.setTextSize(11);
        button.setCompoundDrawables(null,icon(resource,muted,20),null,null);
        button.setCompoundDrawablePadding(dp(3));
        button.setOnClickListener(v->connection.launch(target));
        add(row,button,60);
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
    private void bindKey(View button,int key,boolean repeatable) {
        button.setOnClickListener(v->{
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            connection.key(key);
        });
        if(repeatable)button.setOnTouchListener((v,event)->{
            if(event.getAction()==MotionEvent.ACTION_DOWN) {
                repeatKey=key;handler.postDelayed(repeat,400);
            }
            if(event.getAction()==MotionEvent.ACTION_UP || event.getAction()==MotionEvent.ACTION_CANCEL) {
                repeatKey=-1;handler.removeCallbacks(repeat);
            }
            return false;
        });
    }
    private Button key(LinearLayout row,String name,int key,boolean repeatable) {
        Button button=button(name,panel,ink);
        button.setContentDescription(name);
        bindKey(button,key,repeatable);
        add(row,button,60);
        return button;
    }
    private void shortcut(LinearLayout row,String name,String target,int color) {
        Button button=button(name,color,ink);
        button.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            connection.launch(target);
        });
        add(row,button,52);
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
    private void voice(EditText target) {
        voiceTarget=target;
        Intent speech=new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,"id-ID");
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,"Ucapkan teks untuk TV");
        try{startActivityForResult(speech,81);}
        catch(android.content.ActivityNotFoundException unavailable){voiceTarget=null;notice("Pengenalan suara belum tersedia di HP ini.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=81)return;
        if(result==RESULT_OK && data!=null && voiceTarget!=null){
            ArrayList<String> words=data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if(words!=null && !words.isEmpty()){voiceTarget.setText(words.get(0));voiceTarget.setSelection(voiceTarget.length());}
        }
        voiceTarget=null;
    }
    private void keyboard() {
        LinearLayout box=new LinearLayout(this);
        box.setPadding(dp(16),0,dp(16),0);box.setOrientation(1);
        TextView hint=label("Pilih kolom pencarian atau teks di TV, lalu ketik di sini.",14,muted);
        box.addView(hint);
        EditText edit=input("Teks untuk TV");
        edit.setSingleLine(false);
        box.addView(edit);
        Button speak=button("Bicara jadi teks",panel,ink);
        speak.setOnClickListener(v->voice(edit));box.addView(speak);
        TextView voiceHint=label("Suara diproses oleh layanan pengenalan suara HP. Periksa hasil sebelum Kirim.",12,muted);
        box.addView(voiceHint);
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
                String value=edit.getText().toString();
                if(value.isEmpty())return;
                dialog.getButton(-1).setEnabled(false);
                inputControl.text(prefs.getString("host",""),value,ok->runOnUiThread(()->{
                    dialog.getButton(-1).setEnabled(true);
                    if(ok){if(edit.getText().toString().equals(value))edit.setText("");notice("Teks diterapkan di TV.");}
                    else notice("Teks belum diterapkan. Pilih kolom teks di TV dan coba lagi; tulisan di HP tetap disimpan.");
                }));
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
        TextView heading=label("Layar TV dan kursor",22,ink);
        previewSection=heading;
        heading.setPadding(0,dp(28),0,dp(6));
        root.addView(heading);
        previewStatus=label("Mulai dari HP, lalu setujui berbagi layar di TV.",13,muted);
        root.addView(previewStatus);
        previewImage=new ImageView(this) {
            @Override public void sendAccessibilityEventUnchecked(android.view.accessibility.AccessibilityEvent event) {
                // A live video frame is decorative for accessibility. Status and controls stay accessible.
            }
        };
        previewImage.setBackground(drawable(panel,16));
        previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout frame=new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int width=View.MeasureSpec.getSize(widthSpec);
                super.onMeasure(widthSpec,View.MeasureSpec.makeMeasureSpec(
                    Math.round(width*9f/16f),View.MeasureSpec.EXACTLY));
            }
        };
        frame.setBackground(drawable(panel,16));
        frame.setClipToOutline(true);
        frame.addView(previewImage,new FrameLayout.LayoutParams(-1,-1));
        previewPlaceholder=label("Pratinjau layar TV",14,muted);
        previewPlaceholder.setGravity(Gravity.CENTER);
        previewPlaceholder.setCompoundDrawables(null,icon(R.drawable.ic_tv,muted,32),null,null);
        previewPlaceholder.setCompoundDrawablePadding(dp(8));
        FrameLayout.LayoutParams emptyParams=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER);
        frame.addView(previewPlaceholder,emptyParams);
        LinearLayout.LayoutParams frameParams=new LinearLayout.LayoutParams(-1,-2);
        frameParams.topMargin=dp(12);
        root.addView(frame,frameParams);
        inputControl=new ControlClient(this,connection,value->runOnUiThread(()->notice(value)));
        preview=new ScreenPreview(this,connection,new ScreenPreview.Listener(){
            public void status(String value){runOnUiThread(()->previewStatus.setText(value));}
            public void frame(android.graphics.Bitmap bitmap){
                synchronized(frameLock) {
                    if(pendingFrame!=null)pendingFrame.recycle();
                    pendingFrame=bitmap;
                    if(framePosted)return;
                    framePosted=true;
                }
                handler.post(()->{
                    android.graphics.Bitmap latest;
                    synchronized(frameLock){latest=pendingFrame;pendingFrame=null;framePosted=false;}
                    if(latest==null)return;
                    if(!resumed || !previewRequested){latest.recycle();return;}
                    previewPlaceholder.setVisibility(View.GONE);
                    BitmapHolder old=currentFrame;
                    currentFrame=new BitmapHolder(latest);
                    previewImage.setImageBitmap(latest);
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
                if(currentFrame==null)return false;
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
                        else inputControl.pointer(prefs.getString("host",""),point[0],point[1],true);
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
        Button start=button("Mulai",accent,background);
        start.setContentDescription("Lihat layar TV");
        addLeadingIcon(start,R.drawable.ic_play,background);
        start.setOnClickListener(v->{
            String host=prefs.getString("host","");
            if(host.isEmpty()){notice("Hubungkan ke TV dahulu.");return;}
            if(preview.isRunning()){notice("Pratinjau sedang berjalan. Hentikan sebelum memulai lagi.");return;}
            previewRequested=true;
            previewPlaceholder.setText("Menunggu izin di TV");
            previewPlaceholder.setVisibility(View.VISIBLE);
            preview.start(host);
        });
        add(actions,start,50);
        Button stop=button("Hentikan",panel,ink);
        addLeadingIcon(stop,R.drawable.ic_stop,ink);
        stop.setOnClickListener(v->{
            previewRequested=false;
            preview.stop(true);
            previewImage.setImageDrawable(null);
            if(currentFrame!=null){currentFrame.bitmap.recycle();currentFrame=null;}
            previewPlaceholder.setText("Pratinjau dihentikan");
            previewPlaceholder.setVisibility(View.VISIBLE);
            previewStatus.setText("Berbagi layar dihentikan.");
        });
        add(actions,stop,50);
        LinearLayout pointerActions=row(root,8);
        Button enable=button("Aktifkan kursor",panel,ink);
        enable.setOnClickListener(v->inputControl.pointer(prefs.getString("host",""),pointerX,pointerY,false));
        add(pointerActions,enable,50);
        Button click=button("Klik kursor",panel,ink);
        click.setOnClickListener(v->inputControl.pointer(prefs.getString("host",""),pointerX,pointerY,true));
        add(pointerActions,click,50);
        Button permission=button("Izin kursor di TV",panel,ink);
        permission.setOnClickListener(v->connection.launch("pointer"));
        LinearLayout cursorOptions=row(root,8);add(cursorOptions,permission,50);
        Button off=button("Matikan kursor",panel,ink);off.setOnClickListener(v->inputControl.stop());add(cursorOptions,off,50);
        TextView pad=label("Touchpad - geser dan ketuk tanpa transmisi",13,muted);
        pad.setContentDescription("Touchpad TV. Geser untuk memindahkan kursor, ketuk untuk klik.");
        pad.setCompoundDrawables(null,icon(R.drawable.ic_mouse,muted,24),null,null);
        pad.setCompoundDrawablePadding(dp(8));
        pad.setGravity(Gravity.CENTER);
        pad.setBackground(drawable(panel,16));
        LinearLayout.LayoutParams padParams=new LinearLayout.LayoutParams(-1,dp(110));
        padParams.topMargin=dp(10);root.addView(pad,padParams);
        pad.setOnClickListener(v->inputControl.pointer(prefs.getString("host",""),pointerX,pointerY,true));
        pad.setOnTouchListener((view,event)->{
            if(event.getAction()==MotionEvent.ACTION_DOWN){touchX=event.getX();touchY=event.getY();touchTime=System.currentTimeMillis();touchDistance=0;inputControl.start(prefs.getString("host",""));}
            if(event.getAction()==MotionEvent.ACTION_MOVE){
                float dx=event.getX()-touchX,dy=event.getY()-touchY;
                touchDistance+=(float)Math.hypot(dx,dy);
                pointerX=Math.max(0,Math.min(1,pointerX+dx/view.getWidth()));
                pointerY=Math.max(0,Math.min(1,pointerY+dy/view.getWidth()));
                touchX=event.getX();touchY=event.getY();
                inputControl.pointer(prefs.getString("host",""),pointerX,pointerY,false);
            }
            if(event.getAction()==MotionEvent.ACTION_UP){
                if(System.currentTimeMillis()-touchTime<250 && touchDistance<dp(8))view.performClick();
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
    public void status(String text){runOnUiThread(()->{
        status.setText(text);status.setTextColor(muted);
        statusDot.setBackground(drawable(Color.rgb(222,190,119),6));
    });}
    public void ready(){
        status("Terhubung · "+prefs.getString("host",""));
        runOnUiThread(()->{status.setTextColor(ink);statusDot.setBackground(drawable(accent,6));});
    }
    public void notice(String text){runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());}
    public void error(String text){
        runOnUiThread(()->{
            status.setText(text);
            status.setTextColor(Color.rgb(255,187,183));
            statusDot.setBackground(drawable(Color.rgb(255,187,183),6));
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
