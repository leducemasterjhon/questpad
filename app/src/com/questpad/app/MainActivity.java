package com.questpad.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;

public class MainActivity extends Activity {
    static final int PICK = 1;
    static final int[][] COLORS = {
        {0xFF7C4DFF,0xFFE040FB},{0xFFFF4081,0xFFFF9100},{0xFF00E5FF,0xFF2979FF},
        {0xFF00E676,0xFF00B8D4},{0xFFFFD600,0xFFFF6D00},{0xFFF50057,0xFF651FFF}};
    final ArrayList<String[]> sounds = new ArrayList<>(); // {name, uri}
    final ArrayList<MediaPlayer> playing = new ArrayList<>();
    GridLayout grid; TextView status;
    boolean micMode = true; float volume = 1f;
    SharedPreferences prefs;

    int dp(int v){ return (int)(v*getResources().getDisplayMetrics().density); }

    GradientDrawable grad(int a, int b, int r){
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a,b});
        g.setCornerRadius(dp(r)); return g;
    }

    Button pill(String t, int a, int b){
        Button btn = new Button(this); btn.setText(t); btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE); btn.setTextSize(16); btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setBackground(grad(a,b,24)); btn.setPadding(dp(20),dp(10),dp(20),dp(10));
        return btn;
    }

    @Override protected void onCreate(Bundle s){
        super.onCreate(s);
        prefs = getSharedPreferences("pad", MODE_PRIVATE);
        micMode = prefs.getBoolean("mic", true);
        load();

        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24),dp(20),dp(24),dp(20));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF1A0B3D,0xFF2D0B52,0xFF0B2547});
        root.setBackground(bg);

        // Header
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this); title.setText("🎧 QuestPad");
        title.setTextSize(30); title.setTypeface(Typeface.DEFAULT_BOLD); title.setTextColor(Color.WHITE);
        head.addView(title, new LinearLayout.LayoutParams(0,-2,1));
        Button add = pill("＋ Добавить звук", 0xFF00E676, 0xFF00B8D4);
        add.setOnClickListener(v -> pick());
        head.addView(add);
        Button stop = pill("■ Стоп", 0xFFFF1744, 0xFFFF6D00);
        stop.setOnClickListener(v -> stopAll());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2,-2); sp.leftMargin=dp(12);
        head.addView(stop, sp);
        root.addView(head);

        // Controls
        LinearLayout ctl = new LinearLayout(this); ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setPadding(dp(16),dp(10),dp(16),dp(10));
        ctl.setBackground(grad(0x33FFFFFF,0x22FFFFFF,18));
        Switch sw = new Switch(this); sw.setText("В микрофон (голосовой канал)  ");
        sw.setTextColor(Color.WHITE); sw.setChecked(micMode);
        sw.setOnCheckedChangeListener((b,c)->{ micMode=c; prefs.edit().putBoolean("mic",c).apply(); applyRoute(); });
        ctl.addView(sw);
        TextView vl = new TextView(this); vl.setText("   🔊"); vl.setTextColor(Color.WHITE); vl.setTextSize(18);
        ctl.addView(vl);
        SeekBar vol = new SeekBar(this); vol.setMax(100); vol.setProgress(100);
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean u){ volume=p/100f; for(MediaPlayer m:playing) m.setVolume(volume,volume);}
            public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}});
        ctl.addView(vol, new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1,-2); cp.topMargin=dp(14);
        root.addView(ctl, cp);

        status = new TextView(this); status.setTextColor(0xFFB39DDB); status.setPadding(dp(4),dp(10),0,dp(6));
        root.addView(status);

        ScrollView sc = new ScrollView(this);
        grid = new GridLayout(this); grid.setColumnCount(4);
        sc.addView(grid);
        root.addView(sc, new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        applyRoute(); render();
    }

    void applyRoute(){
        AudioManager am = (AudioManager)getSystemService(AUDIO_SERVICE);
        am.setMode(micMode ? AudioManager.MODE_IN_COMMUNICATION : AudioManager.MODE_NORMAL);
        if (micMode) am.setSpeakerphoneOn(true);
        status.setText(micMode
            ? "Режим микрофона: звук идёт в голосовой канал + на динамики гарнитуры, чтобы его слышали в чате."
            : "Обычный режим: звук только для тебя.");
    }

    void render(){
        grid.removeAllViews();
        int w = (getResources().getDisplayMetrics().widthPixels - dp(48)) / 4 - dp(14);
        if (sounds.isEmpty()){
            TextView t = new TextView(this); t.setText("Пока пусто — нажми «＋ Добавить звук» ✨");
            t.setTextColor(0xFFE1BEE7); t.setTextSize(20); t.setPadding(dp(8),dp(40),0,0);
            grid.addView(t); return;
        }
        for (int i=0;i<sounds.size();i++){
            final int idx=i; int[] c = COLORS[i%COLORS.length];
            Button b = pill("♪\n"+sounds.get(i)[0], c[0], c[1]);
            b.setTextSize(17);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width=w; lp.height=dp(130); lp.setMargins(dp(7),dp(7),dp(7),dp(7));
            b.setOnClickListener(v -> { v.animate().scaleX(.92f).scaleY(.92f).setDuration(80)
                .withEndAction(()->v.animate().scaleX(1).scaleY(1).setDuration(120)); play(idx); });
            b.setOnLongClickListener(v -> { menu(idx); return true; });
            grid.addView(b, lp);
        }
    }

    void play(int i){
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(micMode ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(this, Uri.parse(sounds.get(i)[1]));
            mp.setVolume(volume, volume);
            mp.setOnCompletionListener(m -> { playing.remove(m); m.release(); });
            mp.prepare(); mp.start(); playing.add(mp);
            status.setText("▶ Играет: " + sounds.get(i)[0]);
        } catch (Exception e){ Toast.makeText(this,"Не удалось: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    void stopAll(){ for(MediaPlayer m:playing){ try{m.stop();}catch(Exception e){} m.release(); } playing.clear(); }

    void menu(int i){
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(sounds.get(i)[0])
            .setItems(new String[]{"✏ Переименовать","🗑 Удалить"}, (d,w)->{
                if (w==0){ EditText et=new EditText(this); et.setText(sounds.get(i)[0]);
                    new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("Название").setView(et)
                        .setPositiveButton("OK",(x,y)->{ sounds.get(i)[0]=et.getText().toString(); save(); render(); }).show();
                } else { sounds.remove(i); save(); render(); }
            }).show();
    }

    void pick(){
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE); it.setType("audio/*");
        it.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(it, PICK);
    }

    @Override protected void onActivityResult(int rq,int rs,Intent d){
        if (rq!=PICK || rs!=RESULT_OK || d==null) return;
        if (d.getClipData()!=null) for(int i=0;i<d.getClipData().getItemCount();i++) addUri(d.getClipData().getItemAt(i).getUri());
        else if (d.getData()!=null) addUri(d.getData());
        save(); render();
    }

    void addUri(Uri u){
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception e){}
        String name = u.getLastPathSegment(); if (name==null) name="Звук";
        try (android.database.Cursor c = getContentResolver().query(u,null,null,null,null)){
            if (c!=null && c.moveToFirst()){ int n=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(n>=0) name=c.getString(n);} } catch(Exception e){}
        int dot = name.lastIndexOf('.'); if (dot>0) name=name.substring(0,dot);
        sounds.add(new String[]{name, u.toString()});
    }

    void save(){ try{ JSONArray a=new JSONArray(); for(String[] s:sounds){ JSONObject o=new JSONObject(); o.put("n",s[0]); o.put("u",s[1]); a.put(o);} prefs.edit().putString("list",a.toString()).apply(); }catch(Exception e){} }
    void load(){ try{ JSONArray a=new JSONArray(prefs.getString("list","[]")); for(int i=0;i<a.length();i++){ JSONObject o=a.getJSONObject(i); sounds.add(new String[]{o.getString("n"),o.getString("u")}); } }catch(Exception e){} }

    @Override protected void onDestroy(){ stopAll(); ((AudioManager)getSystemService(AUDIO_SERVICE)).setMode(AudioManager.MODE_NORMAL); super.onDestroy(); }
}
