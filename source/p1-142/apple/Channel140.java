package com.carmore.app;

import android.content.Context;
import android.os.Build;
import com.carmore.shaded.jk1;
import com.carmore.shaded.kk1;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import android.util.AtomicFile;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** An independent, atomically replaced byte. Both the settings process and
 * the projection host read from disk, without caching wireless credentials. */
public final class Channel140 implements CompoundButton.OnCheckedChangeListener, View.OnClickListener {
    private static final String FILE = "direct-channel-140";
    public static final String TITLE = "直连优先尝试信道 149";
    private final Switch control;
    private boolean saved;

    private static WeakReference<Object> trial;

    public static boolean available() {
        return Build.VERSION.SDK_INT == 27 && Build.MODEL != null
                && "B9560".equalsIgnoreCase(Build.MODEL.trim());
    }

    private static boolean fixed(Object entry, int frequency) {
        if (!(entry instanceof kk1)) return false;
        kk1 request = (kk1) entry;
        return request.f() == jk1.J5 && Integer.valueOf(frequency).equals(request.e());
    }

    private static synchronized boolean reserve(Object owner, boolean optedIn) {
        // Leave the next eligible attempt unchanged if the previous attempt
        // never reached an active CarPlay session. No retries are added here.
        if (!optedIn || trial != null) {
            trial = null;
            return false;
        }
        trial = new WeakReference<>(owner);
        return true;
    }

    public static synchronized void confirm(Object owner) {
        if (trial != null && trial.get() == owner) trial = null;
    }

    public static List<?> plan(Context app, Object owner, List<?> original, boolean automatic) {
        if (!available() || owner == null) return original;
        List<?> result = original;
        String mode = "preserve";
        if (automatic && original != null && original.size() >= 2
                && fixed(original.get(0), 5180) && fixed(original.get(1), 5745)) {
            boolean optedIn = enabled(app);
            if (reserve(owner, optedIn)) {
                ArrayList<Object> copy = new ArrayList<>(original);
                Collections.swap(copy, 0, 1);
                result = copy;
                mode = "try149";
            } else {
                mode = optedIn ? "retry_default" : "standard";
            }
        }
        try {
            CarPlayDiagnostics.INSTANCE.event(app, "music channel140 plan=" + mode);
        } catch (RuntimeException ignored) { /* Optional diagnostics only. */ }
        return result;
    }

    private static File file(Context context) throws IOException {
        File dir = context.getFilesDir();
        if (dir == null) throw new IOException();
        return new File(dir, FILE);
    }

    public static boolean enabled(Context context) {
        try {
            File path = file(context);
            if (!path.exists() && !new File(path.getPath()+".bak").exists()) return true;
            if (path.isDirectory()) return false;
            try (FileInputStream in = new AtomicFile(path).openRead()) {
                return in.read() == '1' && in.read() == -1;
            }
        } catch (IOException | RuntimeException invalid) {
            // Keep the normal radio order on storage errors.
            return false;
        }
    }

    private static boolean save(Context context, boolean value) {
        try {
            File path = file(context);
            if (path.exists() && !path.isFile()) return false;
            AtomicFile setting = new AtomicFile(path);
            FileOutputStream out = setting.startWrite();
            try {
                out.write(value ? '1' : '0');
                setting.finishWrite(out);
            } catch (IOException | RuntimeException failure) {
                setting.failWrite(out);
                return false;
            }
            return enabled(context) == value;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    private Channel140(Switch toggle) {
        control = toggle;
        saved = enabled(toggle.getContext());
        control.setContentDescription(TITLE);
        control.setChecked(saved);
        control.setOnCheckedChangeListener(this);
    }

    public static void bind(LinearLayout card, View row, Switch toggle, int secondary) {
        Channel140 listener = new Channel140(toggle);
        Context context = card.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        row.setMinimumHeight(Math.round(48 * density));
        toggle.setMinimumHeight(Math.round(48 * density));
        card.addView(row);
        TextView hint = new TextView(context);
        hint.setText("自动选频时生效，下次直连时尝试。音乐仍卡顿或连接困难时可关闭。");
        hint.setTextSize(13);
        hint.setTextColor(secondary);
        hint.setPadding(0, Math.round(4 * density), 0, 0);
        card.addView(hint);
        // Reuse the activity's labelRow, themed switch and rounded card.
        // Leave their backgrounds alone in the pressed state.
        row.setOnClickListener(listener);
        card.setOnClickListener(listener);
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override public void onClick(View view) { control.performClick(); }

    @Override public void onCheckedChanged(CompoundButton button, boolean next) {
        if (next == saved) return;
        if (save(button.getContext(), next)) {
            saved = next;
        } else {
            button.setChecked(saved);
            Toast.makeText(button.getContext(), "信道设置保存失败，请重试", Toast.LENGTH_SHORT).show();
        }
    }
}
