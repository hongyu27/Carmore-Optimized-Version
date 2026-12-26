// SPDX-License-Identifier: GPL-3.0-only
// CarMore P1 adaptation of DiPlay. See upstream/NOTICE.md.
package com.carmore.p1;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.wifi.WifiManager;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pGroup;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.util.Collection;
import java.util.Enumeration;

/**
 * One phone-initiated CarLife P2P session. Public lifecycle methods and callbacks run on main.
 * Socket workers only see an immutable route after this attempt observed a fresh group.
 *
 * Adapted from DiPlay-engine shared/network/WifiP2pGroupManager.kt (requestGroupInfo,
 * awaitInterfaceAddress, checkPrerequisites, removeDetachedGroupOnce) and P2pOwnership.kt.
 * Keep the exact interface, stale callback guards and ownership re-check. CarLife uses
 * discoverPeers rather than the Apple path's createGroup and can also be the client.
 */
@SuppressWarnings("deprecation")
public final class DirectRadio {
    public interface Listener {
        void name(String name);
        void ready();
        void error(String reason);
        void note(String msg);
    }

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WifiP2pManager manager;
    private WifiP2pManager.Channel channel;
    // Session identity within :carlife. The caller arbitrates :diplay before start().
    private static DirectRadio current;
    private boolean registered, checkedIdle, discoveryRequested, armed, discovering;
    private boolean querying, refreshAgain, scanIssued, scanAccepted, identityLost;
    private boolean preflightPending;
    private int preflightRetries, querySequence;
    private long addressWaitStart = -1;
    private String announcedName;
    private boolean released, notified;
    private Runnable completion;
    private int discoveryAttempt, issuedAttempt;
    private long discoveryStart, queryStart;
    private boolean scanBegan, recoveryBlocked, recoveryPending;
    private Recovery recovery;
    private String deviceName, fallbackName, remote, discoveryPermission;
    private String firstIface, firstName, firstOwner, firstClient;
    private InetAddress firstOwnerIp;
    private boolean firstGo, observed;
    private volatile boolean closed;
    private volatile Route route;
    private volatile String selectedIp;

    public DirectRadio(Context context, Listener listener) {
        app = context.getApplicationContext();
        this.listener = listener;
    }

    /** A user-confirmed device name from the Wi-Fi Direct settings page, for this attempt only. */
    public void setFallbackName(String name) {
        if (closed || current == this) return;
        if (name == null || name.trim().isEmpty() || name.indexOf(0) >= 0) fallbackName = null;
        else fallbackName = name;
    }

    private boolean active() {
        return current == this && !closed;
    }

    private void fail(String reason) {
        if (!closed) {
            // The owner may register its handoff completion in the error path.
            try { listener.error(reason); }
            finally { close(); }
        }
    }

    private void unavailable(RuntimeException ex) {
        if (ex instanceof SecurityException) {
            fail("Wi-Fi 直连权限不足，请检查精确位置和附近设备权限");
        } else {
            fail("Wi-Fi 直连系统服务异常 (" + ex.getClass().getSimpleName() + ")");
        }
    }

    public void start() {
        if (closed || current == this) return;
        if (current != null) {
            fail("已有直连会话或上次直连正在退出，请稍后再试");
            return;
        }
        current = this;
        try {
            if (Build.VERSION.SDK_INT < 24 ||
                    !app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
                fail("车机不支持本版 Wi-Fi 直连");
                return;
            }
            WifiManager wifi = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            manager = (WifiP2pManager) app.getSystemService(Context.WIFI_P2P_SERVICE);
            if (manager == null || wifi == null || !wifi.isWifiEnabled()) {
                fail("请先开启车机 Wi-Fi，并检查 Wi-Fi 直连是否可用");
                return;
            }
            boolean nearby = Build.VERSION.SDK_INT >= 33 && app.getApplicationInfo().targetSdkVersion >= 33;
            discoveryPermission = nearby ? "android.permission.NEARBY_WIFI_DEVICES"
                    : Manifest.permission.ACCESS_FINE_LOCATION;
            if (app.checkSelfPermission(discoveryPermission) != PackageManager.PERMISSION_GRANTED) {
                fail(nearby ? "请允许附近 Wi-Fi 设备权限" : "请允许车机应用使用精确位置");
                return;
            }
            LocationManager location = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            boolean disabled = Build.VERSION.SDK_INT >= 28 && location != null
                    ? !location.isLocationEnabled()
                    : Settings.Secure.getInt(app.getContentResolver(), Settings.Secure.LOCATION_MODE, -1)
                            == Settings.Secure.LOCATION_MODE_OFF;
            if (disabled) {
                fail("请开启车机定位开关，Wi-Fi 直连发现需要定位服务");
                return;
            }
            channel = manager.initialize(app, Looper.getMainLooper(), () -> {
                if (active()) fail("Wi-Fi 直连系统通道已关闭");
            });
            if (channel == null) {
                fail("Wi-Fi 直连初始化失败");
                return;
            }
            IntentFilter filter = new IntentFilter();
            filter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION);
            filter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
            app.registerReceiver(receiver, filter);
            registered = true;
            refresh();
            queryName();
            if (!active()) return;
            main.postDelayed(() -> {
                if (!active() || deviceName != null || fallbackName == null) return;
                listener.note("系统暂未提供 P2P 名称，本次使用手动确认的设备名");
                if (active()) useName(fallbackName);
            }, 4000);
            main.postDelayed(() -> {
                if (active() && deviceName == null) {
                    fail("未取得车机 P2P 设备名，请检查定位权限并打开系统 Wi-Fi 直连页面后重试");
                }
            }, 10000);
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!active()) return;
            String action = intent.getAction();
            if (WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION.equals(action)) {
                if (Build.VERSION.SDK_INT >= 29) queryName();
                else rememberName(intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE));
            } else if (WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(action)) {
                int state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1);
                if (state == WifiP2pManager.WIFI_P2P_STATE_DISABLED) fail("车机 Wi-Fi 直连已关闭");
                else if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) queryName();
            } else if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
                // Broadcast extras can predate our session. Always re-query both snapshots.
                recovery = null;
                refresh();
            } else if (WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION.equals(action)) {
                if (!isInitialStickyBroadcast())
                    discoveryState(intent.getIntExtra(WifiP2pManager.EXTRA_DISCOVERY_STATE, -1));
            } else if (WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(action)) {
                // A pending peer list may now omit an invitation.
                if (recovery != null && recovery.checking) recovery = null;
            }
        }
    };

    private final Runnable nameRetry = this::queryName;

    private void queryName() {
        if (!active() || Build.VERSION.SDK_INT < 29) return;
        try {
            Api29.requestName(this);
            main.removeCallbacks(nameRetry);
            if (deviceName == null) main.postDelayed(nameRetry, 1000);
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    private static final class Api29 {
        static void requestName(DirectRadio radio) {
            radio.manager.requestDeviceInfo(radio.channel, radio::rememberName);
        }

        static void checkStopped(DirectRadio radio, Recovery check) {
            radio.manager.requestDiscoveryState(radio.channel, check::state);
        }
    }

    private void rememberName(WifiP2pDevice device) {
        if (!active() || device == null || device.deviceName == null) return;
        useName(device.deviceName);
    }

    private void useName(String name) {
        if (name.trim().isEmpty() || name.equals(deviceName)) return;
        if (discoveryRequested && route == null) {
            fail("车机 P2P 设备名已变化，请重新连接");
            return;
        }
        deviceName = name;
        main.removeCallbacks(nameRetry);
        announceName();
    }

    private void announceName() {
        if (!checkedIdle || querying || preflightPending || route != null ||
                deviceName == null || deviceName.equals(announcedName)) return;
        announcedName = deviceName;
        listener.name(deviceName);
    }

    /** Call once the target frame has been written. Duplicate queries are harmless. */
    public void discover() {
        if (!active() || discoveryRequested) return;
        if (!checkedIdle || deviceName == null) {
            fail("车机 Wi-Fi 直连尚未就绪");
            return;
        }
        discoveryRequested = true;
        discoveryStart = SystemClock.uptimeMillis();
        main.postDelayed(lastRefresh, 29500);
        main.postDelayed(groupTimeout, 30000);
        refresh();
    }

    private final Runnable lastRefresh = () -> {
        if (active() && armed && route == null) refresh();
    };
    private final Runnable groupTimeout = () -> {
        if (active() && route == null) fail("直连成组超时，请检查手机车联和系统连接确认");
    };

    private void beginDiscovery() {
        if (!active() || route != null || discovering) return;
        discovering = true;
        int n = ++discoveryAttempt;
        listener.note("等待手机发起 Wi-Fi 直连，第 " + n + " 次发现");
        if (!active()) return;
        try {
            manager.stopPeerDiscovery(channel, new WifiP2pManager.ActionListener() {
                @Override public void onSuccess() { scan(n); }
                @Override public void onFailure(int reason) { scan(n); }
            });
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    private void scan(final int n) {
        if (!active() || n != discoveryAttempt || route != null || !discovering || issuedAttempt == n) return;
        try {
            issuedAttempt = n;
            scanBegan = false;
            scanIssued = true;
            manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
                @Override public void onSuccess() {
                    if (!active() || n != discoveryAttempt || route != null || !discovering || scanAccepted) return;
                    scanAccepted = true;
                    listener.note("系统已受理直连发现");
                }
                @Override public void onFailure(int reason) {
                    if (!active() || n != discoveryAttempt || route != null || !discovering || scanAccepted) return;
                    discovering = false;
                    if (n >= 3 || reason == WifiP2pManager.P2P_UNSUPPORTED) {
                        fail("直连发现失败，系统返回 " + reason);
                    } else {
                        main.postDelayed(() -> {
                            if (active() && n == discoveryAttempt) beginDiscovery();
                        }, 2000);
                    }
                }
            });
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    // A successful action callback acknowledges a request, not a running scan.
    // A STOPPED broadcast alone can be left over from beginDiscovery's own stop.
    private void discoveryState(int state) {
        if (!armed || route != null || issuedAttempt != discoveryAttempt) return;
        if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED) {
            if (discovering || recoveryPending) scanBegan = true;
            else if (scanAccepted) {
                // A different scan has started. Never stop it or remove its group.
                recovery = null;
                identityLost = true;
            }
        } else if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED) {
            if (!(discovering || recoveryPending) || !scanAccepted) return;
            recoveryPending = false;
            discovering = false;
            if (!scanBegan || recoveryBlocked || observed || identityLost) return;
            recoveryBlocked = true;
            recovery = new Recovery();
            listener.note("系统已停止直连发现，等待成组");
        } else recovery = null;
    }

    /** One conservative retry within the original deadline. No new polling loop,
     * no stopPeerDiscovery and no retries if a guard is inconclusive. */
    private final class Recovery {
        final int attempt = discoveryAttempt;
        final long earliest = Math.max(discoveryStart + 18000, SystemClock.uptimeMillis() + 4000);
        long firstEmpty = -1, checkedAt;
        boolean checking, checkingState;

        boolean valid() {
            long now = SystemClock.uptimeMillis();
            return recovery == this && active() && attempt == discoveryAttempt && !discovering &&
                    scanAccepted && !observed && !identityLost && route == null && !querying &&
                    now < discoveryStart + 26000 && (!checking || now - checkedAt < 500);
        }

        // Revoked permissions or disabled location may produce an empty list
        // instead of an exception. In that case an invitation cannot be ruled out.
        boolean canReadPeers() {
            try {
                if (app.checkSelfPermission(discoveryPermission) != PackageManager.PERMISSION_GRANTED) return false;
                WifiManager wifi = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
                if (wifi == null || !wifi.isWifiEnabled()) return false;
                if (Build.VERSION.SDK_INT >= 28) {
                    LocationManager location = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
                    return location != null && location.isLocationEnabled();
                }
                return Settings.Secure.getInt(app.getContentResolver(), Settings.Secure.LOCATION_MODE,
                        Settings.Secure.LOCATION_MODE_OFF) != Settings.Secure.LOCATION_MODE_OFF;
            } catch (RuntimeException unavailable) { return false; }
        }

        void empty() {
            if (checking || queryStart < earliest || !valid()) return;
            if (firstEmpty < 0) { firstEmpty = SystemClock.uptimeMillis(); return; }
            if (queryStart - firstEmpty < 500) return;
            checking = true;
            checkedAt = SystemClock.uptimeMillis();
            if (!canReadPeers()) { recovery = null; return; }
            try {
                manager.requestPeers(channel, peers -> {
                    if (!valid() || checkingState) return;
                    try {
                        if (peers == null) { recovery = null; return; }
                        for (WifiP2pDevice peer : peers.getDeviceList()) {
                            if (peer == null || peer.status != WifiP2pDevice.AVAILABLE) {
                                recovery = null;
                                return;
                            }
                        }
                        checkingState = true;
                        if (Build.VERSION.SDK_INT >= 29) Api29.checkStopped(DirectRadio.this, this);
                        else resume();
                    } catch (RuntimeException unavailable) { recovery = null; }
                });
            } catch (RuntimeException unavailable) { recovery = null; }
        }

        void state(int state) {
            if (!valid()) return;
            if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED) resume();
            else {
                if (state == WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED) identityLost = true;
                recovery = null;
            }
        }

        void resume() {
            if (!canReadPeers() || !valid()) return;
            recovery = null;
            final int n = ++discoveryAttempt;
            issuedAttempt = n;
            scanBegan = false;
            listener.note("直连发现已停止，尝试恢复一次");
            if (!active() || route != null) return;
            recoveryPending = true;
            try {
                manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
                    @Override public void onSuccess() {
                        if (!active() || route != null || n != discoveryAttempt || !recoveryPending) return;
                        recoveryPending = false;
                        discovering = true;
                        listener.note("系统已受理直连发现");
                    }
                    @Override public void onFailure(int reason) { rejected(n); }
                });
            } catch (RuntimeException unavailable) { rejected(n); }
        }

        void rejected(int n) {
            if (!active() || route != null || n != discoveryAttempt || !recoveryPending) return;
            recoveryPending = false;
            listener.note("直连发现恢复未受理，继续等待成组");
        }
    }

    private final Runnable poll = this::refresh;
    private final Runnable queryTimeout = () -> fail("读取 Wi-Fi 直连组信息超时");
    private final Runnable preflightRetry = () -> {
        preflightPending = false;
        refresh();
    };
    private final Runnable preflightTimeout = this::uncertainGroup;

    private void uncertainGroup() {
        if (!active() || armed) return;
        identityLost = true;
        fail("暂时无法确认 Wi-Fi 直连组状态，请稍后重试");
    }

    // The two framework callbacks are not an atomic snapshot. A partial reply
    // can be an AP/P2P handoff or a group appearing while the queries run.
    private boolean idleBeforeScan(WifiP2pInfo info, WifiP2pGroup group, boolean stale) {
        if (info != null && info.groupFormed && group != null) {
            identityLost = true;
            fail("系统已有 Wi-Fi 直连组，请先断开手动建立的直连并保持 Wi-Fi 开启");
            return false;
        }
        boolean empty = info != null && !info.groupFormed && group == null;
        if (empty && !stale) {
            main.removeCallbacks(preflightTimeout);
            preflightRetries = 0;
            return true;
        }
        if (preflightRetries >= 2) {
            uncertainGroup();
            return false;
        }
        if (preflightRetries++ == 0) main.postDelayed(preflightTimeout, 1500);
        preflightPending = true;
        // A broadcast racing an otherwise empty snapshot only needs a fresh
        // read. Allow time for actual transitions and missing data to settle.
        main.postDelayed(preflightRetry, empty ? 0 : 250);
        return false;
    }

    private void refresh() {
        if (!active() || preflightPending) return;
        main.removeCallbacks(poll);
        if (querying) {
            refreshAgain = true;
            return;
        }
        querying = true;
        queryStart = SystemClock.uptimeMillis();
        final int sequence = ++querySequence;
        main.postDelayed(queryTimeout, 4000);
        try {
            manager.requestConnectionInfo(channel, info -> {
                if (!active() || !querying || sequence != querySequence) return;
                try {
                    manager.requestGroupInfo(channel, group -> {
                        if (querying && sequence == querySequence) snapshot(info, group);
                    });
                } catch (RuntimeException ex) {
                    unavailable(ex);
                }
            });
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    private void snapshot(WifiP2pInfo info, WifiP2pGroup group) {
        if (!active()) return;
        main.removeCallbacks(queryTimeout);
        querying = false;
        boolean again = refreshAgain;
        refreshAgain = false;
        long pollDelay = 600;
        try {
            boolean formed = info != null && info.groupFormed;
            if (armed && (info == null || formed || group != null ||
                    info.isGroupOwner || info.groupOwnerAddress != null)) {
                recoveryBlocked = true;
                recovery = null;
            }
            if (armed && formed && group != null) {
                if (group.isGroupOwner() != info.isGroupOwner) identityLost = true;
                else if (!observe(info, group)) {
                    fail("直连组或接口发生变化");
                    return;
                }
            } else if (observed) identityLost = true;
            if (!armed) {
                if (!idleBeforeScan(info, group, again)) return;
                checkedIdle = true;
                if (discoveryRequested) {
                    armed = true;
                    beginDiscovery();
                } else announceName();
            } else if (!formed || group == null || group.isGroupOwner() != info.isGroupOwner) {
                if (route != null) {
                    identityLost = true;
                    fail("Wi-Fi 直连已断开");
                    return;
                }
            } else if (group.getClientList().size() > 1) {
                identityLost = true;
                fail("直连组内存在多个设备，请仅连接一台手机");
                return;
            } else if (route != null) {
                String id = Route.peerId(group);
                if (!route.sameGroup(group) || !route.owner.equals(info.groupOwnerAddress)
                        || (id != null && remote != null && !remote.equals(id))) {
                    identityLost = true;
                    fail("直连组或接口发生变化");
                    return;
                }
            } else if (!again) {
                Route r = Route.from(info, group);
                if (r != null) {
                    route = r;
                    main.removeCallbacks(lastRefresh);
                    main.removeCallbacks(groupTimeout);
                    stopDiscovery();
                    int mhz = Build.VERSION.SDK_INT >= 29 ? group.getFrequency() : 0;
                    listener.note("直连已成组，车机为" + (r.go ? "组主" : "客户端") + "，接口 " + r.iface
                            + (mhz > 0 ? "，" + mhz + " MHz" : ""));
                    if (active()) listener.ready();
                } else if (group.getNetworkName() != null && !group.getNetworkName().isEmpty()) {
                    // Add checks at +100/+300 ms without shifting the old +600 ms
                    // check. Skip missed slots if the framework callback was slow.
                    long now = SystemClock.uptimeMillis();
                    if (addressWaitStart < 0) addressWaitStart = now;
                    long elapsed = now - addressWaitStart;
                    if (elapsed < 600) {
                        long next = elapsed < 100 ? 100 : elapsed < 300 ? 300 : 600;
                        pollDelay = next - elapsed;
                    }
                }
            }
            if (!active()) return;
            if (again) main.post(poll);
            else if (armed && route == null) {
                if (recovery != null) recovery.empty();
                if (active() && route == null) main.postDelayed(poll, pollDelay);
            }
        } catch (RuntimeException ex) {
            unavailable(ex);
        }
    }

    private static boolean changed(String first, String now) {
        return first != null && now != null && !now.isEmpty() && !first.equals(now);
    }

    // The kernel interface may appear after the first group broadcast. Record
    // identity from the first observation, not from the later DHCP result.
    private boolean observe(WifiP2pInfo info, WifiP2pGroup group) {
        String owner = Route.deviceId(group.getOwner());
        String client = Route.clientId(group);
        String peer = Route.peerId(group);
        String name = group.getNetworkName(), iface = group.getInterface();
        InetAddress ip = info.groupOwnerAddress;
        if (!(ip instanceof Inet4Address) || ip.isAnyLocalAddress()) ip = null;
        // Placeholder values cannot prove replacement or authorize cleanup.
        if ((name != null && name.isEmpty()) || (iface != null && iface.isEmpty()) ||
                (ip == null && info.groupOwnerAddress != null)) identityLost = true;
        // An unknown address does not identify another phone. Conflicting
        // concrete identities before DHCP completes must never publish a route.
        if (observed && route == null && (firstGo != info.isGroupOwner ||
                changed(firstName, name) || changed(firstIface, iface) ||
                changed(firstOwner, owner) || changed(firstClient, client) ||
                (firstOwnerIp != null && ip != null && !firstOwnerIp.equals(ip)))) {
            identityLost = true;
            return false;
        }
        if (!scanAccepted) identityLost = true;
        if (!group.getClientList().isEmpty() && client == null) identityLost = true;
        if (observed && (firstGo != info.isGroupOwner
                || firstName != null && !firstName.equals(group.getNetworkName())
                || firstIface != null && !firstIface.equals(group.getInterface())
                || firstOwner != null && !firstOwner.equals(owner)
                || firstClient != null && !firstClient.equals(client)
                || firstOwnerIp != null && !firstOwnerIp.equals(info.groupOwnerAddress)
                || remote != null && !remote.equals(peer))) identityLost = true;
        observed = true;
        firstGo = info.isGroupOwner;
        if (firstName == null && name != null && !name.isEmpty()) firstName = name;
        if (firstIface == null && iface != null && !iface.isEmpty()) firstIface = iface;
        if (firstOwner == null) firstOwner = owner;
        if (firstClient == null) firstClient = client;
        if (firstOwnerIp == null) firstOwnerIp = ip;
        if (remote == null) remote = peer;
        return true;
    }

    public synchronized boolean accept(String ipv4) {
        Route r = route;
        if (closed || r == null || !r.containsPeer(ipv4)) return false;
        if (selectedIp != null) return selectedIp.equals(ipv4);
        selectedIp = ipv4;
        // On GO the client list may not be populated until DHCP has finished.
        main.post(poll);
        return true;
    }

    /** Per worker only. Export fixed values, never exception messages, names or addresses. */
    static final class Binding {
        String step="会话检查", match="未检查", reason="状态";
        private String previous, priorCode;

        static String category(Throwable e) {
            Throwable t=e;
            for (int i=0;i<5 && t!=null;i++,t=t.getCause()) {
                if (t instanceof SecurityException) return "权限";
                if (t instanceof android.system.ErrnoException) {
                    String name=android.system.OsConstants.errnoName(((android.system.ErrnoException)t).errno);
                    switch (name==null?"":name) {
                        case "EPERM": case "EACCES": case "EINVAL": case "ENODEV": case "ENETDOWN":
                        case "ENETUNREACH": case "EADDRNOTAVAIL": case "EADDRINUSE": case "EBADF":
                        case "ENOENT": return name;
                        default: return "其他系统错误";
                    }
                }
            }
            return e instanceof SocketException ? "套接字" : e instanceof IOException ? "读写" : "状态";
        }
        void retry(Throwable failure) {
            previous=step;
            priorCode=category(failure);
        }
        boolean recovered() { return previous!=null; }
        String recovery(int port) { return "绑定兼容 · "+port+" · "+previous+" · "+priorCode; }
        String line(int port) { return "绑定诊断 · "+port+" · "+step+" · "+match+" · "+reason; }
    }

    /** Bind each new TCP socket, including any replacement touch socket, before connect(). */
    public void bind(Socket socket, String ip) throws IOException { bind(socket,ip,new Binding()); }

    void bind(Socket socket, String ip, Binding trace) throws IOException {
        Route r=route;
        try {
            if (closed || r==null || ip==null || !ip.equals(selectedIp) || socket.isClosed()
                    || socket.isBound() || socket.isConnected()) throw new IOException("直连地址已失效");
            boolean localOnly=r.bind(app,socket,ip,trace);
            trace.step="会话检查";
            if (closed || r!=route || !ip.equals(selectedIp)) {
                socket.close();
                throw new IOException("直连会话已结束");
            }
            trace.step="绑定完成";
            trace.reason=localOnly || trace.recovered() ? "兼容成功" : "成功";
        } catch (IOException e) {
            trace.reason=Binding.category(e);
            throw e;
        } catch (RuntimeException e) {
            trace.reason=Binding.category(e);
            throw new IOException("无法绑定 Wi-Fi 直连接口",e);
        }
    }

    private void stopDiscovery() {
        recovery = null;
        // A submitted retry can start before its acceptance callback. Queue
        // the stop on the same channel unless STOPPED already released it.
        if (!discovering && !recoveryPending) return;
        recoveryPending = false;
        discovering = false;
        discoveryAttempt++;
        try { manager.stopPeerDiscovery(channel, null); } catch (RuntimeException ignored) { }
    }

    public void close() { close(null); }

    /** Main thread. Keep ownership until the caller can hand the radio to another mode. */
    public void close(Runnable finished) {
        if (finished != null && !notified && completion == null) completion = finished;
        if (released) { notifyFinished(); return; }
        Route old;
        boolean hadIp;
        synchronized (this) {
            if (closed) return;
            closed = true;
            old = route;
            route = null;
            hadIp = selectedIp != null;
            selectedIp = null;
        }
        main.removeCallbacksAndMessages(null);
        if (registered) {
            registered = false;
            try { app.unregisterReceiver(receiver); } catch (RuntimeException ignored) { }
        }
        if (current != this) { releaseChannel(null); return; }
        stopDiscovery();
        if (channel == null || !scanIssued) {
            releaseChannel(identityLost ? "直连组身份不足，保留" : null);
            return;
        }
        new Shutdown(old, hadIp).start();
    }

    private void handoffNote(String result) {
        try { listener.note("切换 · " + result); } catch (RuntimeException ignored) { }
    }

    /** Only pre-close observations can identify our peer. Never adopt a newly seen group. */
    private final class Shutdown {
        final Route old;
        final boolean hadIp;
        int sequence, samples, removes, pendingChecks;
        boolean missing;
        final Runnable timeout = () -> releaseChannel(removes == 0 ? "直连组检查超时" : "直连组释放未确认");

        Shutdown(Route old, boolean hadIp) {
            this.old = old;
            this.hadIp = hadIp;
        }

        void start() {
            main.postDelayed(timeout, 2300);
            query();
        }

        boolean waiting(int token) {
            return current == DirectRadio.this && !released && token == sequence;
        }

        void query() {
            if (released) return;
            final int token = ++sequence;
            // Bound a stalled system callback separately from the whole handoff.
            main.postDelayed(() -> { if (waiting(token)) timeout.run(); }, 1200);
            try {
                manager.requestConnectionInfo(channel, info -> {
                    if (!waiting(token)) return;
                    try {
                        manager.requestGroupInfo(channel, group -> {
                            if (!waiting(token)) return;
                            ++sequence;
                            try { check(info, group); }
                            catch (RuntimeException ex) { releaseChannel("直连组释放未确认"); }
                        });
                    } catch (RuntimeException ex) { releaseChannel("直连组释放未确认"); }
                });
            } catch (RuntimeException ex) { releaseChannel("直连组释放未确认"); }
        }

        void check(WifiP2pInfo info, WifiP2pGroup group) {
            ++samples;
            if (group == null && info != null && !info.groupFormed) {
                if (old == null && samples < 3) {
                    // The phone may still complete an invitation after discovery stopped.
                    main.postDelayed(this::query, 250);
                } else releaseChannel(old == null ? "未发现直连组" : "直连组已释放");
                return;
            }
            if (old == null) {
                if (group == null && info == null) releaseChannel("直连组释放未确认");
                else releaseChannel(observed ? "直连组身份不足，保留" : "退出时新成组，保留");
                return;
            }
            if (identityLost || !checkedIdle || !scanAccepted || remote == null) {
                releaseChannel("直连组身份不足，保留");
                return;
            }
            if (info == null || !info.groupFormed || group == null) {
                // Inconsistent snapshots can mean the old group is going away.
                // A subsequently visible group must not be targeted again.
                missing = true;
                main.postDelayed(this::query, 180);
                return;
            }
            if (missing || group.getClientList().size() > 1 || !old.sameGroup(group)
                    || old.go != info.isGroupOwner || !old.owner.equals(info.groupOwnerAddress)
                    || firstOwner != null && !firstOwner.equals(Route.deviceId(group.getOwner()))
                    || (firstClient == null ? !group.getClientList().isEmpty()
                                            : !firstClient.equals(Route.clientId(group)))
                    || !remote.equals(Route.peerId(group))) {
                releaseChannel("直连组已变化，保留");
                return;
            }
            Route fresh = Route.from(info, group);
            if (fresh == null || !old.local.equals(fresh.local) || old.prefix != fresh.prefix) {
                releaseChannel("直连组身份不足，保留");
                return;
            }
            if (!hadIp && samples == 1) {
                main.postDelayed(this::query, 180);
                return;
            }
            // A successful request only means Android accepted it. Wait for both
            // snapshots to clear. Do not keep issuing removeGroup while it settles.
            if (removes > 0 && (++pendingChecks < 5 || removes >= 2)) {
                main.postDelayed(this::query, 180);
                return;
            }
            if (removes++ != 0) handoffNote("直连组释放重试");
            final int token = ++sequence;
            manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
                @Override public void onSuccess() {
                    if (!waiting(token)) return;
                    ++sequence;
                    query();
                }
                @Override public void onFailure(int reason) {
                    if (!waiting(token)) return;
                    ++sequence;
                    if (removes == 1 && reason == WifiP2pManager.BUSY) {
                        pendingChecks = 5;
                        main.postDelayed(Shutdown.this::query, 200);
                    } else releaseChannel("直连组释放未确认");
                }
            });
        }
    }

    private void releaseChannel(String result) {
        if (released) return;
        released = true;
        main.removeCallbacksAndMessages(null);
        if (channel != null && Build.VERSION.SDK_INT >= 27) {
            try { channel.close(); } catch (RuntimeException ignored) { }
        }
        channel = null;
        if (result != null) handoffNote(result);
        if (current == this) current = null;
        notifyFinished();
    }

    private void notifyFinished() {
        if (!notified && completion != null) {
            Runnable done = completion;
            completion = null;
            notified = true;
            done.run();
        }
    }

    private static final class Route {
        final boolean go;
        final String iface, networkName;
        final InetAddress owner, local;
        final int prefix;

        private Route(WifiP2pInfo info, WifiP2pGroup group, InterfaceAddress address) {
            go = info.isGroupOwner;
            iface = group.getInterface();
            networkName = group.getNetworkName();
            owner = info.groupOwnerAddress;
            local = address.getAddress();
            prefix = address.getNetworkPrefixLength();
        }

        static Route from(WifiP2pInfo info, WifiP2pGroup group) {
            String name = group.getInterface();
            if (name == null || name.isEmpty() || group.getNetworkName() == null ||
                    group.getNetworkName().isEmpty() || !(info.groupOwnerAddress instanceof Inet4Address))
                return null;
            try {
                NetworkInterface nic = NetworkInterface.getByName(name);
                if (nic == null || !nic.isUp()) return null;
                for (InterfaceAddress a : nic.getInterfaceAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address)
                            || a.getNetworkPrefixLength() < 1 || a.getNetworkPrefixLength() > 31) continue;
                    Route r = new Route(info, group, a);
                    if (r.go ? r.local.equals(r.owner) : r.containsPeer(r.owner.getHostAddress())) return r;
                }
            } catch (SocketException ignored) {
                // Group broadcasts can precede creation of the kernel interface. Poll again.
            }
            return null;
        }

        static String clientId(WifiP2pGroup group) {
            Collection<WifiP2pDevice> clients = group.getClientList();
            return clients.size() == 1 ? deviceId(clients.iterator().next()) : null;
        }

        static String peerId(WifiP2pGroup group) {
            String owner = deviceId(group.getOwner());
            String client = clientId(group);
            if (group.getClientList().size() > 1 || owner != null && owner.equals(client)) return null;
            return group.isGroupOwner() ? client : owner;
        }

        private static String deviceId(WifiP2pDevice device) {
            String id = device == null ? null : device.deviceAddress;
            if (id == null || !id.matches("(?i)[0-9a-f][02468ace](?::[0-9a-f]{2}){5}")
                    || id.equals("02:00:00:00:00:00") || id.equals("00:00:00:00:00:00")) return null;
            return id.toLowerCase(java.util.Locale.ROOT);
        }

        boolean sameGroup(WifiP2pGroup group) {
            return group.isGroupOwner() == go && iface.equals(group.getInterface())
                    && networkName.equals(group.getNetworkName());
        }

        private static int address(InetAddress ip) {
            byte[] b = ip.getAddress();
            return (b[0] & 255) << 24 | (b[1] & 255) << 16 | (b[2] & 255) << 8 | (b[3] & 255);
        }

        private static boolean samePrefix(int one, int two, int bits) {
            return bits > 0 && bits <= 32 && ((one ^ two) >>> (32 - bits)) == 0;
        }

        boolean containsPeer(String value) {
            return validPeer(local, prefix, owner, go, value);
        }

        static boolean validPeer(InetAddress local, int prefix, InetAddress owner, boolean go, String value) {
            if (!(local instanceof Inet4Address) || !(owner instanceof Inet4Address)
                    || prefix < 1 || prefix > 31 || go != local.equals(owner)) return false;
            if (value == null || value.length() > 15 || value.length() < 7) return false;
            String[] parts = value.split("\\.", -1);
            if (parts.length != 4) return false;
            int ip = 0;
            for (String part : parts) {
                if (part.isEmpty() || part.length() > 3 ||
                        (part.length() > 1 && part.charAt(0) == '0')) return false;
                int octet = 0;
                for (int i = 0; i < part.length(); i++) {
                    int digit = part.charAt(i) - '0';
                    if (digit < 0 || digit > 9) return false;
                    octet = octet * 10 + digit;
                }
                if (octet > 255) return false;
                ip = (ip << 8) | octet;
            }
            int first = ip >>> 24;
            int own = address(local);
            if (first == 0 || first == 127 || first >= 224 || ip == own) return false;
            int hosts = -1 >>> prefix;
            if (prefix < 31 && ((ip & hosts) == 0 || (ip & hosts) == hosts)) return false;
            return samePrefix(own, ip, prefix) && (go || address(owner) == ip);
        }

        private Network network(Context app) throws IOException {
            ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network match = null;
            if (cm == null) return null;
            for (Network n : cm.getAllNetworks()) {
                LinkProperties prop = cm.getLinkProperties(n);
                if (prop == null || !iface.equals(prop.getInterfaceName())) continue;
                for (LinkAddress a : prop.getLinkAddresses()) {
                    if (!local.equals(a.getAddress())) continue;
                    if (match != null && !match.equals(n)) throw new IOException("多个网络使用同一直连接口");
                    match = n;
                }
            }
            return match;
        }

        // Android can list virtual or already vanished devices for which isUp()
        // throws. Their state is irrelevant unless an IPv4 address is in scope.
        private boolean uniqueSource(Network n,int peer,Binding trace) throws IOException {
            trace.step="接口枚举";
            Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
            boolean live=false, unique=true;
            while (all!=null && all.hasMoreElements()) {
                NetworkInterface nic=all.nextElement();
                boolean target=iface.equals(nic.getName());
                trace.step=target?"目标网卡":"其他网卡";
                for (InterfaceAddress a:nic.getInterfaceAddresses()) {
                    InetAddress addr=a.getAddress();
                    if (!(addr instanceof Inet4Address)) continue;
                    boolean self=peer==address(addr);
                    boolean overlap=!target && (local.equals(addr) ||
                            samePrefix(peer,address(addr),a.getNetworkPrefixLength()));
                    // A disabled unrelated NIC cannot affect the choice of route.
                    if (!target && !self && !overlap) continue;
                    if (!nic.isUp()) continue;
                    trace.step="路由校验";
                    if (self) throw new IOException("手机 IP 指向车机自身");
                    if (target) {
                        if (local.equals(addr) && a.getNetworkPrefixLength()==prefix) live=true;
                    } else if (overlap) {
                        if (n==null) throw new IOException("其他网络与直连地址冲突");
                        unique=false;
                    }
                    trace.step=target?"目标网卡":"其他网卡";
                }
                trace.step="接口枚举";
            }
            trace.step="路由校验";
            if (!live) throw new IOException("直连接口地址已失效");
            return unique;
        }

        // A connected UDP socket asks the kernel which source it would choose for
        // this already validated peer. No send(), DNS, discovery or global routing.
        // If the kernel cannot confirm the P2P source, keep exact Network binding.
        private boolean kernelSelectsLocal(InetAddress peer) {
            try (DatagramSocket probe=new DatagramSocket(null)) {
                probe.connect(new InetSocketAddress(peer,7240));
                return probe.isConnected() && local.equals(probe.getLocalAddress());
            } catch (IOException | RuntimeException e) { return false; }
        }

        boolean bind(Context app,Socket socket,String ip,Binding trace) throws IOException {
            trace.step="网络匹配";
            Network n=network(app);
            trace.match=n==null?"未匹配":"已匹配";
            trace.step="路由校验";
            // accept() required a canonical dotted IPv4 address on this group.
            InetAddress peer=InetAddress.getByName(ip);
            boolean unique;
            try {
                unique=uniqueSource(n,address(peer),trace);
            } catch (SocketException transientFailure) {
                // At most one refresh of a disappearing interface snapshot. No
                // reconnect, no retry on permission failures, no stale fallback.
                String code=Binding.category(transientFailure);
                if (!("ENODEV".equals(code) || "ENOENT".equals(code) || "ENETDOWN".equals(code)))
                    throw transientFailure;
                trace.retry(transientFailure);
                trace.step="网络匹配";
                trace.match="未检查";
                Network fresh=network(app);
                trace.match=fresh==null?"未匹配":"已匹配";
                if (n!=null && !n.equals(fresh)) throw new IOException("直连网络已变化");
                n=fresh;
                unique=uniqueSource(n,address(peer),trace);
            }
            // On recent Android a P2P GO may expose a Network even when the
            // kernel already selects the exact local P2P route. Only use the
            // verified source path if there is no competing interface and the
            // OS independently confirms that source. Never retry a failed bind
            // via another network. The original car and group clients stay pinned.
            trace.step="路由校验";
            boolean selected=n!=null && Build.VERSION.SDK_INT>=31 && go && unique &&
                    iface.startsWith("p2p") && kernelSelectsLocal(peer);
            if (n!=null && !selected) {
                trace.step="网络绑定";
                n.bindSocket(socket);
            }
            trace.step="本地绑定";
            socket.bind(new InetSocketAddress(local,0));
            trace.step="地址核验";
            if (!local.equals(socket.getLocalAddress())) throw new IOException("直连接口绑定失败");
            return selected;
        }
    }
}
