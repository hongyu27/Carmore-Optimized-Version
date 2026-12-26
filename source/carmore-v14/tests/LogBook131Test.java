// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/** Synthetic checks run on every build. An optional external 130 journal stays in memory. */
public final class LogBook131Test {
    private static LogBook parse(String main, String shared) throws Exception {
        LogBook.Snapshot snapshot=new LogBook.Snapshot();
        snapshot.data[0]=main.getBytes("UTF-8");
        snapshot.switches[0]=shared.getBytes("UTF-8");
        return LogBook.parse(snapshot,Collections.<String>emptyList(),27);
    }
    private static String round(LogBook book,String title) {
        for(int i=0;i<book.count();++i) if(book.title(i).equals(title)) return book.one(i);
        throw new AssertionError(title);
    }
    private static void has(String text,String... terms) {
        for(String term:terms) if(!text.contains(term)) throw new AssertionError(term);
    }
    private static void synthetic() throws Exception {
        String[] codes={"BT_APPLE_PREFERRED","BT_APPLE_AUTO","BT_APPLE_FILTER","BT_APPLE_STALE","BT_APPLE_BONDED",
                "BT_LIFE_BONDED","BT_LIFE_CLOSED","BT_LIFE_CHANGED","BT_APPLE_RELEASE"};
        StringBuilder shared=new StringBuilder();
        for(String code:codes) shared.append("1712345678012 111 ").append(code).append('\n');
        shared.append("1712345678013 112 BT_APPLE_PRIVATE_NAME\n");
        StringBuilder data=new StringBuilder("100 100 P1.5 #1 +0ms 停止 · 请先开启车机 Wi-Fi\n");
        String[] events={"本轮开始","蓝牙交接 · 手动选择手机","蓝牙交接 · 配对已复核","无线切换 · 等待关闭热点确认",
                "无线切换 · 已允许关闭热点","无线切换 · 正在关闭车机热点","无线切换 · 车机热点已关闭",
                "无线切换 · 正在开启车机 Wi-Fi","无线切换 · 车机 Wi-Fi 已就绪",
                "正在建立 CarLife 投屏通道，等待首帧", "通道异常 · Cmd · 连接后 · 其他",
                Stage131.detail("Cmd",new NullPointerException("PRIVATE_NAME"),9),
                "停止 · 投屏通道已断开","蓝牙交接 · 已停止串口","切换 · 已释放无线锁"};
        for(int i=0;i<events.length;++i)
            data.append(200+i).append(" ").append(200+i).append(" P1.6 #2 +").append(i).append("ms ").append(events[i]).append('\n');
        data.append("220 220 P1.6 #3 +0ms 蓝牙交接 · 配对已失效\n221 221 P1.6 #3 +1ms 停止 · 手机配对已失效，请重新选择安卓手机或检查车机蓝牙配对 PRIVATE_NAME\n");
        for(String invalid:new String[]{"蓝牙交接 · 配对已失效 PRIVATE_NAME","无线切换 · 192.0.2.1",
                "通道定位 · Cmd · 安装通道 · 权限 PRIVATE_NAME","通道定位 · Cmd · 未知 · 读写",
                "通道定位 · Cmd · 创建通道 · NullPointerException"})
            data.append("222 222 P1.6 #3 +2ms ").append(invalid).append('\n');
        LogBook book=parse(data.toString(),shared.toString());
        assert book.count()==3;
        String text=book.full();
        has(text,codes);
        has(text,"CarMore V1.4 (144)","未识别或已隐藏事件 6 条","已停止 CarLife 串口","已执行 CarPlay 蓝牙释放",
                "停止，请先开启车机 Wi-Fi","停止，手机配对已失效");
        for(String token:new String[]{"PRIVATE_NAME","192.0.2.1","NullPointerException"}) assert !text.contains(token);
        String one=round(book,"P1.6 #2");
        has(one,events);
        has(one,"通道定位 · 创建通道 · 空指针，1 路（Cmd）");
        assert !one.contains("BT_APPLE") && !one.contains("配对已失效");
        for(String status:new String[]{"近期成功手机","手动选择手机","配对已复核","配对已失效","许可不可用","车机蓝牙已关闭","已停止串口"}) {
            String line="P1.6 #6 +0ms 蓝牙交接 · "+status;
            has(parse("333 333 "+line+"\n","").one(0),line);
        }
        System.out.println("PASS 131 privacy, switch codes, trailing cleanup and 130 compatibility");
    }
    private static void synthetic132() throws Exception {
        String dial="正在绑定直连接口，建立 CarLife 通道";
        String taken="系统已有 Wi-Fi 直连组，请先断开手动建立的直连并保持 Wi-Fi 开启";
        String unknown="暂时无法确认 Wi-Fi 直连组状态，请稍后重试";
        String stop="六路直连接口绑定均失败，请查看直连记录";
        StringBuilder main=new StringBuilder("100 100 P1.7 #1 +0ms 正在检查车机 Wi-Fi 直连\n"
                +"120 120 P1.7 #1 +20ms 停止 · "+taken+"\n"
                +"200 200 P1.7 #2 +0ms 正在检查车机 Wi-Fi 直连\n"
                +"280 280 P1.7 #2 +80ms 停止 · "+unknown+"\n"
                +"300 300 P1.7 #3 +0ms "+dial+"\n");
        for(int port:new int[]{9340,9242,8240,9240,7240,9241}) {
            main.append("305 305 P1.7 #3 +5ms 直连接口绑定失败，端口 ").append(port).append('\n');
            main.append("305 305 P1.7 #3 +5ms 绑定诊断 · ").append(port).append(" · 网络绑定 · 已匹配 · ENODEV\n");
        }
        main.append("306 306 P1.7 #3 +6ms 停止 · ").append(stop).append('\n');
        main.append("307 307 P1.7 #3 +7ms 切换 · 已释放无线锁\n");
        main.append("400 400 P1.7 #4 +0ms ").append(dial).append('\n');
        String diag="P1.7 #4 +2ms 绑定诊断 · 7240 · 绑定完成 · 已匹配 · 兼容成功";
        main.append("402 402 ").append(diag).append("\n405 405 local channels ready mode=5\n");
        for(String invalid:new String[]{
                "绑定诊断 · 5555 · 网络匹配 · 未检查 · EACCES","直连接口绑定失败，端口 5555",
                "绑定诊断 · 7240 · 目标网卡 · 私有网络 · EACCES",
                "绑定诊断 · 7240 · 网络匹配 · 未检查 · EACCES 192.0.2.1",
                "绑定诊断 · 7240 · 网络匹配 · 未检查 · ErrnoException",
                "绑定兼容 · 7240 · 网络绑定 · ENODEV PRIVATE_NAME","绑定兼容 · 7240 · 未知 · ENODEV"})
            main.append("406 406 P1.7 #4 +6ms ").append(invalid).append('\n');
        main.append("407 407 P1.19 #5 +0ms 本轮开始\n");
        LogBook.Snapshot journal=new LogBook.Snapshot();
        journal.data[0]=main.toString().getBytes(StandardCharsets.UTF_8);
        String recovered="P1.7 #4 +1ms 绑定兼容 · 7240 · 其他网卡 · ENODEV";
        LogBook book=LogBook.parse(journal,Arrays.asList(recovered,diag,diag+" PRIVATE_NAME"),27);
        String full=book.full();
        assert book.count()==4;
        has(full,"CarMore V1.4 (144)","未识别或已隐藏事件 8 条","含本次运行内存记录","- - "+recovered,diag,
                "停止 · "+taken,"停止 · "+unknown,"停止 · "+stop);
        has(book.one(3),"预检 · 系统已有直连组，检查至停止 20 ms");
        has(book.one(2),"预检 · 直连组状态未确认，检查至停止 80 ms");
        has(book.singleReport(1),"绑定诊断 · 网络绑定 · 已匹配 · ENODEV，6 路（7240、8240、9240、9241、9242、9340）",
                "停止，"+stop+"，绑定至六路失败 5 ms","切换 · 已释放无线锁");
        has(book.singleReport(0),"绑定兼容 · 其他网卡 · ENODEV，1 路（7240）","兼容成功（记录端口 7240）",
                "本地通道已就绪，建通道至就绪 5 ms");
        assert !book.one(0).contains("绑定失败") && !book.one(1).contains("本地通道已就绪");
        assert full.indexOf(diag)==full.lastIndexOf(diag);
        for(String token:new String[]{"PRIVATE_NAME","私有网络","ErrnoException","192.0.2.1","5555","P1.19"})
            assert !full.contains(token);
        System.out.println("PASS 132 precheck split, per-port failures, fallback, engine association, RAM merge, privacy and timeline");
    }
    private static void synthetic133() throws Exception {
        String[] steps={"本轮开始","手动重试 · 沿用本次所选手机","连接标准 SPP，第 1/3 次",
                "标准 SPP 已连接，耗时 48ms，等待手机查询能力","蓝牙交接 · 等待手机打开无线连接",
                "已应答无线能力 3，频段 1，等待目标查询","等待手机发起 Wi-Fi 直连，第 1 次发现",
                "系统已受理直连发现","系统已停止直连发现，等待成组","直连发现已停止，尝试恢复一次",
                "直连发现恢复未受理，继续等待成组","停止 · 直连成组超时"};
        StringBuilder journal=new StringBuilder();
        List<String> tail=new ArrayList<>();
        for(int i=0;i<steps.length;++i) {
            String event="P1.9 #7 +"+i*1100+"ms "+steps[i];
            journal.append((200+i)+" "+(200+i)+" "+event+"\n");
            tail.add(event);
        }
        for(int i:new int[]{1,4,7,8,9,10})
            journal.append("220 220 P1.9 #7 +13000ms ").append(steps[i]).append(" PRIVATE_NAME\n");
        journal.append("230 230 audio122 PRIVATE_NAME\nPRIVATE_NAME\n");
        LogBook.Snapshot sample=new LogBook.Snapshot();
        sample.data[0]=journal.toString().getBytes(StandardCharsets.UTF_8);
        sample.switches[0]="240 240 BT_PRIVATE_NAME\n".getBytes(StandardCharsets.US_ASCII);
        LogBook book=LogBook.parse(sample,tail,37);
        assert book.count()==1;
        String full=book.full();
        has(full,"CarMore V1.4 (144)","未识别或已隐藏事件 9 条","直连 6，其他引擎 1，切换 1，格式 1");
        has(full,steps);
        has(book.one(0),"蓝牙首拨至能力应答 3.300 秒","手动重试 · 沿用本次所选手机","蓝牙交接 · 等待手机打开无线连接",
                "直连发现已停止，尝试恢复一次","直连发现恢复未受理，继续等待成组");
        for(String line:tail) assert full.indexOf(line)>=0 && full.indexOf(line)==full.lastIndexOf(line);
        assert !full.contains("PRIVATE_NAME") && !full.contains("含本次运行内存记录");
        System.out.println("PASS 133 fixed retry, prompt and discovery events, counters, privacy and RAM deduplication");
    }
    private static void versions143() throws Exception {
        String prefix="100 100 V1.4 #9 +0ms ";
        String sample=prefix+"本轮开始\n";
        String[] events={"500 毫秒后尝试百度 SPP+","500 毫秒后尝试标准 SPP","等待系统确认窗口关闭",
            "直连窗口已恢复","系统确认后窗口未恢复，已取消直连"};
        for(String event:events) sample+=prefix+event+"\n"+prefix+event+" PRIVATE_NAME\n";
        String text=parse(sample,"").full();
        has(text,events);
        assert !text.contains("PRIVATE_NAME");
        for(int i=0;i<=18;i++) {
            String id=(i==0 ? "P1" : "P1."+i)+" #9";
            LogBook book=parse("100 100 "+id+" +0ms 本轮开始\n200 200 "+id+" +100ms 首帧已提交显示\n","");
            assert book.count()==1 && id.equals(book.title(0));
            has(book.singleReport(0),"首帧提交总用时 100 ms");
        }
        for(String unknown:new String[]{"V1.40","V1x4","V1.5","P1.0","P1.01","P1.19","P1.100","P1x10","P1.1.0"})
            assert parse("100 100 "+unknown+" #9 +0ms 本轮开始\n","").count()==0;
        System.out.println("PASS V1.4 and full log version range P1 through P1.18, reject malformed and unknown versions");
    }
    private static void replay(String path)throws Exception{
        StringBuilder main=new StringBuilder(),shared=new StringBuilder();
        int events=0,marks=0;
        Pattern marker=Pattern.compile("(.{23})  ([0-9]+)  ([A-Z_]+)  .+");
        SimpleDateFormat clock=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.US);
        clock.setTimeZone(TimeZone.getTimeZone("GMT+08:00"));
        try(BufferedReader input=Files.newBufferedReader(Paths.get(path),StandardCharsets.UTF_8)) {
            String line;
            while((line=input.readLine())!=null) {
                Matcher m=marker.matcher(line);
                if(line.matches("[0-9]{13} [0-9]+ .+")) {main.append(line).append('\n');++events;}
                else if(m.matches()) {
                    shared.append(clock.parse(m.group(1)).getTime()).append(' ').append(m.group(2)).append(' ')
                            .append(m.group(3)).append('\n');
                    ++marks;
                }
            }
        }
        LogBook book=parse(main.toString(),shared.toString());
        assert events==782 && marks==148 && book.count()==34;
        has(book.full(),"未识别或已隐藏事件 0 条");
        has(round(book,"P1.2 #5905"),"首帧提交总用时 17.874 秒");
        has(round(book,"P1.4 #739712"),"引擎通道建立失败，异常 5 次，首个 Media");
        has(round(book,"P1.4 #121173"),"控制通道读取失败（套接字异常），就绪至失败 22.374 秒");
        for(String id:new String[]{"976200","394291","527407"})
            has(round(book,"P1.5 #"+id),"停止，请先开启车机 Wi-Fi");
        String failed=round(book,"P1.5 #28911");
        has(failed,"TCP 0/6（未记录成功登记）","通道异常 · 连接后 · 其他，6 路（Cmd、Video、Media、TTS、VR、Touch）",
                "异常 6 次，首个 Cmd","建通道至失败 295 ms");
        assert !failed.contains("通道定位") && !failed.contains("首个通道异常") && !failed.contains("本地通道已就绪");
        has(round(book,"P1.5 #993288"),"停止，蓝牙协商未完成");
        for(String[] ok:new String[][]{{"66755","15.218"},{"422042","19.071"},{"538898","13.917"}})
            has(round(book,"P1.5 #"+ok[0]),"本地通道已就绪","matchStatus=1","首帧提交总用时 "+ok[1]+" 秒");
        System.out.println("PASS 130 external replay, 782 events + 148 switch records, 34 rounds incl. all 8 from 130");
    }
    public static void main(String[] args)throws Exception {
        synthetic();
        synthetic132();
        synthetic133();
        versions143();
        if(args.length>0) replay(args[0]);
    }
}
