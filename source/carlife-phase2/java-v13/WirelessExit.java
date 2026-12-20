package com.carmore.carlife;

import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;

/**
 * Only a stop bit survives the CarLife process. A discovery packet has no
 * indication of user intent. Never infer consent from silence or a timeout.
 */
public final class WirelessExit {
    private static final String STORE = "cm_wireless_exit";
    private static final long OFFER_MS = 30000, LAST_MS = 120000, CLICK_MS = 1500;
    // The same phone can keep searching every 30 seconds even after an exit.
    // Treat a burst as one request. Silence only permits a new *prompt*.
    private static final long SEARCH_GAP_MS = 45000;
    static final int RETRY = 1, WAIT = 2, HOTSPOT = 3, CONFIRM = 4;
    static final long HELP_DISPLAY = -2;
    private static boolean loaded, paused, dialing;
    private static long serial, offerId, offerUntil, lastSeen, lastUntil, nextClick, grantUntil;
    private static String offer, last, approved, confirmed;
    private static long generation;
    private static long nextHint;
    private static boolean retryFailed;
    private static CountDownLatch channels;
    private static int exceptions;
    private static String firstChannel, firstError;

    private WirelessExit() {}

    public interface Dialer {
        void dial(String peer);
    }

    public static synchronized void restore(Context context) {
        if (loaded || context == null) return;
        try {
            paused = context.getSharedPreferences(STORE, 0).getLong("held", 0) != 0;
            loaded = true;
        } catch (RuntimeException inaccessible) {
            paused = true;
        }
    }

    private static void save(Context context, boolean stop) {
        loaded = true;
        paused = stop;
        if (context == null) return;
        try {
            context.getSharedPreferences(STORE, 0).edit().putLong("held", stop ? 1 : 0).apply();
        } catch (RuntimeException inaccessible) {
            // The in-process stop still wins if preferences are unavailable.
        }
    }

    private static void revoke() {
        generation++;
        approved = null;
        dialing = false;
        grantUntil = 0;
        channels = null;
    }

    private static void forget() {
        offer = last = confirmed = null;
        offerId = offerUntil = lastSeen = lastUntil = 0;
        retryFailed = false;
        nextHint = 0;
    }

    public static synchronized void pause(Context context, String livePeer) {
        // The command reader may report a clean EOF just before the UI handles MD_EXIT.
        if (livePeer == null) livePeer = confirmed;
        if (!paused || livePeer != null) {
            forget();
            if (local(livePeer)) {
                last = livePeer;
                lastUntil = SystemClock.elapsedRealtime() + LAST_MS;
            }
        }
        revoke();
        nextClick = 0;
        nextHint = 0;
        retryFailed = false;
        save(context, true);
    }

    // No USB stop may inherit a previous Wi-Fi address, offer or dial grant.
    static synchronized void stopAfterUsb(Context context) {
        forget();
        revoke();
        nextClick = 0;
        save(context, true);
    }

    public static synchronized boolean held() {
        if (!paused) return false;
        if (approved != null && !dialing && SystemClock.elapsedRealtime() >= grantUntil) failed();
        return approved == null;
    }

    public static synchronized boolean managed() { return paused; }

    static synchronized boolean retryFailed() { return retryFailed; }

    static synchronized long retryRemainingMs() {
        return held() && last != null ? Math.max(0, lastUntil - SystemClock.elapsedRealtime()) : 0;
    }

    public static synchronized long grantRemainingMs() {
        return paused && approved != null && !dialing ?
                Math.max(0, grantUntil - SystemClock.elapsedRealtime()) : 0;
    }

    public static synchronized boolean pending() { return requestId() != 0; }

    public static synchronized long requestId() {
        return remainingMs() > 0 ? offerId : 0;
    }

    public static synchronized long remainingMs() {
        return held() && offer != null ? Math.max(0, offerUntil - SystemClock.elapsedRealtime()) : 0;
    }

    // Input comes from getHostAddress(), never resolve a host name on the UI thread.
    private static boolean local(String ip) {
        if (ip == null || ip.length() < 7 || ip.length() > 15) return false;
        int a = 0, b = 0, octet = 0, digits = 0, fields = 0;
        for (int i = 0; i <= ip.length(); i++) {
            char c = i == ip.length() ? '.' : ip.charAt(i);
            if (c == '.') {
                if (digits == 0 || octet > 255 || fields >= 4) return false;
                if (fields == 0) a = octet;
                if (fields == 1) b = octet;
                if (fields == 3 && (octet == 255 || octet == 0)) return false;
                fields++;
                digits = octet = 0;
            } else {
                if (c < '0' || c > '9' || digits == 3 || (digits > 0 && octet == 0)) return false;
                octet = 10 * octet + c - '0';
                digits++;
            }
        }
        return fields == 4 && (a == 10 || (a == 172 && b >= 16 && b <= 31)
                || (a == 192 && b == 168) || (a == 169 && b == 254));
    }

    // Freeze the candidate and deadline. Neither repeated broadcasts nor a second
    // phone can silently change the meaning of an already-displayed confirmation.
    public static synchronized boolean offer(String peer) {
        if (!held() || !local(peer)) return false;
        long now = SystemClock.elapsedRealtime();
        if (peer.equals(offer)) {
            long gap = now - lastSeen;
            lastSeen = now;
            if (gap < SEARCH_GAP_MS) return false;
        }
        if (offer != null && now < offerUntil) return false;
        offer = peer;
        offerId = ++serial;
        lastSeen = now;
        offerUntil = now + OFFER_MS;
        return true;
    }

    // Retain only the in-memory duplicate filter after dismissal or expiry.
    // The old ID cannot be approved or reused to act on a different phone.
    static synchronized long quietId() {
        return held() && offer != null && !pending() ? offerId : 0;
    }

    static synchronized boolean dismiss(long displayed) {
        if (displayed <= 0 || displayed != requestId()) return false;
        offerUntil = 0;
        lastSeen = SystemClock.elapsedRealtime();
        return true;
    }

    static synchronized boolean resumeRequests(long displayed) {
        if (displayed <= 0 || displayed != quietId()) return false;
        offer = null;
        offerId = offerUntil = lastSeen = 0;
        // Wait for a fresh broadcast. Do not revive a cancelled request.
        return true;
    }

    // -1 selects hotspot. Help must not become a retry, confirmation or mode
    // change if the connection state changes before the UI can redraw.
    // Zero is a displayed retry card. Only positive IDs can confirm an offer.
    public static synchronized int press(long displayed) {
        long now = SystemClock.elapsedRealtime();
        if (now < nextClick) return 0;
        if (!paused) {
            if (displayed != -1) return 0;
            nextClick = now + CLICK_MS;
            return HOTSPOT;
        }
        if (!held() || (displayed >= 0 && displayed != requestId())) return 0;
        if (displayed == HELP_DISPLAY && (pending() || retryRemainingMs() > 0)) return 0;
        String target = displayed > 0 ? offer : displayed == 0 && now < lastUntil ? last : null;
        if (target == null) {
            if (now < nextHint) return 0;
            nextHint = now + CLICK_MS;
            return WAIT;
        }
        // After confirming a different phone, don't silently switch back on
        // the next retry. The new phone isn't a last-known peer until ready.
        if (!target.equals(last)) last = null;
        generation++;
        approved = target;
        grantUntil = now + 8000;
        offer = null;
        retryFailed = false;
        nextClick = now + CLICK_MS;
        return displayed > 0 ? CONFIRM : RETRY;
    }

    // Original manual IP entry also originates in a real button click.
    public static synchronized boolean typed(String peer) {
        if (!paused) return true;
        if (!held() || !local(peer)) return false;
        generation++;
        if (!peer.equals(last)) last = null;
        approved = peer;
        retryFailed = false;
        offer = null;
        dialing = true;
        return true;
    }

    // Run on the existing recovery executor. The listener checks its identity
    // again under the connection manager's lock before admitting this attempt.
    public static synchronized void dispatch(Executor worker, final Dialer listener) {
        if (!paused || held() || dialing) return;
        if (listener == null) { failed(); return; }
        final long ticket = generation;
        final String target = approved;
        worker.execute(new Runnable() {
            @Override public void run() {
                synchronized (WirelessExit.class) {
                    if (ticket != generation || held() || dialing) return;
                }
                listener.dial(target);
            }
        });
    }

    // Both the UDP callback and the one-shot direct attempt pass through here.
    public static synchronized boolean claim(String peer) {
        if (!paused) return true;
        if (held() || dialing || !approved.equals(peer)) return false;
        dialing = true;
        return true;
    }

    public static synchronized boolean mayFinish() {
        return !paused || dialing;
    }

    // Called only after the current command channel returns valid video dimensions.
    public static synchronized boolean connected(Context context, String peer) {
        if (!mayFinish() || (paused && !approved.equals(peer))) return false;
        if (paused) {
            revoke();
            forget();
            save(context, false);
        }
        confirmed = local(peer) ? peer : null;
        return true;
    }

    public static synchronized boolean failed() {
        if (!paused) return false;
        if (approved != null) retryFailed = true;
        revoke();
        return true;
    }

    // Only the current manual attempt may contribute to the single failure
    // event. Never retain a Throwable, its message, or a supplied address.
    public static synchronized void beginChannels(CountDownLatch attempt) {
        if (!paused || !dialing) return;
        channels = attempt;
        exceptions = 0;
        firstChannel = firstError = "none";
    }

    public static synchronized void channelException(CountDownLatch attempt, String channel, Exception error) {
        if (attempt == null || attempt != channels || ++exceptions != 1) return;
        firstChannel = "Cmd".equals(channel) || "Video".equals(channel) || "Media".equals(channel)
                || "TTS".equals(channel) || "VR".equals(channel) || "Touch".equals(channel)
                ? channel : "other";
        firstError = error instanceof java.net.SocketTimeoutException ? "timeout" :
                error instanceof java.net.NoRouteToHostException ? "unreachable" :
                error instanceof java.net.ConnectException ? "connect" :
                error instanceof SecurityException ? "permission" : "other";
    }

    public static synchronized String failChannels(CountDownLatch attempt) {
        if (!paused) return null;
        String stage = attempt == null ? "address" : "channels";
        String detail = attempt != null && attempt == channels ? " exceptions=" + exceptions
                + " first=" + firstChannel + " error=" + firstError : "";
        failed();
        return "wireless retry failed stage=" + stage + detail;
    }

    public static synchronized void network(int state) {
        if (state == 10 || state == 11 || state == 14) {
            forget();
            revoke();
        }
    }

    public static synchronized void switchAway() {
        revoke();
        forget();
        nextClick = 0;
    }
}
