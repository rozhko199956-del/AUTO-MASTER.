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
    private String adapterDescription = "Не определён";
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
        values.put("Расчётная нагрузка","18.0 %");
        values.put("Положение дросселя","3.1 %");
        values.put("Давление во впуске","32 кПа");
        values.put("Температура воздуха на впуске","28 °C");
        values.put("Расход воздуха","2.84 г/с");
        values.put("Краткосрочная коррекция топлива","-1.6 %");
        values.put("Долгосрочная коррекция топлива","3.1 %");
        values.put("Уровень топлива","64.0 %");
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
            adapterStatus=text(socket!=null&&socket.isConnected()?"Адаптер подключён · "+adapterDescription:"Адаптер не подключён",14,Color.WHITE,true);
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
            body.addView(button("Считать сохранённые ошибки",()->runObd("03",r->{dtcs.clear();dtcs.addAll(decodeDtcs(r,3));render();})));
            body.addView(button("Считать ожидающие ошибки",()->runObd("07",r->{dtcs.clear();dtcs.addAll(decodeDtcs(r,7));render();})));
            body.addView(button("Считать постоянные ошибки",()->runObd("0A",r->{dtcs.clear();dtcs.addAll(decodeDtcs(r,10));render();})));
            body.addView(button("Очистить ошибки",()->new AlertDialog.Builder(this).setTitle("Подтверждение")
                .setMessage("Команда 04 удаляет диагностические коды из ЭБУ. Продолжить?")
                .setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,w)->runObd("04",r->{dtcs.clear();render();})).show()));
        } else if(current.equals("Параметры")) {
            addCard("Параметры двигателя · Mode 01","Показываются только стандартные OBD-II PID, поддерживаемые ЭБУ.");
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
                for(String cmd:new String[]{"ATZ","ATE0","ATL0","ATS0","ATH0","ATAT1","ATST32","ATSP0"}) command(cmd);
                String adapterInfo = command("ATI").trim();
                String protocol = command("ATDPN").trim();
                runOnUiThread(()->{demo=false;adapterDescription=adapterInfo+" · протокол "+protocol;message("Подключён: "+device.getName()+"\n"+adapterDescription);render();});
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
                next.put("Статус MIL и число DTC",safePid("0101",0x01,4));
                next.put("Расчётная нагрузка",safePid("0104",0x04,1));
                next.put("Температура ОЖ",safePid("0105",0x05,1));
                next.put("Краткосрочная коррекция топлива",safePid("0106",0x06,1));
                next.put("Долгосрочная коррекция топлива",safePid("0107",0x07,1));
                next.put("Давление во впуске",safePid("010B",0x0B,1));
                next.put("Обороты двигателя",safePid("010C",0x0C,2));
                next.put("Скорость",safePid("010D",0x0D,1));
                next.put("Температура воздуха на впуске",safePid("010F",0x0F,1));
                next.put("Расход воздуха",safePid("0110",0x10,2));
                next.put("Положение дросселя",safePid("0111",0x11,1));
                next.put("Время работы двигателя",safePid("011F",0x1F,2));
                next.put("Уровень топлива",safePid("012F",0x2F,1));
                next.put("Напряжение ЭБУ",safePid("0142",0x42,2));
                runOnUiThread(()->{values.clear();values.putAll(next);render();});
            }catch(Exception e){runOnUiThread(()->message("Ошибка чтения PID: "+e.getMessage()));}
        });
    }
    private String safePid(String command,int pid,int length) {
        try {
            int[] data=ObdParser.pidData(this.command(command),1,pid,length);
            return ObdParser.formatPid(pid,data);
        } catch(Exception e) {
            return "Не поддерживается / нет ответа";
        }
    }
    private List<String> decodeDtcs(String response) {
        return decodeDtcs(response,3);
    }
    private List<String> decodeDtcs(String response,int mode) {
        return ObdParser.dtcs(response,mode);
    }
    private void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
    @Override protected void onDestroy(){super.onDestroy();try{if(socket!=null)socket.close();}catch(Exception ignored){}io.shutdownNow();}
}
