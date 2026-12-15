package com.carmore.carlife;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.Layout;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.media.AudioTrack;
import static com.carmore.carlife.AudioOptions.*;
import android.os.Build;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Runs only on the original settings refresh path. No polling or retained player/view references. */
public final class RoutePanel extends LinearLayout {
    private static final String TAG = "carmore.carlife.audio.status";

    public interface Refresh { void cmRefreshAudio(); }

    private final StateTitle heading;
    private final TextView hint, channels, refresh;
    private RouteStatus status;
    private Refresh source;

    private RoutePanel(Context context) {
        super(context);
        setTag(TAG);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(this, 72));
        LinearLayout top = new LinearLayout(context);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(context);
        left.setOrientation(VERTICAL);
        left.setPadding(0, 0, dp(this, 10), 0);
        heading = new StateTitle(context);
        hint = label(15);
        hint.setPadding(0, dp(this, 2), 0, 0);
        left.addView(heading, -1, -2);
        left.addView(hint, -1, -2);
        top.addView(left, new LayoutParams(0, -2, 1f));
        refresh = label(17);
        refresh.setGravity(Gravity.CENTER);
        refresh.setText("刷新");
        refresh.setContentDescription("刷新音轨状态");
        refresh.setFocusable(true);
        refresh.setMinimumHeight(dp(this, 48));
        refresh.setMinWidth(dp(this, 80));
        refresh.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View button) {
                if (source == null) return;
                source.cmRefreshAudio();
                button.announceForAccessibility(heading.getText() + "，" + hint.getText());
            }
        });
        top.addView(refresh, -2, -2);
        addView(top, -1, -2);
        channels = label(16);
        channels.setPadding(0, dp(this, 6), 0, dp(this, 2));
        channels.setLineSpacing(dp(this, 3), 1f);
        addView(channels, -1, -2);
    }

    private TextView label(int size) {
        TextView line = new TextView(getContext());
        line.setTextSize(size);
        line.setSingleLine(false);
        line.setEllipsize(null);
        return line;
    }

    private static RouteStatus.Track inspect(AudioTrack track) {
        if (track == null) return null;
        try {
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return null;
            int stream = track.getStreamType();
            int usage = -1;
            if (Build.VERSION.SDK_INT >= 29) {
                try {
                    usage = track.getAudioAttributes().getUsage();
                } catch (RuntimeException | LinkageError unsupported) {
                    // Some head units only expose their legacy stream number.
                }
            }
            if (track.getState() != AudioTrack.STATE_INITIALIZED) return null;
            return new RouteStatus.Track(stream, usage);
        } catch (RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    public static RouteStatus snapshot(int mode, int selected, int cachedTts, int selectedTts,
                                  RouteStatus.Port mediaPort, RouteStatus.Port navPort,
                                  AudioTrack media, AudioTrack nav) {
        RouteStatus.Track music = mode == 1 || mode == 2 ? inspect(media) : null;
        RouteStatus.Track guide = mode == 2 ? inspect(nav) : null;
        return new RouteStatus(mode, selected, cachedTts, selectedTts, mediaPort, navPort,
                music, guide);
    }

    /** Wrap before the entire status rather than splitting the last Chinese character off. */
    private static final class StateTitle extends TextView {
        private CharSequence wide, narrow;
        private boolean stacked;

        StateTitle(Context context) {
            super(context);
            setTextSize(18);
            setSingleLine(false);
            setEllipsize(null);
        }

        private static CharSequence title(String state, String separator, int accent) {
            String prefix = "音轨状态";
            SpannableString line = new SpannableString(prefix + separator + state);
            line.setSpan(new ForegroundColorSpan(accent), prefix.length(), line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setSpan(new RelativeSizeSpan(0.94f), prefix.length(), line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return line;
        }

        void bind(String state, int primary, int accent) {
            setTextColor(primary);
            wide = title(state, "  ·  ", accent);
            narrow = title(state, "\n", accent);
            setText(stacked ? narrow : wide);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            if (wide != null) {
                boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                        && Layout.getDesiredWidth(wide, getPaint()) > MeasureSpec.getSize(widthSpec);
                if (stack != stacked) {
                    stacked = stack;
                    setText(stack ? narrow : wide);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private void paintStatus() {
        frame(this);
        setPadding(dp(this,18), dp(this,9), dp(this,14), dp(this,9));
        int primary = color(this, 0x7f0600e1, 0xff1c1c1e);
        int secondary = color(this, 0x7f0600e2, 0xff5a6474);
        int accent = color(this, 0x7f06001b, 0xff245a9c);
        heading.bind(status == null ? "未确认" : status.stateLabel(), primary, accent);
        hint.setTextColor(secondary);
        hint.setText(status == null ? "暂时读不到音轨，请稍后刷新" : status.guidance());
        String detail = status == null ? "" : status.details();
        channels.setTextColor(primary);
        channels.setText(detail);
        channels.setVisibility(detail.isEmpty() ? GONE : VISIBLE);
        refresh.setTextColor(accent);
        int rgb = accent & 0xffffff;
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, rounded(this, rgb | 0x47000000, 14));
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(this, rgb | 0x36000000, 14));
        bg.addState(new int[0], rounded(this, rgb | 0x18000000, 14));
        refresh.setBackground(bg);
        refresh.setPadding(dp(this,12), dp(this,6), dp(this,12), dp(this,6));
    }

    @Override protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        paintStatus();
    }

    public static void show(View page, TextView sample, RouteStatus snapshot, Refresh callback) {
        try {
            if (page == null || sample == null) return;
            View container = page.findViewWithTag("carplay_card");
            if (!(container instanceof LinearLayout)) return;
            LinearLayout card = (LinearLayout) container;
            if (card.getOrientation() != VERTICAL) return;
            View previous = card.findViewWithTag(TAG);
            if (previous != null && !(previous instanceof RoutePanel)) return;
            RoutePanel panel = previous == null ? new RoutePanel(card.getContext()) : (RoutePanel) previous;
            panel.source = callback;
            panel.status = snapshot;
            panel.paintStatus();
            if (previous == null) {
                LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                params.topMargin = dp(card, 4);
                params.bottomMargin = dp(card, 10);
                card.addView(panel, 0, params);
            }
            AudioOptions.fit(card);
        } catch (RuntimeException | LinkageError unsupported) {
            // Keep the stock settings usable on head units with unexpected layouts.
        }
    }
}
