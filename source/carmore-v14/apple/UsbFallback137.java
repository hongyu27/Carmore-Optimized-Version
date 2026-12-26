package com.carmore.app;

import android.content.Context;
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
public final class UsbFallback137 implements CompoundButton.OnCheckedChangeListener, View.OnClickListener {
    private static final String FILE = "usb-fallback-137";
    public static final String TITLE = "USB 断开后自动切换无线 CarPlay";
    private final Switch control;
    private boolean saved;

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
            // A damaged setting must not trigger an unexpected radio start.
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

    private UsbFallback137(Switch toggle) {
        control = toggle;
        saved = enabled(toggle.getContext());
        control.setContentDescription(TITLE);
        control.setChecked(saved);
        control.setOnCheckedChangeListener(this);
    }

    public static void bind(LinearLayout card, View row, Switch toggle, int secondary) {
        UsbFallback137 listener = new UsbFallback137(toggle);
        Context context = card.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        row.setMinimumHeight(Math.round(48 * density));
        toggle.setMinimumHeight(Math.round(48 * density));
        card.addView(row);
        TextView hint = new TextView(context);
        hint.setText("关闭此项后，拔线将返回 CarMore 首页。自动切换需先启用无线 CarPlay。");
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
            Toast.makeText(button.getContext(), "USB 断开设置保存失败，请重试", Toast.LENGTH_SHORT).show();
        }
    }
}
