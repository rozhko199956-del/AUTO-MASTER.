package ru.automaster.diagnostics;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int REQ_BT = 41;
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private LinearLayout body, tabs;
    private TextView status, adapterStatus;
    private boolean demo = true;
    private String current = "Обзор";
    private final List<String> dtcs = new ArrayList<>(Arrays.asList("P0301", "P0171"));
    private final Map<String,String> descriptions = new LinkedHashMap<>();
    private final Map<String,String> values = new LinkedHashMap<>();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        descriptions.put("P0300","Случайные или множественные пропуски воспламенения");
        descriptions.put("P0301","Пропуски воспламенения в цилиндре 1");
        descriptions.put("P0302","Пропуски воспламенения в цилиндре 2");
        descriptions.put("P0303","Пропуски воспламенения в цилиндре 3");
        descriptions.put("P0304","Пропуски воспламенения в цилиндре 4");
        descriptions.put("P0171","Слишком бедная топливная смесь, банк 1");
        descriptions.put("P0172","Слишком богатая топливная смесь, банк 1");
        descriptions.put("P0420","Эффективность каталитической системы ниже порога");
        values.put("Обороты двигателя","842 об/мин");
        values.put("Температура ОЖ","91 °C");
        values.put("Скорость","0 км/ч");
        values.put("Положение дросселя","3.1 %");
        values.put("Напряжение ЭБУ","14.2 В");
        render();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + .5f); }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(dp(2),dp(5),dp(2),dp(5)); return t;
    }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(1); return l; }
    private void addCard(String title, String subtitle) {
        LinearLayout c=column(); c.setPadding(dp(14),dp(10),dp(14),dp(10));
        c.setBackgroundColor(Color.rgb(31,38,47));
        TextView h=text(title,17,Color.WHITE,true); c.addView(h);
        if(subtitle!=null) c.addView(text(subtitle,13,Color.rgb(190,199,208),false));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.setMargins(0,dp(6),0,dp(6)); body.addView(c,p);
    }
    private Button button(String label, Runnable action) {
        Button b=new Button(this); b.setText(label); b.setAllCaps(false);
        b.setOnClickListener(v -> action.run()); return b;
    }
    private void render() {
        LinearLayout root=column(); root.setBackgroundColor(Color.rgb(16,21,28));
        ScrollView scroll=new ScrollView(this); body=column(); body.setPadding(dp(16),dp(10),dp(16),dp(20));
        scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView brand=text("AUTO MASTER   /   AVTOVAZ",20,Color.WHITE,true);
        brand.setPadding(dp(18),dp(18),dp(18),dp(8)); root.addView(brand);
        status=text(demo?"ДЕМО-РЕЖИМ · данные симулируются":"РЕАЛЬНОЕ ПОДКЛЮЧЕНИЕ",13,demo?0xFFFFB74D:0xFF72D99A,true);
        status.setPadding(dp(18),0,dp(18),dp(10)); root.addView(status);
        tabs=new LinearLayout(this); tabs.setPadding(dp(6),dp(4),dp(6),dp(4));
        for(String tab:new String[]{"Обзор","Ошибки","Параметры","Авто"}) {
            Button b=new Button(this); b.setText(tab); b.setTextSize(12); b.setAllCaps(false);
            b.setOnClickListener(v->{current=tab;render();}); tabs.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(tabs); setContentView(root);

        if(current.equals("Обзор")) {
            addCard("LADA Granta","Профиль АвтоВАЗ · год и ЭБУ требуют уточнения");
            adapterStatus=text(socket!=null&&socket.isConnected()?"Адаптер подключён":"Адаптер не подключён",14,Color.WHITE,true);
            body.addView(adapterStatus);
            body.addView(button("Найти сопряжённые ELM327",this::listDevices));
            body.addView(button("Сканировать автомобиль",this::scan));
            body.addView(button(demo?"Перейти в режим реального адаптера":"Вернуть демо-режим",()->{demo=!demo;render();}));
            addCard("Быстрые показатели",null);
            for(String k:values.keySet()) addCard(k,values.get(k));
            addCard("Важно","В демо-режиме значения и ошибки не относятся к вашему автомобилю.");
        } else if(current.equals("Ошибки")) {
            addCard("Коды неисправностей · Mode 03",demo?"Демонстрационные примеры":"Данные последнего чтения ЭБУ");
            if(dtcs.isEmpty()) addCard("Ошибок нет","Список пуст.");
            for(String code:new ArrayList<>(dtcs)) addCard(code,descriptions.containsKey(code)?descriptions.get(code):"Описание отсутствует в локальном справочнике");
            body.addView(button("Считать ошибки",()->runObd("03",r->{dtcs.clear();dtcs.addAll(decodeDtcs(r));render();})));
            body.addView(button("Очистить ошибки",()->new AlertDialog.Builder(this).setTitle("Подтверждение")
                .setMessage("Команда 04 удаляет диагностические коды из ЭБУ. Продолжить?")
                .setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->runObd("04",r->{dtcs.clear();render();})).show()));
        } else if(current.equals("Параметры")) {
            addCard("Параметры двигателя · Mode 01","Фактический набор зависит от ЭБУ");
            for(String k:values.keySet()) addCard(k,values.get(k));
            body.addView(button("Обновить параметры",this::readLive));
        } else {
            addCard("Профиль автомобиля","LADA Granta · семейство АвтоВАЗ");
            addCard("Год / двигатель / коробка","Требуется уточнение по конкретному автомобилю");
            addCard("ЭБУ / протокол","Пока не идентифицированы");
            addCard("Совместимость","Поддержка зависит от автомобиля, ЭБУ и адаптера. Универсальная совместимость не обещается.");
        }
    }

    private void listDevices() {
        if(Build.VERSION.SDK_INT>=31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},REQ_BT); return;
        }
        try {
            BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();
            if(a==null||!a.isEnabled()){new AlertDialog.Builder(this).setMessage("Включите Bluetooth Android.").setPositiveButton("OK",null).show();return;}
            List<BluetoothDevice> devices=new ArrayList<>(a.getBondedDevices());
            List<String> names=new ArrayList<>(); for(BluetoothDevice d:devices) names.add((d.getName()==null?"Bluetooth":d.getName())+" · "+d.getAddress());
            if(names.isEmpty()){new AlertDialog.Builder(this).setMessage("Нет сопряжённых устройств. Сначала сопрягите ELM327 в настройках Bluetooth Android.").setPositiveButton("OK",null).show();return;}
            new AlertDialog.Builder(this).setTitle("Выберите адаптер").setItems(names.toArray(new String[0]),(dlg,which)->connect(devices.get(which))).show();
        } catch(SecurityException e){message("Нет разрешения Bluetooth.");}
    }
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==REQ_BT&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)listDevices();}
    private void connect(BluetoothDevice device) {
        io.execute(()->{
            try {
                BluetoothSocket s=device.createRfcommSocketToServiceRecord(SPP); s.connect(); socket=s;
                for(String cmd:new String[]{"ATZ","ATE0","ATL0","ATS0","ATH0","ATSP0"}) command(cmd);
                runOnUiThread(()->{demo=false;message("Подключён: "+device.getName());render();});
            } catch(Exception e){runOnUiThread(()->message("Ошибка подключения: "+e.getMessage()));}
        });
    }
    private String command(String cmd) throws Exception {
        if(socket==null||!socket.isConnected()) throw new IOException("Адаптер не подключён");
        OutputStream out=socket.getOutputStream(); InputStream in=socket.getInputStream();
        out.write((cmd+"\r").getBytes(StandardCharsets.US_ASCII));out.flush();
        StringBuilder sb=new StringBuilder(); long end=System.currentTimeMillis()+5000;
        while(System.currentTimeMillis()<end){while(in.available()>0){int x=in.read();if(x<0)break;char c=(char)x;if(c=='>')return sb.toString();sb.append(c);}Thread.sleep(20);}
        throw new IOException("Нет ответа адаптера на "+cmd);
    }
    private interface Result { void done(String response); }
    private void runObd(String cmd,Result result) {
        if(demo){message("Сейчас включён демо-режим. Переключитесь на реальный адаптер.");return;}
        io.execute(()->{try{String r=command(cmd);runOnUiThread(()->result.done(r));}catch(Exception e){runOnUiThread(()->message(e.getMessage()));}});
    }
    private void scan() {
        if(demo){message("Демо-сканирование завершено. Найдены только примеры кодов.");current="Ошибки";render();return;}
        runObd("03",r->{dtcs.clear();dtcs.addAll(decodeDtcs(r));current="Ошибки";render();});
    }
    private void readLive() {
        if(demo){message("Это демонстрационные показания, не данные автомобиля.");return;}
        io.execute(()->{
            try {
                Map<String,String> next=new LinkedHashMap<>();
                next.put("Обороты двигателя",pid("010C",0x0C));
                next.put("Температура ОЖ",pid("0105",0x05));
                next.put("Скорость",pid("010D",0x0D));
                next.put("Положение дросселя",pid("0111",0x11));
                next.put("Напряжение ЭБУ",pid("0142",0x42));
                runOnUiThread(()->{values.clear();values.putAll(next);render();});
            }catch(Exception e){runOnUiThread(()->message("Ошибка чтения PID: "+e.getMessage()));}
        });
    }
    private String pid(String cmd,int id)throws Exception{
        String raw=command(cmd).replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.ROOT);
        int pos=raw.indexOf(String.format(Locale.ROOT,"41%02X",id));
        if(pos<0)throw new IOException("ЭБУ не поддержал PID "+cmd);
        String data=raw.substring(pos+4);
        int a=Integer.parseInt(data.substring(0,2),16), b=data.length()>=4?Integer.parseInt(data.substring(2,4),16):0;
        switch(id){
            case 0x0C:return (((a*256)+b)/4)+" об/мин";
            case 0x05:return (a-40)+" °C";
            case 0x0D:return a+" км/ч";
            case 0x11:return (Math.round(a*1000f/255f)/10f)+" %";
            case 0x42:return (Math.round(((a*256+b)/1000f)*100f)/100f)+" В";
        } return "—";
    }
    private List<String> decodeDtcs(String response) {
        List<String> out=new ArrayList<>();String hex=response.replaceAll("[^0-9A-Fa-f]","").toUpperCase(Locale.ROOT);
        int start=hex.indexOf("43"); if(start>=0)hex=hex.substring(start+2);
        String[] family={"P","C","B","U"};
        for(int i=0;i+4<=hex.length();i+=4){String pair=hex.substring(i,i+4);if(pair.equals("0000"))continue;
            int a=Integer.parseInt(pair.substring(0,2),16),b=Integer.parseInt(pair.substring(2,4),16);
            String code=family[(a>>6)&3]+((a>>4)&3)+Integer.toHexString(a&15).toUpperCase(Locale.ROOT)+Integer.toHexString((b>>4)&15).toUpperCase(Locale.ROOT)+Integer.toHexString(b&15).toUpperCase(Locale.ROOT);out.add(code);}
        return out;
    }
    private void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
    @Override protected void onDestroy(){super.onDestroy();try{if(socket!=null)socket.close();}catch(Exception ignored){}io.shutdownNow();}
}
