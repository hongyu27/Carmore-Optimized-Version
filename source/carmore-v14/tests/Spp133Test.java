package com.carmore.p1;

public final class Spp133Test {
    public static void main(String[] args) throws Exception {
        Spp133 first=new Spp133();
        assert first.current() && first.consume() && !first.consume();
        Spp133 switching=new Spp133();
        Thread other=new Thread(Spp133::invalidate);
        other.start(); other.join();
        assert !switching.current() && !switching.consume();
        Spp133 stale=new Spp133(), latest=new Spp133();
        assert !stale.consume() && latest.current() && latest.consume();
        for (String ok: new String[]{"直连成组超时，请检查手机车联和系统连接确认","手机未查询车机直连名称",
                "未完成蓝牙协商，尚未开始 Wi-Fi 搜索。","未收到可用的直连地址，请检查手机端是否已连接"})
            assert Spp133.transientFailure(ok);
        for (String bad: new String[]{null,"","请先开启车机 Wi-Fi","上一组连接","直连组检查超时",
                "请允许修改系统设置","已应答能力，蓝牙协商中断","投屏通道已断开","六路直连接口绑定均失败"})
            assert !Spp133.transientFailure(bad);
        assert Spp133.guidance("等待手机发起 Wi-Fi 直连，第 1 次发现").contains("无需提前");
        assert Spp133.guidance("系统已停止直连发现，等待成组").contains("确认直连邀请");
        assert Spp133.guidance("收到视频尺寸，等待首帧").equals("收到视频尺寸，等待首帧");
        System.out.println("PASS one-shot retry, invalidate on switching, allowlisted failures, display-only guidance");
    }
}
