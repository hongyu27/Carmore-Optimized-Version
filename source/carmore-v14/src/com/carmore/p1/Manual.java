// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.channels.FileLock;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** CarLife settings and waiting page. No resident receiver and no change to HOME_CONNECT_MODE. */
@SuppressWarnings("deprecation")
public final class Manual implements DirectRadio.Listener {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final ArrayDeque<String> RECENT = new ArrayDeque<>();
    private static final ThreadLocal<Manual> GRANT = new ThreadLocal<>();
    private static final Map<CountDownLatch,Boolean> DIRECT = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile Manual current;
    private static final java.util.concurrent.atomic.AtomicBoolean CLEANUP = new java.util.concurrent.atomic.AtomicBoolean();
    private final Activity host;
    private final BluetoothDevice phone;
    private final int band;
    private final DirectRadio radio;
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final long start = SystemClock.elapsedRealtime();
    private final Handler tasks = new Handler(Looper.getMainLooper());
    private final Set<Integer> connectedPorts = new TreeSet<>();
    private final Bind132 bindings = new Bind132();
    private volatile CountDownLatch attempt;
    private volatile BtPipe pipe;
    private volatile boolean dialing, disposed, switching;
    private volatile long releaseDeadline;
    private volatile boolean unconfirmed;
    private static volatile Manual stoppingRound;
    private boolean resumeAfterClose;
    private final CountDownLatch released = new CountDownLatch(1);
    private volatile String peer;
    private volatile boolean hasFrame;
    private boolean prepared, grantUsed, hasVideo, grouping, waitingForFocus;
    private boolean approvedResume, resumeRejected, versionSent;
    private int tries;
    private final DirectTiming143 timing = new DirectTiming143();
    private final Runnable ipTimer = this::askIp;
    private String deviceName;
    private Panel dialog, hotspotQuestion, retryPanel;
    private final Spp133 retry = new Spp133();
    private boolean manualRetry, preservedGroup;
    private Radio131 wifi;
    private boolean rememberPhone, knownPhone, preferPlus, negotiatedPlus;
    private final long recordVersion=Pairing131.version();
    private boolean userStarted,homeRecent,chooseAfterClose,heldAtStart;
    private static void decision(String action) { Legacy.log("direct142 action="+action); }

    private RandomAccessFile lockFile;
    private FileLock lock;
    private Exchange exchange;
    private String stage = "检查无线连接";

    private Manual(Activity a, BluetoothDevice d, int b, String fallback) {
        host = a; phone = d; band = b;
        radio = new DirectRadio(a, this);
        radio.setFallbackName(fallback);
    }

    static boolean visible(Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    static void toast(Activity a, String msg) {
        if (visible(a)) Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
    }

    static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    // Only the P1 UI knows this value. Never store it in HOME_CONNECT_MODE
    // or send it to the old transport manager (legacy 2 is forced to USB).
    private static final int DIRECT_CHOICE = 3;
    private static final String DIRECT_LABEL = "Wi-Fi 直连";
    private static final String PREFS = "carmore_p1";
    private static final String DEFAULT_DIRECT = "direct_default";

    public static boolean preferred(Context c) {
        return Build.VERSION.SDK_INT >= 24 && c != null &&
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(DEFAULT_DIRECT,false);
    }

    public static boolean preferred() { return preferred(Legacy.host()); }

    private static void remember(Activity a, boolean direct) {
        if (a != null && preferred(a) != direct) {
            a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(DEFAULT_DIRECT,direct).apply();
        }
    }

    // The existing option dialog owns the list, selected row, cancel action and theme.
    public static int options(ArrayList<String> labels, ArrayList<Integer> modes, int legacy) {
        if (Build.VERSION.SDK_INT < 24) return legacy;
        labels.add(DIRECT_LABEL);
        modes.add(DIRECT_CHOICE);
        return preferred() ? DIRECT_CHOICE : legacy;
    }

    public static boolean summary(TextView value) {
        if (value == null || !preferred(value.getContext())) return false;
        value.setText(DIRECT_LABEL);
        return true;
    }

    // A handled direct selection must skip both legacy mode writes and the USB fallback.
    public static boolean select(int mode) {
        Home141.cancelPosted();
        return select(mode,false,0);
    }

    static void selectHome(long expected) {
        select(DIRECT_CHOICE,true,expected);
    }

    private static boolean select(int mode,boolean fromHome,long expected) {
        Activity a = Legacy.host();
        if ((mode == DIRECT_CHOICE || mode == 0 || mode == 1) && closing(a)) return true;
        if (mode == 0 || mode == DIRECT_CHOICE) HotspotPeer142.stop();
        if (mode != DIRECT_CHOICE) {
            if (mode == 0 || mode == 1) remember(a,false);
            return false;
        }
        if (!visible(a) || Build.VERSION.SDK_INT < 24) return true;
        if (active() || !Legacy.idle()) {
            Legacy.log("直连前检查 · 连接占用"); toast(a,"请先结束当前投屏或 USB 连接");
            return true;
        }
        remember(a,true);
        Legacy.home();
        try { choose(a,fromHome,expected); }
        catch (RuntimeException e) { Legacy.log("直连前检查 · 无法读取蓝牙"); toast(a,"无法读取车机蓝牙，请检查系统权限和配对"); }
        return true;
    }

    public static boolean dock(View tapped) {
        int id = tapped.getId();
        if (id == 0x7f0a00e7) return select(DIRECT_CHOICE);
        if (id == 0x7f0a00ec || id == 0x7f0a00e9) {
            if (closing(Legacy.host())) return true;
            Home141.cancelPosted();
            if (id==0x7f0a00ec) HotspotPeer142.stop();
            remember(Legacy.host(),false);
        }
        return id == 0x7f0a01a7 && preferred() && select(DIRECT_CHOICE);
    }

    // This runs after the stock page has applied its themed card selection.
    public static void waiting(View page) {
        ((TextView)page.findViewById(0x7f0a0256)).setText("等待选择手机");
        ((TextView)page.findViewById(0x7f0a01a3)).setText(DIRECT_LABEL);
        ((TextView)page.findViewById(0x7f0a01a9)).setText("点下方「Wi-Fi 直连」选择已配对的手机。记录在「设置 → 连接方式」中。");
        page.findViewById(0x7f0a01a2).setContentDescription(DIRECT_LABEL);
        page.findViewById(0x7f0a01a7).setVisibility(View.GONE);
    }

    public static void install(View view) {
        if (view == null || Build.VERSION.SDK_INT < 24) return;
        View card = view.findViewById(0x7f0a00e7);
        TextView label = view.findViewById(0x7f0a00e8);
        if (card == null || label == null) return;
        card.setTag("carmore.p1.direct");
        card.setVisibility(View.VISIBLE);
        card.setEnabled(true);
        card.setFocusable(true);
        card.setContentDescription(DIRECT_LABEL);
        label.setText(DIRECT_LABEL);
        card.setOnClickListener(v -> select(DIRECT_CHOICE));
    }

    // A regular row in the same scrollable section as the default transport.
    // Opening settings or history must not start a session or change transports.
    public static void settings(View root) {
        if (root == null || root.findViewWithTag("p1.settings") != null) return;
        // Retain the original navigation item, typography and hit area.
        View save=root.findViewById(0x7f0a01c3);
        if(save!=null) save.setOnClickListener(v->logs(Legacy.host(),true));
        Context c = root.getContext();
        android.content.SharedPreferences old = c.getSharedPreferences("Carlife", Context.MODE_PRIVATE);
        String key = "CONFIG_TARGET_BLUETOOTH_NAME";
        if (!old.getBoolean("p1_blank_default_v127",false)) {
            android.content.SharedPreferences.Editor edit=old.edit();
            if ("XM13".equalsIgnoreCase(old.getString(key,""))) {
                edit.remove(key);
                TextView currentName = root.findViewById(0x7f0a0076);
                if (currentName != null) currentName.setText("");
            }
            edit.putBoolean("p1_blank_default_v127",true).apply();
        }
        if (Build.VERSION.SDK_INT < 24) return;
        View anchor = root.findViewById(0x7f0a0096);
        if (anchor == null || !(anchor.getParent() instanceof LinearLayout)) return;
        LinearLayout section = (LinearLayout)anchor.getParent();
        LinearLayout row = new LinearLayout(c);
        row.setTag("p1.settings");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c,72));
        row.setPadding(dp(c,14),dp(c,12),dp(c,14),dp(c,12));
        row.setFocusable(true);
        row.setOnClickListener(v -> showSettings(Legacy.host()));
        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(c);
        title.setText("Wi-Fi 直连设置");
        title.setTag("p1.heading");
        text.addView(title,-1,-2);
        TextView help = new TextView(c);
        help.setText("通告频段、车机直连名称");
        help.setTag("p1.help");
        help.setPadding(0,dp(c,2),0,0);
        text.addView(help,-1,-2);
        LinearLayout.LayoutParams fill=new LinearLayout.LayoutParams(0,-2,1f);
        fill.leftMargin=dp(c,14);
        row.addView(text,fill);
        TextView history=new TextView(c);
        history.setText("最近记录");
        history.setTag("p1.log");
        history.setFocusable(true);
        history.setGravity(android.view.Gravity.CENTER);
        history.setMinHeight(dp(c,48));
        history.setMaxWidth(dp(c,150));
        history.setOnClickListener(v -> history(Legacy.host()));
        row.addView(history,-2,-2);
        styleRow(row,root);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(c,10);
        section.addView(row,section.indexOfChild(anchor)+1,params);
    }

    // The host updates XML views in place on a day/night switch, then refreshes
    // its active settings group. Keep dynamic controls in sync with that pass.
    public static void refreshSettings(View[] pages) {
        if (Build.VERSION.SDK_INT<24 || pages==null || pages.length==0 || pages[0]==null) return;
        View root=pages[0], row=root.findViewWithTag("p1.settings");
        if (row==null) return;
        styleRow(row,root);
    }

    private static void styleRow(View row, View root) {
        Context c=row.getContext();
        row.setBackground(c.getDrawable(0x7f080076));
        matchText(row.findViewWithTag("p1.heading"),root.findViewById(0x7f0a0098));
        matchText(row.findViewWithTag("p1.help"),root.findViewById(0x7f0a0097));
        TextView log=row.findViewWithTag("p1.log");
        TextView manual=root.findViewById(0x7f0a0075);
        log.setBackground(c.getDrawable(0x7f0800b3));
        if (manual!=null) {
            matchText(log,manual);
            log.setPadding(manual.getPaddingLeft(),manual.getPaddingTop(),manual.getPaddingRight(),manual.getPaddingBottom());
        } else {
            log.setTextSize(15);
            log.setTextColor(c.getColor(0x7f060086));
            log.setPadding(dp(c,12),dp(c,6),dp(c,12),dp(c,6));
        }
    }

    // Copy the actual resolved style, including per-density text size and night colors.
    static void matchText(TextView to, TextView original) {
        to.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,original.getTextSize());
        to.setTypeface(original.getTypeface());
        to.setTextColor(original.getTextColors());
    }

    // These are the original CarLife input dialog, header, message and rounded
    // buttons. Only the middle scrolls, leaving stop/save reachable in landscape.
    static final class Panel {
        final Activity a;
        final Dialog win;
        final LinearLayout card,actions;
        final TextView heading,body,ok,cancel;
        final EditText input;
        Panel(Activity host) {
            a=host;
            win=new Dialog(a);
            win.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
            win.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            win.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            card=(LinearLayout)android.view.LayoutInflater.from(a).inflate(0x7f0d0027,null);
            heading=card.findViewById(0x7f0a00d9);
            body=card.findViewById(0x7f0a00d6);
            input=card.findViewById(0x7f0a00d4);
            cancel=card.findViewById(0x7f0a00d7);
            ok=card.findViewById(0x7f0a00d8);
            card.removeView(body);
            card.removeView(input);
            card.removeView(cancel);
            card.removeView(ok);
            card.setPadding(dp(a,16),dp(a,14),dp(a,16),dp(a,14));
            card.setFocusableInTouchMode(true);
            heading.setPadding(0,0,0,dp(a,10));
            actions=new LinearLayout(a);
            actions.setBaselineAligned(false);
            actions.setPadding(0,dp(a,12),0,0);
            card.addView(actions,-1,-2);
        }
        Panel setTitle(String text) { heading.setText(text); return this; }
        Panel setView(View content) {
            ScrollView scroll=new ScrollView(a);
            scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
            card.addView(scroll,1,new LinearLayout.LayoutParams(-1,-2,1f));
            return this;
        }
        Panel setMessage(String text) {
            if(body.getParent()==null) {
                body.setId(android.R.id.message);
                body.setGravity(text.contains("\n") ? android.view.Gravity.START : android.view.Gravity.CENTER);
                setView(body);
            }
            body.setText(text);
            return this;
        }
        private Panel action(TextView label,int id,String title,View.OnClickListener click) {
            label.setId(id);
            label.setText(title);
            label.setMinHeight(dp(a,54));
            label.setPadding(dp(a,4),dp(a,4),dp(a,4),dp(a,4));
            label.setGravity(android.view.Gravity.CENTER);
            label.setFocusable(true);
            label.setOnClickListener(click);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1f);
            if(actions.getChildCount()>0) lp.leftMargin=dp(a,8);
            actions.addView(label,lp);
            return this;
        }
        Panel setNeutralButton(String title, View.OnClickListener click) {
            TextView label=new TextView(a);
            matchText(label,cancel);
            label.setBackgroundResource(0x7f0800b6);
            label.setTextColor(ok.getTextColors());
            return action(label,android.R.id.button3,title,click);
        }
        Panel setPositiveButton(String title,DialogInterface.OnClickListener cb) {
            return action(ok,android.R.id.button1,title,v -> {
                win.dismiss();
                if(cb!=null) cb.onClick(win,DialogInterface.BUTTON_POSITIVE);
            });
        }
        Panel setNegativeButton(String title,DialogInterface.OnClickListener cb) {
            return action(cancel,android.R.id.button2,title,v -> {
                win.dismiss();
                if(cb!=null) cb.onClick(win,DialogInterface.BUTTON_NEGATIVE);
            });
        }
        Panel setOnCancelListener(DialogInterface.OnCancelListener cb) {
            win.setOnCancelListener(cb);
            return this;
        }
        void setCanceledOnTouchOutside(boolean yes) { win.setCanceledOnTouchOutside(yes); }
        boolean isShowing() { return win.isShowing(); }
        void dismiss() { win.dismiss(); }
        Panel show() {
            win.setContentView(card);
            card.requestFocus();
            int w=a.getWindow().getDecorView().getWidth();
            if(w<=0) w=a.getResources().getDisplayMetrics().widthPixels;
            win.show();
            win.getWindow().setLayout(Math.min(dp(a,560),w-dp(a,32)),-2);
            return this;
        }
    }

    static TextView optionStyle(Activity a) {
        return android.view.LayoutInflater.from(a).inflate(0x7f0d002a,null).findViewById(0x7f0a01d3);
    }
    private static RadioButton choice(RadioGroup group,TextView style,String label,String tag) {
        Context c=group.getContext();
        RadioButton b=new RadioButton(c);
        b.setId(View.generateViewId());
        b.setTag(tag);
        b.setText(label);
        matchText(b,style);
        b.setMinHeight(dp(c,54));
        b.setPadding(dp(c,6),dp(c,6),dp(c,10),dp(c,6));
        b.setGravity(android.view.Gravity.CENTER);
        b.setButtonTintList(android.content.res.ColorStateList.valueOf(c.getColor(0x7f060082)));
        b.setBackgroundResource(0x7f0800b6);
        b.setOnCheckedChangeListener((button,selected)->{
            button.setBackgroundResource(selected ? 0x7f0800b5 : 0x7f0800b6);
            button.setTextColor(c.getColor(selected ? 0x7f060082 : 0x7f06008c));
        });
        boolean horizontal=group.getOrientation()==LinearLayout.HORIZONTAL;
        RadioGroup.LayoutParams lp=new RadioGroup.LayoutParams(horizontal?0:-1,-2,horizontal?1f:0f);
        if(group.getChildCount()!=0) {
            if(horizontal) lp.leftMargin=dp(c,8);
            else lp.topMargin=dp(c,8);
        }
        group.addView(b,lp);
        return b;
    }

    private static void history(Activity a) { logs(a,false); }

    private static void logs(Activity a, boolean all) {
        if(!visible(a)) return;
        Panel loading=new Panel(a).setTitle(all?"CarLife 日志":"直连记录")
                .setMessage("正在读取车机记录…").setNegativeButton("取消",null).show();
        Context app=a.getApplicationContext();
        ArrayList<String> memory=new ArrayList<>(RECENT);
        try {
            // Copy at most two 256 KiB files on the existing writer, then release
            // it before analysis, the picker or a removable drive can block.
            Legacy.readLogs(() -> {
                try {
                    LogBook.Snapshot snap=LogBook.capture(app.getFilesDir());
                    new Thread(() -> {
                        try {
                            LogBook book=LogBook.parse(snap,memory,Build.VERSION.SDK_INT);
                            byte[] bytes=all && !book.empty() ? book.full().getBytes("UTF-8") : null;
                            UI.post(() -> {
                                if(!visible(a) || !loading.isShowing()) return;
                                loading.dismiss();
                                if(all && bytes!=null) {
                                    LogExport.choose(a,bytes,filename("CarLife"));
                                } else if(!all && book.count()>0) {
                                    showRound(a,book,0);
                                } else {
                                    new Panel(a).setTitle(all?"CarLife 日志":"直连记录")
                                        .setMessage(book.notice()+(all?"暂无可导出的 CarLife 记录":"暂无直连记录"))
                                        .setPositiveButton("关闭",null).show();
                                }
                            });
                        } catch(IOException|RuntimeException ex) { readFailed(a,loading); }
                    },"CarLife-report").start();
                } catch(RuntimeException ex) { readFailed(a,loading); }
            });
        } catch(RuntimeException ex) { readFailed(a,loading); }
    }

    private static void readFailed(Activity a,Panel loading) {
        UI.post(() -> {
            if(visible(a) && loading.isShowing()){
                loading.dismiss();
                toast(a,"读取日志失败，请检查车机存储后重试");
            }
        });
    }

    private static String filename(String kind) {
        return kind+"_V1.4_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date())+".txt";
    }

    private static void showRound(Activity a, LogBook book, int pos) {
        if(!visible(a)) return;
        String text=book.notice()+book.one(pos);
        // Keep giant retry histories away from TextView layout. Export is complete.
        if(text.length()>8000) text=text.substring(0,4200)+"\n… 中间记录请保存后查看 …\n"+text.substring(text.length()-3600);
        Panel p=new Panel(a).setTitle("直连记录 · "+(pos+1)+"/"+book.count()).setMessage(text);
        p.body.setGravity(android.view.Gravity.START);
        p.body.setTextSize(17);
        if(book.count()>1) p.setNeutralButton(pos+1<book.count()?"上一轮":"回最新",v->{
            p.dismiss();
            showRound(a,book,(pos+1)%book.count());
        });
        p.setNegativeButton("关闭",null).setPositiveButton("保存本轮",(d,w)->{
            new Thread(()->{
                byte[] data=book.singleReport(pos).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                UI.post(()->{ if(visible(a)) LogExport.choose(a,data,filename("CarLife_Direct")); });
            },"CarLife-round").start();
        }).show();
    }

    private static boolean useFive(Activity a) {
        android.content.SharedPreferences prefs=a.getSharedPreferences(PREFS,0);
        if (prefs.contains("band5")) return prefs.getBoolean("band5",false);
        try {
            WifiManager wifi=(WifiManager)a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return wifi!=null && wifi.is5GHzBandSupported();
        } catch (RuntimeException e) { return false; }
    }

    private static String fallback(Activity a) {
        return a.getSharedPreferences(PREFS,0).getString("p2p_name","");
    }

    private static void showSettings(Activity a) {
        if (!visible(a)) return;
        Panel panel=new Panel(a);
        LinearLayout box=new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView style=optionStyle(a);
        TextView band=new TextView(a);
        matchText(band,style);
        band.setText("通告频段");
        band.setPadding(0,0,0,dp(a,6));
        box.addView(band,-1,-2);
        RadioGroup bands=new RadioGroup(a);
        bands.setOrientation(LinearLayout.HORIZONTAL);
        bands.setBaselineAligned(false);
        RadioButton low=choice(bands,style,"2.4 GHz","p1.band24");
        RadioButton five=choice(bands,style,"5 GHz","p1.band");
        bands.check((useFive(a)?five:low).getId());
        box.addView(bands,-1,-2);
        TextView desc=new TextView(a);
        matchText(desc,style);
        desc.setText("车机 Wi-Fi 直连名称（选填）");
        desc.setPadding(0,dp(a,12),0,dp(a,6));
        box.addView(desc,-1,-2);
        EditText name=panel.input;
        name.setTag("p1.name");
        name.setSingleLine();
        name.setMinHeight(dp(a,54));
        name.setHint("留空时由系统提供");
        name.setHintTextColor(a.getColor(0x7f06008b));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        name.setText(fallback(a));
        box.addView(name,-1,-2);
        TextView hint=new TextView(a);
        hint.setText("仅当系统未提供名称时才需填写车机直连名称。保存后下次连接生效。");
        hint.setTextColor(a.getColor(0x7f06008b));
        hint.setTextSize(16);
        hint.setPadding(0,dp(a,8),0,0);
        box.addView(hint,-1,-2);
        if (Pairing131.read(a)!=null || HotspotPeer142.saved(a)) {
            TextView clear=pairingAction(a,style,"清除已记手机");
            clear.setTag("p1.forget");
            clear.setOnClickListener(v -> new Panel(a).setTitle("清除已记手机")
                .setMessage("清除已记住的直连和热点手机，保留车机蓝牙配对和 CarPlay 设置。")
                .setNegativeButton("取消",null).setPositiveButton("清除",(d,w)->{
                    boolean ok = Pairing131.clear(a) & HotspotPeer142.clear(a);
                    if (ok) { decision("forgot"); clear.setVisibility(View.GONE); toast(a,"已清除选机记录"); }
                    else toast(a,"暂时无法清除选机记录");
                }).show());
            box.addView(clear,-1,-2);
        }
        panel.setTitle("Wi-Fi 直连设置").setView(box)
            .setNeutralButton("最近记录",v -> history(a)).setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,w) -> {
                String s=name.getText().toString();
                a.getSharedPreferences(PREFS,0).edit().putBoolean("band5",five.isChecked())
                    .putString("p2p_name",s.trim().isEmpty()?"":s).apply();
            }).show();
    }


    private static void bluetoothSettings(Activity a) {
        // The next explicit tap refreshes the bonded list without starting discovery.
        if (!visible(a) || active()) return;
        try {
            a.startActivity(new android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
            toast(a,"配对完成后，返回点「Wi-Fi 直连」重新选择手机");
        } catch (RuntimeException e) { toast(a,"请在车机蓝牙设置中配对手机"); }
    }

    private static void pairingHint(Activity a,String message) {
        new Panel(a).setTitle("车机蓝牙").setMessage(message)
            .setNegativeButton("取消",null).setPositiveButton("蓝牙设置",(d,w) -> bluetoothSettings(a)).show();
    }

    private static TextView pairingAction(Activity a,TextView style,String label) {
        TextView v=new TextView(a);
        matchText(v,style);
        v.setMinHeight(dp(a,52));
        v.setGravity(android.view.Gravity.CENTER);
        v.setPadding(dp(a,8),dp(a,6),dp(a,8),dp(a,6));
        v.setFocusable(true);
        v.setBackgroundResource(0x7f0800b6);
        return v;
    }

    private static void choose(Activity a,boolean fromHome,long expected) {
        if (!visible(a)) return;
        if (active() || !Legacy.idle()) { Legacy.log("直连前检查 · 连接占用"); toast(a,"请先结束当前投屏或 USB 连接"); return; }
        ArrayList<String> permissions = new ArrayList<>();
        if (a.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != PackageManager.PERMISSION_GRANTED) {
            permissions.add("android.permission.ACCESS_COARSE_LOCATION");
            permissions.add("android.permission.ACCESS_FINE_LOCATION");
        }
        if (Build.VERSION.SDK_INT >= 31 && a.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED)
            permissions.add("android.permission.BLUETOOTH_CONNECT");
        if (!permissions.isEmpty()) {
            Legacy.log("直连前检查 · 系统权限待授予"); toast(a,"允许定位等权限后，请再次点「Wi-Fi 直连」");
            a.requestPermissions(permissions.toArray(new String[0]), 0x4c31);
            return;
        }
        BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
        if (bt == null || !bt.isEnabled()) {
            Legacy.log("直连前检查 · 蓝牙未开启"); pairingHint(a,"请先打开车机蓝牙，再选择已配对的安卓手机。"); return;
        }
        List<Pairing131.Entry> devices=Pairing131.choices(a,bt.getBondedDevices());
        if (devices.isEmpty()) {
            Legacy.log("直连前检查 · 未配对");
            pairingHint(a,"没有可用的安卓手机。请在车机蓝牙中配对，或检查 CarPlay 是否已指定这台手机。"); return;
        }
        if (fromHome && a.hasWindowFocus()) {
            Pairing131.Entry pick=Pairing131.recentChoice(devices,expected);
            if (pick!=null) {
                startSelected(a,pick,true,true,expected);
                return;
            }
        }
        decision("picker");
        long revision=Pairing131.version();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Panel panel=new Panel(a);
        TextView tip=panel.body;
        tip.setText("请选安卓手机，在手机的 CarLife 无线直连页选择本车。请保持车机定位开启。");
        tip.setGravity(android.view.Gravity.START);
        tip.setPadding(0,0,0,dp(a,12));
        box.addView(tip,-1,-2);
        RadioGroup list=new RadioGroup(a);
        TextView style=optionStyle(a);
        for(int i=0;i<devices.size();i++) choice(list,style,devices.get(i).label,"p1.phone."+i);
        int initial=Pairing131.initial(devices);
        if (initial>=0) list.check(list.getChildAt(initial).getId());
        box.addView(list,-1,-2);
        CheckBox save=new CheckBox(a);
        save.setTag("p1.remember");
        matchText(save,style);
        save.setMinHeight(dp(a,52));
        save.setGravity(android.view.Gravity.CENTER);
        save.setButtonTintList(android.content.res.ColorStateList.valueOf(a.getColor(0x7f060082)));
        save.setBackgroundResource(0x7f0800b6);
        save.setText("成功后记住，首页优先连接");
        save.setEnabled(initial>=0);
        save.setChecked(initial>=0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(a,8);
        box.addView(save,lp);
        TextView settings=pairingAction(a,style,"配对新手机");
        settings.setTag("p1.pair");
        settings.setOnClickListener(v->{panel.dismiss();bluetoothSettings(a);});
        box.addView(settings,new LinearLayout.LayoutParams(lp));
        panel.ok.setEnabled(initial>=0);
        panel.ok.setAlpha(initial>=0?1f:.45f);
        list.setOnCheckedChangeListener((g,id)->{
            int i=g.indexOfChild(g.findViewById(id));
            boolean valid=i>=0 && i<devices.size();
            panel.ok.setEnabled(valid);
            panel.ok.setAlpha(valid?1f:.45f);
            save.setEnabled(valid);
            save.setChecked(valid);
        });
        panel.setTitle("选择手机 · CarLife 直连").setView(box)
            .setNeutralButton("直连设置",v -> showSettings(a))
            .setNegativeButton("取消",null).setPositiveButton("开始直连",(d,w) -> {
                int i = list.indexOfChild(list.findViewById(list.getCheckedRadioButtonId()));
                if (visible(a) && !active() && i >= 0 && i < devices.size()) {
                    startSelected(a,devices.get(i),save.isChecked(),false,revision);
                }
            }).show();
    }

    private static void startSelected(Activity a,Pairing131.Entry entry,boolean save,
                                      boolean fromHome,long expected) {
        if (!visible(a) || a!=Legacy.host() || active() || !preferred(a) || !Legacy.idle()
                || expected!=Pairing131.version() || Pairing131.state(a,entry.device)!=Pairing131.OK
                || (fromHome && (!a.hasWindowFocus() || !entry.recent ||
                        !Pairing131.currentRecent(a,entry.device,expected)))) {
            decision("stale");
            toast(a,"手机配对或连接状态已变化，请重新选择");
            return;
        }
        if (entry.recent && !save) {
            if (!Pairing131.clear(a)) {
                toast(a,"清除选机记录失败，请在直连设置中重试");
                return;
            }
            decision("forgot");
        }
        Manual m=new Manual(a,entry.device,useFive(a)?1:0,fallback(a));
        m.knownPhone=entry.recent && save;
        m.preferPlus=entry.plus;
        m.rememberPhone=save;
        m.userStarted=true;
        m.homeRecent=fromHome;
        decision(fromHome ? "recent" : "confirm");
        current=m;
        m.begin();
    }

    public static boolean active() { return current != null; }
    static boolean closing() {
        Manual m=current;
        return m != null && (m.disposed || m.switching);
    }
    private static boolean closing(Activity a) {
        if (!closing()) return false;
        Legacy.log("直连前检查 · 无线清理中");
        toast(a,"无线资源正在释放，请稍后重试");
        return true;
    }
    private boolean live() { return !disposed && current == this; }
    private void later(Runnable task,long ms) {
        if (live()) tasks.postDelayed(() -> { if (live()) task.run(); },ms);
    }
    private void log(String text) {
        String msg = "V1.4 #" + (start % 1000000) + " +" + (SystemClock.elapsedRealtime()-start) + "ms " + text;
        if (RECENT.size() >= 192) RECENT.removeFirst();
        RECENT.addLast(msg);
        Log.i("CarMoreP1",msg);
        Legacy.log(msg);
    }
    @Override public void note(String text) {
        if (!live()) {
            if (current == this && disposed && text.startsWith("切换 · ")) {
                String code;
                switch (text.substring(5)) {
                    case "未发现直连组": code="LIFE_EMPTY"; break;
                    case "直连组已释放": code="LIFE_REMOVED"; break;
                    case "直连组释放重试": code="LIFE_RETRY"; break;
                    case "直连组释放未确认": unconfirmed=true; code="LIFE_UNKNOWN"; break;
                    case "直连组检查超时": unconfirmed=true; code="LIFE_TIMEOUT"; break;
                    case "退出时新成组，保留":
                    case "直连组身份不足，保留":
                    case "直连组已变化，保留": preservedGroup=true; code="LIFE_PRESERVED"; break;
                    default: return;
                }
                SwitchLog.mark(host,code);
                log(text);
            }
            return;
        }
        stage = text;
        log(text);
        if (dialog != null && dialog.isShowing()) dialog.setMessage(Spp133.guidance(text));
    }

    private boolean modeAvailable() {
        android.net.Uri uri = android.net.Uri.parse("content://" + host.getPackageName() + ".mode");
        android.os.Bundle state = host.getContentResolver().call(uri,"read",null,null);
        return state != null && "android".equals(state.getString("mode")) && !Handoff.appleBusy(host);
    }

    private boolean modeAvailableSafe() {
        try { return modeAvailable(); } catch (RuntimeException unavailable) { return false; }
    }

    private void begin() {
        HotspotPeer142.stop();
        RECENT.clear();
        log("本轮开始");
        if (manualRetry) log("手动重试 · 沿用本次所选手机");
        try {
            lockFile = new RandomAccessFile(new File(host.getFilesDir(),"wireless-radio.lock"),"rw");
            lock = lockFile.getChannel().tryLock();
            if (lock != null) {
                SwitchLog.mark(host,"LIFE_LOCK");
                log("切换 · 已取得无线锁");
            }
            if (!checkPhone(true)) return;
            if (lock == null || !modeAvailable() || !Legacy.prepare()) {
                SwitchLog.mark(host,"LIFE_BUSY");
                log("切换 · 无线资源正在使用");
                error("请先结束 CarPlay、USB 或已有的无线连接"); return;
            }
            prepared = true;
            heldAtStart=Legacy.paused();
            dialog = new Panel(host).setTitle(homeRecent?"直连 · 上次成功的手机":"CarLife 直连 · V1.4")
                    .setMessage(stage);
            if (homeRecent) dialog.setNeutralButton("切换手机",v -> {
                if (!live() || switching) return;
                chooseAfterClose=true;
                cancelDirect();
            });
            dialog.setNegativeButton("取消",(d,w) -> cancelDirect())
                    .setOnCancelListener(d -> cancelDirect()).show();
            dialog.setCanceledOnTouchOutside(false);
            note("正在检查车机 Wi-Fi 直连");
            waitHotspot();
        } catch (IOException | RuntimeException e) { error("无线准备失败 " + e.getClass().getSimpleName()); }
    }

    private void waitHotspot() {
        if (!live()) return;
        if (!Legacy.hotspotBusy()) {
            wifi=new Radio131(host,new Radio131.Listener(){
                public boolean live(){return Manual.this.live() && !switching && visible(host);}
                public void note(String status){Manual.this.note(status);}
                public void error(String message){Manual.this.error(message);}
                public void ready(){
                    if (checkPhone(false)) radio.start();
                }
                public void confirm(Runnable yes,Runnable no){
                    hotspotQuestion=new Panel(host).setTitle("关闭车机热点？")
                        .setMessage("切换至 Wi-Fi 直连会断开当前热点上的设备。关闭热点并继续连接吗？")
                        .setNegativeButton("取消",(d,w)->stop(true,null))
                        .setOnCancelListener(d->stop(true,null))
                        .setPositiveButton("关闭并继续",(d,w)->{
                            if (live() && checkPhone(false)) yes.run();
                        }).show();
                    hotspotQuestion.setCanceledOnTouchOutside(false);
                }
            });
            wifi.start();
            return;
        }
        if (SystemClock.elapsedRealtime()-start > 5000) { error("热点切换未完成，请关闭车机热点后重试"); return; }
        later(this::waitHotspot,250);
    }

    @Override public void name(String name) {
        if (!live()) return;
        if (deviceName != null) {
            if (!deviceName.equals(name)) error("车机直连名称变更，请重试");
            return;
        }
        deviceName = name;
        note("Wi-Fi 直连预检通过，已取得车机名称");
        connect();
    }

    private boolean checkPhone(boolean initial) {
        if (!live() || switching) return false;
        int state=Pairing131.state(host,phone);
        if (state==Pairing131.OK) {
            if (initial) {
                log(knownPhone ? "蓝牙交接 · 近期成功手机":"蓝牙交接 · 手动选择手机");
                SwitchLog.mark(host,"BT_LIFE_BONDED");
            }
            return true;
        }
        if (state==Pairing131.LOST) {
            if (knownPhone) Pairing131.clear(host);
            SwitchLog.mark(host,"BT_LIFE_CHANGED");
            log("蓝牙交接 · 配对已失效");
            error("手机配对已失效，请重新选择安卓手机或检查车机蓝牙配对");
        } else if (state==Pairing131.OFF) {
            log("蓝牙交接 · 车机蓝牙已关闭"); error("请先打开车机蓝牙");
        } else {
            log("蓝牙交接 · 许可不可用"); error("无法确认蓝牙配对，请检查车机蓝牙和附近设备权限");
        }
        return false;
    }

    private int profileFor(int n) { return preferPlus && n<=2 ? 3-n : n; }

    private void connect() {
        if (!live() || switching || pipe != null || tries >= 3) return;
        if (!checkPhone(false)) return;
        if (prepared && !modeAvailableSafe()) { error("无线资源正在使用，请稍后重试"); return; }
        log("蓝牙交接 · 配对已复核");
        SppSession session = new SppSession(++tries);
        pipe = session.link;
        exchange = session.codec;
        note("连接"+session.label+"，第 "+tries+"/3 次");
        new Thread(session, "P1-exchange").start();
    }

    // One codec and one socket per attempt. No late frame, error or timer
    // from an abandoned attempt may reach the next connection.
    private final class SppSession implements Runnable, Exchange.Port {
        final BtPipe link = new BtPipe();
        final Exchange codec = new Exchange(this,band,deviceName);
        final int number, profile;
        final String label;
        final long began = SystemClock.elapsedRealtime();
        volatile boolean queried, answered;
        SppSession(int n) {
            number=n;
            // Prefer the service that led to a frame, while retaining the standard fallback.
            profile=profileFor(n);
            label=BtPipe.profile(profile);
        }
        boolean owns() { return live() && !switching && pipe==link; }
        long elapsed() { return SystemClock.elapsedRealtime()-began; }

        @Override public void run() {
            if (!owns()) return;
            try {
                // Preserve the first two deadlines. The final standard attempt
                // gets the same allowance as CarPlay for slow radio firmware.
                link.connect(phone,number==3 ? 15000 : 8000,profile);
            } catch (IOException | RuntimeException e) {
                long ms=elapsed();
                String failure=link.failureNote(e);
                boolean terminal=BtPipe.terminal(e);
                long delay=link.retryDelayMs(e,profile,profileFor(number+1),number);
                link.close();
                later(() -> {
                    if (!owns()) return;
                    log(link.snapshot());
                    failed(failure,ms,terminal,delay);
                },0);
                return;
            }
            long ms=elapsed();
            later(() -> {
                if (!owns()) return;
                log(link.snapshot());
                note(label+" 已连接，耗时 "+ms+"ms，等待手机查询能力");
                later(() -> {
                    if (!owns() || queried || answered || grouping) return;
                    log("蓝牙交接 · 等待手机打开无线连接");
                    if (dialog!=null && dialog.isShowing())
                        dialog.setMessage("蓝牙已接通，请在手机上打开 CarLife 无线连接页并选择本车。");
                },4000);
                later(() -> {
                    if (!owns() || answered) return;
                    if (queried) error("已收到手机能力查询，车机应答超时");
                    else failed("9 秒未收到 CarLife 能力查询",elapsed(),false,normalDelay());
                },9000);
            },0);
            try {
                InputStream in=link.input();
                while (owns()) {
                    Wire.Frame frame=Wire.read(in);
                    if (!owns()) return;
                    if (frame.id==Wire.INFO_REQ) queried=true;
                    codec.read(frame);
                }
            } catch (IOException | RuntimeException e) {
                long duration=elapsed();
                String failure=link.failureNote(e);
                boolean terminal=BtPipe.terminal(e);
                later(() -> {
                    if (!owns()) return;
                    if (peer!=null) log("地址已确认，蓝牙协商通道结束");
                    else if (answered) error("已应答能力，蓝牙协商中断，"+failure);
                    else if (queried) error("收到手机能力查询，应答失败，"+failure);
                    else failed(failure,duration,terminal,normalDelay());
                },0);
            } finally { link.close(); }
        }

        private long normalDelay() { return number==1 ? 2000 : 5000; }

        private void failed(String reason,long duration,boolean terminal,long delay) {
            if (!owns()) return;
            pipe=null;
            link.close();
            log(label+" 第 "+number+" 次，"+duration+"ms，"+reason);
            if (terminal) { error(reason); return; }
            if (number>=3) {
                error("未完成蓝牙协商，尚未开始 Wi-Fi 搜索。请到「设置 → 连接方式 → 最近记录」查看详情");
                return;
            }
            if (delay<0) { error(reason); return; }
            String wait=delay==500 ? "500 毫秒" : (delay/1000)+" 秒";
            note(wait+"后尝试"+BtPipe.profile(profileFor(number+1)));
            later(Manual.this::connect,delay);
        }

        @Override public void send(byte[] data) throws IOException {
            if (!owns()) throw new EOFException();
            link.send(data);
        }
        @Override public void onInfo() {
            answered=true;
            later(() -> {
                if (!owns()) return;
                note("已应答无线能力 3，频段 " + band + "，等待目标查询");
                later(() -> { if (owns() && !grouping) error("手机未查询车机直连名称"); },9000);
            },0);
        }
        @Override public void onTarget() {
            later(() -> {
                if (!owns()) return;
                grouping=true;
                negotiatedPlus=profile==2;
                note("已回复车机直连名称，开始发现");
                radio.discover();
            },0);
        }
        @Override public void onStatus(int code) {
            later(() -> { if (owns()) log("手机状态 "+code); },0);
        }
        @Override public void onIp(String ip) {
            if (owns()) Manual.this.onIp(ip);
        }
    }

    @Override public void ready() {
        if (live() && grouping && timing.count() == 0) askIp();
    }

    private void scheduleIp() {
        tasks.removeCallbacks(ipTimer);
        tasks.postDelayed(ipTimer, timing.delay(SystemClock.uptimeMillis()));
    }

    private void askIp() {
        if (!live() || switching || peer != null || !grouping) return;
        final int number = timing.probe(SystemClock.uptimeMillis());
        if (number == 0) { error("未收到可用的直连地址，请检查手机端是否已连接"); return; }
        final BtPipe owner = pipe;
        final Exchange codec = exchange;
        note("已成组，正在获取手机地址，第 " + number + " 次");
        writer.execute(() -> {
            if (!live() || switching || peer != null || owner != pipe || !timing.canWrite(number)) return;
            try { codec.request(); }
            catch (IOException | RuntimeException e) {
                later(() -> {
                    if (!switching && owner == pipe && peer == null) error("蓝牙请求手机地址失败");
                },0);
            }
        });
        scheduleIp();
    }

    private void onIp(String ip) {
        later(() -> {
            if (switching || peer != null || timing.count() == 0) return;
            if (ip.isEmpty()) {
                log("手机地址暂为空");
                if (timing.empty()) scheduleIp();
                return;
            }
            if (!radio.accept(ip)) { log("地址与当前直连组不匹配"); return; }
            peer = ip;
            timing.finish();
            tasks.removeCallbacks(ipTimer);
            note("手机地址已通过直连接口校验");
            continueDirect();
        },0);
    }

    // Permission covers only this active round. A fresh tap on the home entry
    // (saved phone), Start or Retry replaces a second, late restore dialog.
    // The SPP callback and DirectRadio.accept above must both have succeeded.
    private void continueDirect() {
        if (!live() || switching || dialing || peer==null) return;
        if (!userStarted || !prepared || !visible(host) || host!=Legacy.host()
                || !preferred(host) || dialog==null || !dialog.isShowing()
                || dialog.card.getWindowVisibility()!=View.VISIBLE
                || !Legacy.idle() || !modeAvailableSafe() || !retry.current()
                || recordVersion!=Pairing131.version() || heldAtStart!=Legacy.paused()
                || (homeRecent && !Pairing131.currentRecent(host,phone,recordVersion))) {
            decision("stale");
            stop(true,null);
            return;
        }
        long wait=timing.focusDelay(SystemClock.elapsedRealtime(),
                dialog.card.hasWindowFocus() || host.hasWindowFocus());
        if (wait<0) {
            log("系统确认后窗口未恢复，已取消直连");
            decision("stale");
            stop(true,null);
            return;
        }
        if (wait>0) {
            if (!waitingForFocus) {
                waitingForFocus=true;
                log("等待系统确认窗口关闭");
            }
            later(this::continueDirect,wait);
            return;
        }
        if (!checkPhone(false)) return;
        if (waitingForFocus) log("直连窗口已恢复");
        userStarted=false;
        if (heldAtStart) {
            long id=Legacy.offer(peer);
            if (id<=0 || !Legacy.confirm(id)) {
                decision("stale");
                error("连接请求已过期");
                return;
            }
            approvedResume=true;
            decision("resume");
        }
        dial();
    }

    private void cancelDirect() {
        if (!live()) return;
        decision("cancel");
        stop(true,null);
    }

    private void dial() {
        try {
            if (!modeAvailable()) { error("已切换投屏模式，直连结束"); return; }
        } catch (RuntimeException e) { error("无法确认当前投屏模式"); return; }
        note("正在绑定直连接口，建立 CarLife 通道");
        boolean ok;
        dialing = true;
        GRANT.set(this);
        try { ok = Legacy.dial(peer); }
        finally { GRANT.remove(); }
        if (!ok || attempt == null) {
            dialing = attempt != null;
            // All six workers can finish before the legacy launch call returns.
            // Drain their queued reports first, retaining the original stop if uncertain.
            if (attempt!=null && !resumeRejected && attempt.getCount()==0 && bindings.portsFailed()) {
                CountDownLatch id=attempt;
                later(() -> {
                    if (id==attempt && !switching) error("原投屏服务未接受本轮直连");
                },0);
                return;
            }
            error(resumeRejected ? "恢复授权已失效" : "原投屏服务未接受本轮直连");
            return;
        }
        later(() -> { if (!hasFrame) error(hasVideo ? "已收到视频尺寸，等待首帧超时" : "投屏通道建立超时"); },35000);
    }

    public static boolean consume(String ip) {
        Manual m = GRANT.get();
        if (m == null || !m.live() || m.grantUsed || !m.dialing || !ip.equals(m.peer) || Legacy.paused()) return false;
        m.grantUsed = true;
        return true;
    }
    // Within the original synchronized dial, after the current phone was
    // claimed and before any workers start. Ordinary cold connections are unchanged.
    public static boolean afterClaim() {
        Manual m=GRANT.get();
        if (m==null || !m.live() || m.switching || !m.grantUsed || !m.dialing || m.attempt!=null) return false;
        if (!m.approvedResume) return true;
        int result=Legacy.resumeApproved();
        if (result==0) {
            m.resumeRejected=true;
            return false;
        }
        if (result==2) m.log("恢复前仍有手动停止标记");
        m.log("已恢复本轮无线握手");
        return true;
    }
    public static void published(CountDownLatch id) {
        CLEANUP.set(false);
        Manual m = GRANT.get();
        if (m != null && m.grantUsed && id != null) {
            DIRECT.put(id,Boolean.TRUE);
            m.attempt = id;
        }
    }
    public static void bind(Socket socket, SocketAddress target, CountDownLatch id) throws IOException {
        if (id == null || !DIRECT.containsKey(id)) return;
        Manual m = current;
        if (m == null || !m.live() || m.switching || m.attempt != id || !(target instanceof InetSocketAddress))
            throw new IOException("Expired P1 socket");
        InetSocketAddress dest = (InetSocketAddress)target;
        if (dest.getAddress() == null || !dest.getAddress().getHostAddress().equals(m.peer))
            throw new IOException("Mismatched P1 peer");
        int port=dest.getPort();
        DirectRadio.Binding trace=new DirectRadio.Binding();
        try {
            m.radio.bind(socket,m.peer,trace);
            if (m.switching || m.attempt!=id || !m.live()) {
                trace.step="会话检查";
                trace.reason="状态";
                throw new IOException("Expired P1 socket");
            }
            boolean first=m.bindings.result(port,true);
            if (first || trace.recovered()) m.later(() -> {
                if (m.attempt!=id) return;
                if (trace.recovered()) m.log(trace.recovery(port));
                if (first) m.log(trace.line(port));
            },0);
        } catch (IOException e) {
            m.bindings.result(port,false);
            m.later(() -> {
                if (m.attempt!=id) return;
                m.log("直连接口绑定失败，端口 " + port);
                m.log(trace.line(port));
            },0);
            throw e;
        }
    }
    // Called after installProjectionSocket, never on the raw Socket.connect edge.
    public static void registered(int port, CountDownLatch id, boolean installed) {
        Manual m = current;
        if (m == null || id == null || m.attempt != id) return;
        m.later(() -> {
            if (m.attempt != id) return;
            if (!installed) { m.log("通道登记失败"); return; }
            boolean first = m.connectedPorts.add(port);
            String line = "TCP " + port + (first ? " 已登记" : " 已重连") + " · " + m.connectedPorts.size() + "/6";
            // UI work can run after the control reply. Never replace a newer stage.
            if (m.hasVideo || m.hasFrame || m.versionSent) m.log(line);
            else if (m.connectedPorts.size()==6) {
                m.log(line);
                if (first && Legacy.ready(id)) m.note("通道已登记，等待协议应答");
            } else m.note(line);
        },0);
    }
    public static void channelError(CountDownLatch id,String channel,Exception error,Socket socket) {
        channelError(id,channel,error,socket,0);
    }
    public static void channelError(CountDownLatch id,String channel,Exception error,Socket socket,int step) {
        Manual m = current;
        if (m == null || id == null || m.attempt != id || !m.live()) return;
        String name = "Cmd".equals(channel) || "Video".equals(channel) || "Media".equals(channel)
                || "TTS".equals(channel) || "VR".equals(channel) || "Touch".equals(channel) ? channel : "其他";
        String type = error instanceof SocketTimeoutException ? "超时" : error instanceof ConnectException ? "拒绝" :
                error instanceof NoRouteToHostException ? "无路由" : error instanceof SecurityException ? "权限" :
                error instanceof SocketException ? "套接字" : error instanceof IOException ? "读写" : "其他";
        String stage = socket != null && socket.isConnected() ? "连接后" : "连接前";
        final String detail=Stage131.detail(channel,error,step);
        m.later(() -> {
            if (m.attempt!=id) return;
            m.log("通道异常 · "+name+" · "+stage+" · "+type);
            if(detail!=null) m.log(detail);
            if (m.bindings.failed(name,step)) m.checkBindings(id,0);
        },0);
    }
    // The worker posts its error before closing and counting down. Never block the
    // UI, end a partially connected attempt, or steal a replacement touch socket.
    private void checkBindings(CountDownLatch id,int checks) {
        later(() -> {
            if (attempt!=id || switching || !dialing || hasVideo || hasFrame || versionSent ||
                    !connectedPorts.isEmpty() || !bindings.allFailed() || Legacy.ready(id)) return;
            if (id.getCount()!=0) {
                if (checks<5) checkBindings(id,checks+1);
                return;
            }
            error("六路直连接口绑定均失败，请查看直连记录");
        },150);
    }

    // Observe the existing HU version message only. Do not resend or log its contents.
    public static void versionDispatch(boolean ok) {
        if (!ok) protocol("版本请求未能派发",false);
    }
    public static void versionMissing(android.os.Message msg) {
        if (msg != null && msg.what == 0x18001) protocol("版本请求缺少控制通道",false);
    }
    public static void versionWrite(android.os.Message msg, int bytes) {
        if (msg != null && msg.what == 0x18001)
            protocol(bytes > 0 ? "版本请求已写入控制通道" : "版本请求写入失败",bytes > 0);
    }
    private static void protocol(String line,boolean sent) {
        Manual m=current;
        if (m==null || !m.live() || !m.dialing || m.attempt==null || m.hasFrame) return;
        CountDownLatch id=m.attempt;
        m.later(() -> {
            if (m.attempt!=id || !Legacy.ready(id)) return;
            if (sent) m.versionSent=true;
            if (m.hasVideo || m.hasFrame) m.log(line);
            else m.note(line);
        },0);
    }
    public static void video(CountDownLatch id) {
        Manual m = current;
        if (m != null && id != null && id == m.attempt) m.later(() -> {
            if (!m.hasVideo) { m.hasVideo = true; m.note("收到视频尺寸，等待首帧"); }
        },0);
    }
    public static void frame() {
        Manual m = current;
        if (m != null && m.dialing && m.attempt != null && !m.hasFrame) m.later(() -> {
            if (!m.hasFrame && !m.switching) {
                m.hasFrame = true;
                m.log("首帧已提交显示");
                m.dismiss();
                if (m.rememberPhone) {
                    Context app=m.host.getApplicationContext();
                    BluetoothDevice target=m.phone;
                    boolean plus=m.negotiatedPlus;
                    long revision=m.recordVersion;
                    new Thread(()->Pairing131.remember(app,target,plus,revision),"CarLife-choice").start();
                }
            }
        },0);
    }
    public static void switched() {
        Spp133.invalidate();
        Manual m = current;
        if (m != null) {
            m.switching = true;
            m.endFromLegacy(false,null,"切换或取消");
        }
    }
    public static void lost() {
        Manual m = current;
        if (m != null && m.live() && m.dialing && !m.switching) {
            CLEANUP.set(true);
            m.endFromLegacy(false,m.hasFrame ? null : "投屏通道已断开","投屏通道断开");
        }
    }
    // The original cleanup may finish before WifiP2pManager does. Only restore
    // an idle listener after the same round closes and no switch won the race.
    public static void resumeListener(boolean dialing) {
        Manual m = current;
        if (m == null) Legacy.restore(dialing);
        else if (m.disposed && !m.switching && !dialing) m.resumeAfterClose = true;
    }

    // Capture before cancel(): the framework can deliver a failure synchronously,
    // before the original service has even created its stop worker.
    static void stopping() {
        Spp133.invalidate();
        Manual m = current;
        stoppingRound = m;
        if (m != null) m.switching = true;
    }

    // Called only by the existing CarLife-module-stop worker. The main looper
    // owns P2P callbacks and must never block on a latch or a sleep.
    public static void awaitRadioCleanup(Context service, java.util.concurrent.atomic.AtomicBoolean clean) {
        Manual m = stoppingRound;
        stoppingRound = null;
        if (m == null) m = current;
        if (m != null) {
            m.switching = true;
            if (!m.disposed) m.endFromLegacy(false,null,"切换或取消");
            long until = m.releaseDeadline;
            long remaining = until == 0 ? 3000 : Math.max(0,until - SystemClock.uptimeMillis());
            boolean complete = m.released.getCount() == 0;
            try {
                if (!complete && Looper.myLooper() != Looper.getMainLooper())
                    complete = m.released.await(remaining,java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            if (!complete || m.unconfirmed) clean.set(false);
            if (!complete) SwitchLog.mark(service,"LIFE_TIMEOUT");
        }
        SwitchLog.mark(service,clean.get() ? "ANDROID_RELEASE" : "ANDROID_FAILED");
    }

    public static boolean takeCleanup(int mode) {
        return CLEANUP.getAndSet(false) && mode == 5;
    }
    public static void destroyed(Activity host) {
        if (Legacy.host()==null || Legacy.host()==host) HotspotPeer142.stop();
        Spp133.invalidate();
        Manual m = current;
        if (m != null && m.host == host) m.endFromLegacy(true,null,"宿主退出");
    }

    private void endFromLegacy(boolean restore,String reason,String source) {
        if (Looper.myLooper() == Looper.getMainLooper()) stop(restore,reason,source);
        else UI.post(() -> stop(restore,reason,source));
    }
    @Override public void error(String reason) { stop(true,reason); }
    private void dismiss() {
        if (dialog != null) {
            try { dialog.dismiss(); } catch (RuntimeException ignored) {}
            dialog = null;
        }
    }
    private void stop(boolean restore,String reason) { stop(restore,reason,"手动停止"); }
    private void stop(boolean restore,String reason,String source) {
        if (!live()) return;
        // The engine's waiter may deliver a disconnect before our deferred check.
        // Keep that cleanup path, but carry the accurate cause onto the main thread.
        if (("投屏通道已断开".equals(reason) || "原投屏服务未接受本轮直连".equals(reason)) &&
                !switching && dialing && !hasVideo && !hasFrame &&
                !versionSent && connectedPorts.isEmpty() && attempt!=null && attempt.getCount()==0 &&
                bindings.allFailed()) reason="六路直连接口绑定均失败，请查看直连记录";
        releaseDeadline = SystemClock.uptimeMillis()+3000;
        disposed = true;
        timing.finish();
        if (wifi!=null) wifi.cancel();
        if (hotspotQuestion!=null) { hotspotQuestion.dismiss(); hotspotQuestion=null; }
        tasks.removeCallbacksAndMessages(null);
        dismiss();
        writer.shutdownNow();
        BtPipe p = pipe;
        if (p != null) {
            p.close();
            SwitchLog.mark(host,"BT_LIFE_CLOSED");
            log("蓝牙交接 · 已停止串口");
        }
        log(reason == null ? "本轮结束 · "+source : "停止 · " + reason);
        if (lock != null) {
            SwitchLog.mark(host,"LIFE_CLOSING");
            log("切换 · 等待释放无线资源");
        }
        radio.close(() -> finishClose(restore));
        if (!switching && reason != null && visible(host)) {
            String detail = reason.startsWith("请先开启车机 Wi-Fi")
                    ? "请先在车机系统中关闭热点、打开 Wi-Fi，再点「Wi-Fi 直连」。" : reason;
            Panel fail=new Panel(host).setTitle("直连未完成").setMessage(detail + "\n\n上一步 · " + stage);
            if (reason.startsWith("请允许修改系统设置")) {
                fail.setNegativeButton("取消",null).setPositiveButton("去授权",(d,w)->{
                    try {
                        host.startActivity(new android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            android.net.Uri.parse("package:"+host.getPackageName())));
                    } catch (RuntimeException e) { toast(host,"请在车机设置中允许修改系统设置"); }
                });
            } else if (prepared && !dialing && !hasFrame && retry.current() && Spp133.transientFailure(reason)) {
                retryPanel=fail;
                fail.setMessage(detail + "\n请在手机上打开 CarLife 无线连接页，确认系统邀请。无需提前手动直连。"
                        + "\n\n上一步 · " + stage);
                fail.setNegativeButton("取消",(d,w)->retry.consume())
                        .setOnCancelListener(d->retry.consume())
                        .setPositiveButton("释放中",(d,w)->retryPhone());
                updateRetry();
            } else fail.setPositiveButton("知道了",null);
            fail.show();
        }
    }

    private void finishClose(boolean restore) {
        if (current != this || released.getCount() == 0) return;
        try {
            try { if (lock != null) lock.release(); } catch (IOException ignored) {}
            try { if (lockFile != null) lockFile.close(); } catch (IOException ignored) {}
            if (lock != null && lock.isValid()) {
                unconfirmed = true;
                SwitchLog.mark(host,"LIFE_TIMEOUT");
                log("切换 · 清理超时");
            } else if (lock != null) {
                SwitchLog.mark(host,"LIFE_UNLOCK");
                log("切换 · 已释放无线锁");
            }
        } finally {
            current = null;
            released.countDown();
        }
        if (prepared && !switching && (restore || resumeAfterClose)) {
            boolean stopTransport = restore && dialing;
            if (stopTransport) CLEANUP.set(true);
            Legacy.restore(stopTransport);
        }
        updateRetry();
        if (chooseAfterClose && !switching && !unconfirmed && !preservedGroup
                && visible(host) && Legacy.host()==host && preferred(host) && Legacy.idle()
                && modeAvailableSafe() && retry.consume()) select(DIRECT_CHOICE);
    }

    private boolean retryReady() {
        return released.getCount()==0 && !unconfirmed && !preservedGroup && !switching
                && !active() && retry.current();
    }
    private void updateRetry() {
        if (retryPanel==null || !visible(host)) return;
        boolean ready=retryReady();
        TextView button=retryPanel.ok;
        button.setEnabled(ready);
        button.setAlpha(ready ? 1f : 0.55f);
        button.setText(ready ? "重试直连" : released.getCount()!=0 ? "释放中" : "请重新选机");
        if (!ready && released.getCount()==0)
            retryPanel.setMessage("无线状态已变化或释放未确认。请检查系统直连状态后，重新选择手机。");
    }

    // A tap starts an entirely new round, including the wireless lock, normal
    // hotspot check and resume authorization. Never resurrect the old channel.
    private void retryPhone() {
        if (!retryReady() || !visible(host) || Legacy.host()!=host || !preferred(host)
                || !Legacy.idle() || !modeAvailableSafe()
                || host.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION")!=PackageManager.PERMISSION_GRANTED
                || (Build.VERSION.SDK_INT>=31 && host.checkSelfPermission("android.permission.BLUETOOTH_CONNECT")!=PackageManager.PERMISSION_GRANTED)
                || Pairing131.state(host,phone)!=Pairing131.OK || recordVersion!=Pairing131.version()
                || !retry.consume()) {
            toast(host,"连接状态或权限已变化，请重新选择手机");
            return;
        }
        Manual next=new Manual(host,phone,useFive(host)?1:0,fallback(host));
        next.manualRetry=true;
        next.userStarted=true;
        next.homeRecent=homeRecent;
        decision("retry");
        next.rememberPhone=rememberPhone;
        next.knownPhone=knownPhone;
        next.preferPlus=preferPlus;
        current=next;
        next.begin();
    }
}
