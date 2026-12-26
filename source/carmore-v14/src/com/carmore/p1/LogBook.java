// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.*;
import java.nio.channels.FileLock;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/** Offline view of the original CarLife journal and the separate cross-process switch log. */
final class LogBook {
    private static final int MAX_BYTES=256*1024;
    private static final Pattern ENTRY=Pattern.compile("([0-9]{1,15}) ([0-9]{1,15}) (.{1,1800})");
    private static final Pattern DIRECT=Pattern.compile(SessionReport.ROUND+" \\+([0-9]{1,15})ms (.{1,360})");
    private static final Pattern GROUP=Pattern.compile("直连已成组，车机为(组主|客户端)，接口 ([^，]+)(，[0-9]{4,5} MHz)?");
    private static final String PROFILE="(?:标准 SPP|百度 SPP\\+)";
    private static final String FAILURE="(?:创建串口|配对检查|检查蓝牙状态|RFCOMM 连接|取得输入流|取得输出流|读取串口|串口写入) · "
            +"(?:蓝牙权限不足|车机蓝牙系统串口服务不可用|手机已不在配对列表|超时|蓝牙服务发现失败|连接被拒绝|连接关闭或未应答|蓝牙已关闭|连接被中止|I/O 异常|系统异常)";
    private static final Pattern STEP=Pattern.compile(
            "连接已配对手机的蓝牙 SPP，第 [1-3] 次|蓝牙已连接，等待手机查询能力|"+
            "本轮开始|本轮结束(?: · (?:手动停止|切换或取消|切换模式|宿主退出|投屏通道断开|取消恢复))?"
            +"|正在检查车机 Wi-Fi 直连|Wi-Fi 直连预检通过，已取得车机名称|系统暂未提供 P2P 名称，本次使用手动确认的设备名"
            +"|连接"+PROFILE+"，第 [1-3]/3 次|(?:[25] 秒|500 毫秒)后尝试"+PROFILE
            +"|等待系统确认窗口关闭|直连窗口已恢复|系统确认后窗口未恢复，已取消直连"
            +"|(?:已配对|配对未确认)，搜索(?:未开启|未知|已请求停止|停止未确认|状态不可读)，服务缓存 (?:未知|标准及扩展|标准|扩展|未见串口)"
            +"|"+PROFILE+" 已连接，耗时 [0-9]{1,10}ms，等待手机查询能力"
            +"|"+PROFILE+" 第 [1-3] 次，[0-9]{1,10}ms，(?:"+FAILURE+"|9 秒未收到 CarLife 能力查询)"
            +"|已应答无线能力 [23]，频段 [01]，等待目标查询|已回复车机直连名称，开始发现|手机状态 -?[0-9]{1,10}"
            +"|等待手机发起 Wi-Fi 直连，第 [1-9] 次发现|已成组，正在获取手机地址，第 [1-5] 次"
            +"|手机地址暂为空|地址与当前直连组不匹配|手机地址已通过直连接口校验|地址已确认，蓝牙协商通道结束"
            +"|TCP (?:7240|8240|9240|9241|9242|9340) 已(?:连接|重连|登记) · [1-6]/6(?:，等待视频)?"
            +"|收到视频尺寸，等待首帧|首帧已提交显示");
    private static final Pattern ERROR=Pattern.compile(
            "(?:已应答能力，蓝牙协商中断，|收到手机能力查询，应答失败，)?"+FAILURE+
            "|直连发现失败，系统返回 -?[0-9]{1,5}");
    private static final String[] REASONS={
        "手机配对已失效","无法确认蓝牙配对",
        "手机未接通 SPP","请先结束 CarPlay、USB 或已有的无线连接","无线准备失败","热点切换未完成","车机直连名称变更",
        "已收到手机能力查询，车机应答超时","未完成蓝牙协商","手机未查询车机直连名称","未收到可用的直连地址",
        "蓝牙请求手机地址失败","无线连接已暂停","连接请求已过期","等待确认超时","已切换投屏模式","无法确认当前投屏模式","恢复授权已失效",
        "原投屏服务未接受本轮直连","已收到视频尺寸，等待首帧超时","投屏通道建立超时","投屏通道已断开",
        "Wi-Fi 直连权限不足","Wi-Fi 直连系统服务异常","已有直连会话或上次直连正在退出","车机不支持本版 Wi-Fi 直连",
        "请先开启车机 Wi-Fi","请允许附近 Wi-Fi 设备权限","请允许车机应用使用精确位置","请开启车机定位开关",
        "Wi-Fi 直连系统通道已关闭","Wi-Fi 直连初始化失败","未取得车机 P2P 设备名","车机 Wi-Fi 直连已关闭",
        "车机 P2P 设备名已变化","车机 Wi-Fi 直连尚未就绪","直连成组超时","读取 Wi-Fi 直连组信息超时",
        "车机可能已有其他 Wi-Fi 直连组","Wi-Fi 直连已断开","直连组内存在多个设备","直连组或接口发生变化"
    };

    // Always rebuild printable fields from bounded known tokens. Never copy the
    // Android model, the Wi-Fi name, stack frames, USB ids or arbitrary metadata.
    private static String safeStep(String text) {
        if(STEP.matcher(text).matches() || SessionReport.isSwitchStep(text) || SessionReport.isHandshakeStep(text)
                || SessionReport.isRadioStep(text) || SessionReport.isDial(text)
                || SessionReport.isBindingStep(text)) return text;
        Matcher group=GROUP.matcher(text);
        if(group.matches()) {
            String iface=group.group(2);
            if(!iface.matches("(?:p2p|wlan|p2p-wlan)[0-9]{1,2}(?:-[0-9]{1,2})?")) iface="已隐藏";
            return "直连已成组，车机为"+group.group(1)+"，接口 "+iface+(group.group(3)==null?"":group.group(3));
        }
        if(text.startsWith("停止 · ")) {
            String detail=text.substring("停止 · ".length());
            if(ERROR.matcher(detail).matches() || SessionReport.isRadioFailure(detail)) return text;
            for(String s:REASONS) if(detail.startsWith(s)) return "停止 · "+s;
            return "停止 · 其他原因";
        }
        return null;
    }

    private static final Pattern CORE=Pattern.compile(
            "直连前检查 · (?:连接占用|未配对|蓝牙未开启|系统权限待授予|无法读取蓝牙|无线清理中)|"+
            "(?:connection attempt|local channels ready|automatic reconnect|connection screen reset|session ended|cleanup started: transport) mode=-?[0-9]{1,4}(?: (?:ageMs|attempt|retryDelayMs|skippedDelayMs)=[0-9]{1,12}| manualHold=true){0,3}"
            +"|cleanup (?:started|completed): decoder|phone (?:protocol matchStatus=-?[0-9]{1,6}|info parsed|video size reply|sent MD_EXIT)"
            +"|decoder ready \\(callback or fallback\\)|audio cleanup tracks=[0-9]+ released=[0-9]+"
            +"|video (?:request|reply|decoded)=[0-9]{1,5}x[0-9]{1,5}(?: invalid fallback)?"
            +"|video window=[0-9]+x[0-9]+ usable=[0-9]+x[0-9]+ encoded=[0-9]+x[0-9]+ content=[0-9]+x[0-9]+ offset=-?[0-9]+,-?[0-9]+"
            +"|(?:wifi link|android[.]net[.]wifi[.]WIFI_AP_STATE_CHANGED) state=(?:-?[0-9]+|CONNECTED|DISCONNECTED|CONNECTING|DISCONNECTING|UNKNOWN)"
            +"|android[.]net[.]wifi[.]WIFI_STATE_CHANGED state=(?:-1|[0-4])"
            +"|wireless tap action=(?:hotspot|retry|manual|confirm|wait) target=(?:discovery|last|typed|request|none)"
            +"|direct142 action=(?:recent|picker|confirm|retry|resume|stale|cancel|forgot)|peer142 action=(?:armed|request|unknown|unavailable|known|auto|stale|confirm|saved|clear|stop|multi|network)"
            +"|hotspot140 action=(?:choice|current|open|busy|p2p|unknown|ready|failed|cancel|waiting|started)|hotspot141 action=(?:auto|client|held|off|busy|waiting|started|failed|cancel|unknown|ready|p2p)|home141 source=(?:home|setting) mode=(?:usb|hotspot|direct|busy)"
            +"|wireless retry failed stage=(?:address|channels)(?: exceptions=[0-9]+ first=(?:Cmd|Video|Media|TTS|VR|Touch|other|none) error=(?:timeout|unreachable|connect|permission|other|none))?"
            +"|session checkpoint ageMs=[0-9]+ mode=-?[0-9]+ backgroundVideoPaused=(?:true|false) controlOrMediaRecent60s=(?:true|false)");
    private static final Pattern FIELD=Pattern.compile(
            "(?:session|phase|mode|ageMs|javaKiB|nativeKiB|threads|fds|tracks|playing|unknown|codec|videoThreads|sender|page|channels|touchMerged|touchPeak|touchPressure|downSeen|downBlocked|downMaxMs|usb6Count|usb6LockMs|usb6WriteMs|usb6Errors|idleMs|check|queued|released|spanMs|gapMs|stop|release|role|stream|usage|setting|capability|tracks|inMax|outMax|readBlock|startBudgetMs|at|end|sentMs|replyMs|infoMs|sizeMs|videoMs|ch|size|done|request|rc|callMs|timeoutMs|inPackets|outPackets|present|permission|reason|IN|OUT)"
            +"=(?:-?[0-9]{1,12}|live|idle|unknown|first-video|close|true|false|yes|no|ok|failed|timeout|dual|single|single-media|single-speech|dual-media|dual-vr|dual-tts|bluetooth|dedicated|negative|manual-exit|manual-retry|first-header-timeout|version-timeout|io-error|media|tts|vr|off|on)");
    private static final Pattern PREFIX=Pattern.compile("health123|video12[13]|audio122|usb123");
    private static final Pattern WORD=Pattern.compile("#[0-9]{1,8}|open|stages|failed|IN|OUT|header|body|payload|summary|after|release|input-unavailable|consecutive>10|no-output|growing-gap");
    private static final Pattern STALL=Pattern.compile("main thread stalled ageMs=[0-9]{1,12}");
    private static final Pattern START=Pattern.compile("engine started version=[0-9]{1,6} sdk=[0-9]{1,3}");
    private static final String[] KIND={"USB permission granted","USB permission denied","USB permission declined","AOA accessory enumerated",
        "AOA data interface ready"};
    private static String general(String text) {
        if(CORE.matcher(text).matches()) return text;
        if(START.matcher(text).matches() || text.equals("引擎启动")) return "引擎启动";
        String failure=SessionReport.socketEvent(text);
        if(failure!=null) return failure;
        int stack=text.indexOf(" | ");
        String first=stack<0 ? text : text.substring(0,stack);
        if(STALL.matcher(first).matches()) return first;
        for(String kind:KIND) if(text.startsWith(kind)) return kind;
        int pos=text.indexOf(' ');
        if(pos<1 || pos>10 || !PREFIX.matcher(text.substring(0,pos)).matches()) return null;
        StringBuilder out=new StringBuilder(text.substring(0,pos));
        for(String token:text.substring(pos+1).split(" ")) {
            if(token.length()<=48 && (FIELD.matcher(token).matches()||WORD.matcher(token).matches()))
                out.append(' ').append(token);
        }
        return out.length()>pos ? out.toString() : null;
    }

    static final class Snapshot {
        byte[][] data=new byte[2][];
        byte[][] switches=new byte[2][];
        boolean incomplete;
    }
    // Called only on the existing diagnostic writer queue, after pending batches.
    static Snapshot capture(File root) {
        Snapshot result=new Snapshot();
        copyLogs(result,new File(root,"android-connection-log"),result.data,MAX_BYTES);
        SwitchJournal.capture(root,result);
        return result;
    }
    private static void copyLogs(Snapshot result,File dir,byte[][] destination,int limit) {
        for(int i=0;i<2;i++) {
            File f=new File(dir,i==0?"previous.log":"current.log");
            try {
                if(!f.exists()) continue;
                long n=f.length();
                if(n<0 || n>limit) {result.incomplete=true;continue;}
                try(DataInputStream in=new DataInputStream(new FileInputStream(f))) {
                    byte[] content=new byte[(int)n];
                    in.readFully(content);
                    destination[i]=content;
                }
            } catch(IOException|SecurityException ex) { result.incomplete=true; }
        }
    }

    // Kept independent of Android so the on-disk format and file locks can be
    // exercised by separate JVMs. This lock is never used for radio ownership.
    static final class SwitchJournal {
        static final String DIRECTORY="projection-switch-log";
        static final int LIMIT=16*1024;
        private static final Pattern ROW=Pattern.compile("([0-9]{1,15}) ([0-9]{1,15}) ([A-Z_]{1,24})");
        static String label(String code) {
            if(code==null || code.length()>24) return null;
            switch(code) {
                case "APPLE_START": return "请求切换到 CarPlay";
                case "APPLE_STOP": return "请求停止 CarPlay";
                case "APPLE_RELEASE": return "CarPlay 释放无线资源";
                case "APPLE_TIMEOUT": return "CarPlay 切换超时";
                case "APPLE_BUSY": return "CarPlay 无线资源占用";
                case "APPLE_WAIT": return "CarPlay 等待无线资源";
                case "APPLE_IDLE": return "检查时 CarPlay 已空闲";
                case "BT_APPLE_PREFERRED": return "使用指定 iPhone";
                case "BT_APPLE_AUTO": return "按苹果规则选择手机";
                case "BT_APPLE_FILTER": return "自动选择已排除近期 CarLife 手机";
                case "BT_APPLE_STALE": return "指定 iPhone 已不在配对列表";
                case "BT_APPLE_BONDED": return "已确认 CarPlay 配对";
                case "BT_LIFE_BONDED": return "已确认 CarLife 配对";
                case "BT_LIFE_CLOSED": return "已停止 CarLife 串口";
                case "BT_LIFE_CHANGED": return "所选手机配对失效";
                case "BT_APPLE_RELEASE": return "已执行 CarPlay 蓝牙释放";
                case "ANDROID_START": return "请求切换到 CarLife";
                case "ANDROID_STOP": return "请求停止 CarLife";
                case "ANDROID_RELEASE": return "CarLife 服务确认停止";
                case "ANDROID_READY": return "放行 CarLife 引擎";
                case "ANDROID_FAILED": return "CarLife 停止未确认";
                case "ANDROID_TIMEOUT": return "CarLife 切换超时";
                case "ANDROID_BUSY": return "CarLife 无线资源占用";
                case "ANDROID_WAIT": return "CarLife 等待无线资源";
                case "LIFE_LOCK": return "直连已取得无线锁";
                case "LIFE_BUSY": return "直连无线资源正在使用";
                case "LIFE_CLOSING": return "直连等待释放无线资源";
                case "LIFE_UNLOCK": return "直连已释放无线锁";
                case "LIFE_TIMEOUT": return "直连清理超时";
                case "LIFE_PRESERVED": return "直连组已保留";
                case "LIFE_REMOVED": return "直连组已释放";
                case "LIFE_EMPTY": return "未发现直连组";
                case "LIFE_UNKNOWN": return "直连组释放未确认";
                case "LIFE_RETRY": return "直连组释放重试";
                default: return null;
            }
        }
        static void append(File root,long wall,long boot,String code) {
            if(root==null || label(code)==null || wall<0 || boot<0
                    || wall>999999999999999L || boot>999999999999999L) return;
            try {
                access(root,(wall+" "+boot+" "+code+"\n").getBytes("US-ASCII"),null);
            } catch(IOException|RuntimeException ignored) {
                // A full volume or a busy diagnostic file must not disrupt a switch.
            }
        }
        static void capture(File root,Snapshot snapshot) {
            try { access(root,null,snapshot); }
            catch(IOException|RuntimeException ignored) { snapshot.incomplete=true; }
        }
        // Serialize same-process readers/writers before opening the lock file.
        // A process closing another descriptor could otherwise drop a POSIX lock.
        private static synchronized void access(File root,byte[] row,Snapshot snapshot) throws IOException {
            File dir=new File(root,DIRECTORY);
            if(!dir.isDirectory()) {
                if(snapshot!=null && !dir.exists()) return; // previous versions
                if(!dir.mkdirs() && !dir.isDirectory()) throw new IOException();
            }
            try(RandomAccessFile guard=new RandomAccessFile(new File(dir,"journal.lock"),"rw")) {
                FileLock lock=guard.getChannel().tryLock();
                // A suspended peer must not stall the legacy export queue.
                int retries=snapshot==null ? 40 : 10;
                while(lock==null && retries-->0) {
                    try { Thread.sleep(5); }
                    catch(InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedIOException();
                    }
                    lock=guard.getChannel().tryLock();
                }
                if(lock==null) throw new IOException();
                try {
                    if(snapshot!=null) copyLogs(snapshot,dir,snapshot.switches,LIMIT);
                    else writeRow(dir,row);
                } finally {lock.release();}
            }
        }
        private static void writeRow(File dir,byte[] row) throws IOException {
            File current=new File(dir,"current.log");
            long size=current.length();
            if(size>LIMIT) {
                // Do not rotate an oversized or damaged file into the good backup.
                try(RandomAccessFile damaged=new RandomAccessFile(current,"rw")) { damaged.setLength(0); }
            } else if(size+row.length+1>LIMIT && !current.renameTo(new File(dir,"previous.log"))) {
                throw new IOException();
            }
            try(RandomAccessFile out=new RandomAccessFile(current,"rw")) {
                long end=out.length();
                if(end>0) {
                    out.seek(end-1);
                    if(out.read()!='\n') out.write('\n'); // isolate an interrupted write
                }
                out.write(row);
            }
        }
    }

    private static final class Session {
        final String label;
        final long first;
        long last=-1;
        long dialBoot=-1, dialOffset=-1;
        boolean closed;
        final List<String> steps=new ArrayList<>();
        String analysis;
        Session(String key,long time) { label=key;first=time; }
        void engine(String text,long boot) {
            if(closed || dialBoot<0 || boot<dialBoot) return;
            if(text.startsWith("session ended mode=") || text.startsWith("connection screen reset mode=")
                    || text.startsWith("cleanup started: transport mode=")
                    || (text.startsWith("connection attempt mode=") && !text.equals("connection attempt mode=5"))
                    || (text.startsWith("local channels ready mode=") && !text.equals("local channels ready mode=5"))) {
                dialBoot=-1;
                return;
            }
            String event=SessionReport.engineEvent(text);
            if(event!=null) {
                // Legacy messages don't carry a round number. Use elapsed time
                // from the direct dial marker; wall clocks can change in a car.
                long at=dialOffset+(boot-dialBoot);
                if(at<=999999999999999L) steps.add(label+" +"+at+"ms "+event);
            }
        }
        void append(StringBuilder out,boolean detail) {
            out.append(label);
            if(first>0) out.append(" · ").append(stamp(first));
            out.append('\n').append(analysis).append('\n');
            if(detail) for(String line:steps) out.append(line).append('\n');
        }
    }
    private static String stamp(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z",Locale.US).format(new Date(millis));
    }
    private final List<Session> sessions=new ArrayList<>();
    private final StringBuilder events=new StringBuilder();
    private final StringBuilder switches=new StringBuilder();
    private final int sdk;
    // Keep aggregate counts only. Never retain rejected text or reason details.
    private int hiddenDirect,hiddenEngine,hiddenSwitch,malformed;
    private boolean incomplete,ram;
    private long uptime=-1;
    private Session current;
    private LogBook(int api) { sdk=api; }

    static LogBook parse(Snapshot snap,List<String> memory,int sdk) throws IOException {
        LogBook result=new LogBook(sdk);
        result.incomplete=snap.incomplete;
        for(byte[] content:snap.data) if(content!=null) {
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(content),"UTF-8"))) {
                String line;
                while((line=in.readLine())!=null) result.read(line);
            }
        }
        for(byte[] content:snap.switches) if(content!=null) result.readSwitches(content);
        // Fallback for a full volume, unavailable service or an unfinished last batch.
        if(!memory.isEmpty()) result.merge(memory);
        for(Session s:result.sessions) s.analysis=SessionReport.summarize(s.steps);
        return result;
    }

    private void readSwitches(byte[] content) throws IOException {
        SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.US);
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new ByteArrayInputStream(content),"US-ASCII"))) {
            String line;
            while((line=reader.readLine())!=null) {
                Matcher row=SwitchJournal.ROW.matcher(line);
                if(!row.matches()) {hiddenSwitch++;continue;}
                String code=row.group(3), label=SwitchJournal.label(code);
                if(label==null) {hiddenSwitch++;continue;}
                switches.append(fmt.format(new Date(Long.parseLong(row.group(1))))).append("  ")
                        .append(Long.parseLong(row.group(2))).append("  ").append(code).append("  ").append(label).append('\n');
            }
        }
    }

    private void read(String line) {
        if(line.length()>1900) {malformed++;return;}
        Matcher entry=ENTRY.matcher(line);
        if(!entry.matches()) {malformed++;return;}
        long clock=Long.parseLong(entry.group(1)), boot=Long.parseLong(entry.group(2));
        if(boot<uptime || entry.group(3).startsWith("engine started ") || entry.group(3).equals("引擎启动")) current=null;
        uptime=boot;
        String message=entry.group(3);
        String safe=direct(message,clock);
        if(safe==null) {
            safe=general(message);
            if(safe!=null && current!=null) current.engine(safe,boot);
        }
        if(safe==null) {
            if(message.startsWith("P1") || message.startsWith("V1.4 ")) hiddenDirect++;
            else hiddenEngine++;
            return;
        }
        events.append(clock).append(' ').append(boot).append(' ').append(safe).append('\n');
    }
    private String direct(String message,long clock) {
        Matcher event=DIRECT.matcher(message);
        if(!event.matches()) return null;
        String id=event.group(1), text=safeStep(event.group(3));
        if(text==null) return null;
        long at=Long.parseLong(event.group(2));
        if(current==null || !id.equals(current.label) || (current.closed && !SessionReport.isCleanupStep(text))
                || at<current.last || text.equals("本轮开始")){
            current=new Session(id,clock);
            sessions.add(current);
        }
        String safe=id+" +"+at+"ms "+text;
        current.steps.add(safe);
        current.last=at;
        if(SessionReport.isDial(text)) {
            current.dialBoot=uptime;
            current.dialOffset=at;
        }
        current.closed|=text.startsWith("本轮结束") || text.startsWith("停止 · ");
        return safe;
    }
    private void merge(List<String> memory) {
        // The in-memory copy lives only in this process. It can fill a dropped
        // batch in the middle, even if several events occurred in the same ms.
        LogBook tail=new LogBook(sdk);
        for(String text:memory) tail.direct(text,0);
        Session live=tail.current;
        if(live==null) return;
        if(current==null || !current.label.equals(live.label)) {
            sessions.add(live);
            for(String line:live.steps) recover(line);
            return;
        }
        int cursor=0;
        for(String line:live.steps) {
            long at=offset(line);
            while(cursor<current.steps.size() && offset(current.steps.get(cursor))<at) cursor++;
            int match=cursor;
            while(match<current.steps.size() && offset(current.steps.get(match))==at
                    && !line.equals(current.steps.get(match))) match++;
            if(match<current.steps.size() && line.equals(current.steps.get(match))) cursor=match+1;
            else {
                current.steps.add(cursor++,line);
                recover(line);
            }
        }
    }
    private static long offset(String line) {
        int index=line.indexOf(" +")+2;
        return Long.parseLong(line.substring(index,line.indexOf("ms ",index)));
    }
    private void recover(String safe) {
        events.append("- - ").append(safe).append('\n');
        ram=true;
    }
    int count(){return sessions.size();}
    boolean empty(){return events.length()==0 && switches.length()==0;}
    String title(int newest){return sessions.get(count()-1-newest).label;}
    String one(int newest) {
        StringBuilder out=new StringBuilder();
        sessions.get(count()-1-newest).append(out,true);
        return out.toString();
    }
    String notice() {
        return (incomplete?"私有记录读取不完整。\n":"")+(ram?"含本次运行内存记录，部分事件可能未写入磁盘。\n":"");
    }
    private String header() {
        return "CarMore · CarLife 连接分析 | CarMore V1.4 (144) | Android SDK "+sdk+"\n导出时间 "+stamp(System.currentTimeMillis())+
            "\n时间以车机为准，首帧指提交显示。通告频段不代表实际信道。\n"+
            "TCP 数量仅统计端口。本地通道就绪由引擎记录，手机协议应答单独列出。\n"+notice();
    }
    String singleReport(int newest) {return header()+"\n"+one(newest);}
    String full() {
        StringBuilder out=new StringBuilder(header());
        int excluded=hiddenDirect+hiddenEngine+hiddenSwitch+malformed;
        out.append("保留范围内的直连轮次 ").append(count()).append("，未识别或已隐藏事件 ").append(excluded).append(" 条\n");
        if(excluded>0) out.append("已隐藏分类 · 直连 ").append(hiddenDirect).append("，其他引擎 ").append(hiddenEngine)
                .append("，切换 ").append(hiddenSwitch).append("，格式 ").append(malformed).append('\n');
        out.append("私有日志循环保留，较早的记录可能不完整。\n\n");
        for(int i=count()-1;i>=0;i--) {sessions.get(i).append(out,false);out.append('\n');}
        out.append("CarLife 事件时间线 · 按记录顺序，内存补录在末尾\n车机时间戳(ms) 开机计时(ms) 事件\n").append(events);
        out.append("\n手机切换时间线 · 按写入顺序，跨进程事件可能略有错序\n");
        if(switches.length()==0) out.append("未记录切换事件\n");
        else out.append("车机本地时间  开机计时(ms)  代码  事件\n").append(switches);
        return out.toString();
    }
}
