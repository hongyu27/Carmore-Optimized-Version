package com.carmore.app;

import android.content.Context;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Consume only existing aggregate messages for wireless P2P music. No packet access. */
public final class MusicRx139 {
    private MusicRx139() {}

    private static final String OPEN = "Audio UDP receive buffer type=102 ";
    private static final String WINDOW = "Receive: audio type=102 ";
    private static final String N = "([0-9]{1,10})";
    private static final Pattern BUFFER = Pattern.compile(OPEN + "original=" + N
            + " requested=524288 actual=" + N);
    // The sequence and timestamp details in seqGapLast are never captured or exported.
    private static final Pattern STATS = Pattern.compile(WINDOW + "packets=" + N
            + " bytes=[0-9]{1,19} readMaxMs=" + N + " processMaxUs=" + N
            + " seqForwardGaps=" + N + " lateOrDuplicate=" + N
            + " interArrivalMaxMs=" + N + " seqGapEvents=[0-9]{1,10} seqGapMax=" + N
            + " seqGapLast=\\[(?:none|expected=[0-9]{1,5} received=[0-9]{1,5} missing=[0-9]{1,5}"
            + " previousRtpTs=(?:unknown|[0-9]{1,10}) receivedRtpTs=(?:unknown|[0-9]{1,10}))\\]"
            + " seqGapAtMs=(?:-1|[0-9]{1,10}) ended=(true|false) windowMs=" + N
            + " readsOver250Ms=[0-9]{1,10} seqGapAfterReadOver250Ms=[0-9]{1,10}"
            + " seqMissingAfterReadOver250Ms=" + N);

    private static long number(Matcher m, int group) {
        return Long.parseLong(m.group(group));
    }

    static String summary(String line) {
        if (line == null || line.length() > 768) return null;
        if (line.startsWith(OPEN)) {
            Matcher m = BUFFER.matcher(line);
            if (!m.matches()) return null;
            return "music udp139 type=102 original=" + number(m, 1)
                    + " requested=524288 actual=" + number(m, 2);
        }
        if (!line.startsWith(WINDOW)) return null;
        Matcher m = STATS.matcher(line);
        if (!m.matches()) return null;
        // longSkip counts missing sequences following a socket read >= 250 ms.
        return "music udp139 type=102 rx=" + number(m, 1)
                + " readMs=" + number(m, 2) + " procUs=" + number(m, 3)
                + " skip=" + number(m, 4) + " late=" + number(m, 5)
                + " gapMs=" + number(m, 6) + " maxSkip=" + number(m, 7)
                + " longSkip=" + number(m, 10) + " winMs=" + number(m, 9)
                + " end=" + ("true".equals(m.group(8)) ? 1 : 0);
    }

    public static void observe(Context app, String line) {
        try {
            String event = summary(line);
            if (app != null && event != null && event.length() <= 200)
                CarPlayDiagnostics.INSTANCE.event(app, event);
        } catch (Throwable ignored) {
            // Never let optional diagnostics alter audio startup or reception.
        }
    }
}
