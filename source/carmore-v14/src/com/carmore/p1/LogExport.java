// SPDX-License-Identifier: GPL-3.0-only
package com.carmore.p1;

import android.Manifest;
import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;

/** A headless framework fragment owns the picker result, including on Android 8.1.
 * The host's AndroidX FragmentActivity.onActivityResult is final. */
@SuppressWarnings("deprecation")
public final class LogExport extends Fragment {
    private static final String TAG = "carmore.log.export";
    private static final int CREATE = 0x4c32, STORAGE = 0x4c33, PAGE = 16;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Manual.Panel panel;
    private byte[] bytes;
    private String name;
    private int awaiting;
    private Runnable deferred;

    public LogExport() {}

    public static void choose(Activity a, byte[] utf8, String filename) {
        if (!Manual.visible(a)) return;
        if (utf8 == null || utf8.length == 0) {
            Toast.makeText(a,"暂无可保存的日志",Toast.LENGTH_SHORT).show();
            return;
        }
        FragmentManager fm = a.getFragmentManager();
        LogExport f = (LogExport)fm.findFragmentByTag(TAG);
        if (f == null) {
            f = new LogExport();
            try {
                // API 19–23 do not have commitNow().
                fm.beginTransaction().add(f,TAG).commit();
                fm.executePendingTransactions();
            } catch (IllegalStateException e) {
                Toast.makeText(a,"请返回设置页后重试",Toast.LENGTH_SHORT).show();
                return;
            }
        }
        if (f.bytes != null || f.panel != null || !f.isAdded()) return;
        f.bytes = utf8.clone();
        f.name = filename != null && filename.matches("[\\p{L}\\p{N}_][-\\p{L}\\p{N}_. ]{0,74}\\.txt")
                ? filename : "CarMore-log.txt";
        f.present(f::menu);
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Keep a snapshot across rotation only. Never put report bytes in a Bundle.
        setRetainInstance(true);
    }

    @Override public void onResume() {
        super.onResume();
        Runnable task = deferred;
        deferred = null;
        if (task != null) present(task);
    }

    @Override public void onDetach() {
        if (panel != null) finish(panel);
        super.onDetach();
    }

    @Override public void onDestroy() {
        bytes = null;
        deferred = null;
        awaiting = 0;
        super.onDestroy();
    }

    private void present(Runnable task) {
        if (bytes == null) return;
        if (isResumed() && Manual.visible(getActivity())) task.run();
        else deferred = task;
    }

    private Manual.Panel panel(String title) {
        Manual.Panel p = new Manual.Panel(getActivity()).setTitle(title);
        panel = p;
        return p.setOnCancelListener(d -> finish(p));
    }

    // Consume the exact panel once, even if two taps were already queued.
    private boolean take(Manual.Panel p) {
        if (panel != p) return false;
        panel = null;
        p.dismiss();
        return true;
    }

    private void finish(Manual.Panel p) {
        if (take(p)) bytes = null;
    }

    private void menu() {
        Manual.Panel p = panel("保存日志");
        p.setMessage("请选择保存位置\n" + name)
            .setNeutralButton("车机目录",v -> { if (take(p)) locations(null); })
            .setNegativeButton("取消",(d,w) -> finish(p))
            .setPositiveButton("系统选择",(d,w) -> { if (take(p)) systemPicker(); }).show();
    }

    private void systemPicker() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE,name);
        awaiting = CREATE;
        try { startActivityForResult(i,CREATE); }
        catch (RuntimeException e) {
            awaiting = 0;
            locations("系统文件选择器不可用，请选择车机目录。");
        }
    }

    @Override public void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request != CREATE || awaiting != CREATE || bytes == null) return;
        awaiting = 0;
        if (result == Activity.RESULT_CANCELED) { bytes = null; return; }
        Uri uri = data == null ? null : data.getData();
        if (result != Activity.RESULT_OK || uri == null || !"content".equals(uri.getScheme())
                || uri.getAuthority() == null || uri.getAuthority().isEmpty() || uri.getLastPathSegment()==null) {
            present(() -> locations("未取得有效的保存位置，请选择车机目录。"));
            return;
        }
        present(() -> writeDocument(uri));
    }

    private void writeDocument(Uri uri) {
        ContentResolver resolver = getActivity().getApplicationContext().getContentResolver();
        byte[] report = bytes;
        new Thread(() -> {
            // A documents provider may rename the file. Do not present the requested
            // title as its real path or disclose URI query tokens.
            String target = uri.getAuthority() + " / " + uri.getLastPathSegment();
            try {
                // CREATE_DOCUMENT supplies a new document. Refuse a provider returning a used file.
                String[] projection = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
                try (Cursor c = resolver.query(uri,projection,null,null,null)) {
                    if (c != null && c.moveToFirst()) {
                        int display = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (display >= 0 && !c.isNull(display) && !"com.android.externalstorage.documents".equals(uri.getAuthority()))
                            target = uri.getAuthority() + " / " + c.getString(display);
                        int size = c.getColumnIndex(OpenableColumns.SIZE);
                        if (size >= 0 && !c.isNull(size) && c.getLong(size)>0) throw new IOException();
                    }
                }
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) throw new IOException();
                    out.write(report);
                }
                result(true,target);
            } catch (IOException | RuntimeException e) { result(false,target); }
        },"CarMore-document").start();
    }

    private void locations(String reason) {
        boolean legacy = Build.VERSION.SDK_INT <= 28;
        String text = legacy ? "可浏览车机公共存储或应用专用目录。"
                : "公共存储请用系统选择。本页可浏览应用专用目录。";
        Manual.Panel p = panel("车机目录");
        p.setMessage((reason == null ? "" : reason+"\n") + text + "卸载应用时，专用目录会被删除。");
        if (legacy) p.setNeutralButton("公共存储",v -> { if (take(p)) shared(); });
        p.setNegativeButton("取消",(d,w) -> finish(p))
            .setPositiveButton("应用目录",(d,w) -> { if (take(p)) browse(false,null,null); }).show();
    }

    private void shared() {
        if (Build.VERSION.SDK_INT >= 23 && getActivity().checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            awaiting = STORAGE;
            try { requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE); }
            catch (RuntimeException e) {
                awaiting = 0;
                locations("无法申请存储权限，可改选应用目录。");
            }
            return;
        }
        browse(true,null,null);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request != STORAGE || awaiting != STORAGE || bytes == null) return;
        awaiting = 0;
        if (permissions.length == 1 && Manifest.permission.WRITE_EXTERNAL_STORAGE.equals(permissions[0])
                && results.length == 1 && results[0] == PackageManager.PERMISSION_GRANTED)
            present(() -> browse(true,null,null));
        else present(() -> locations("未授权公共存储，可改选应用目录。"));
    }

    private void browse(boolean shared, File boundary, File folder) {
        Context app = getActivity().getApplicationContext();
        new Thread(() -> {
            try {
                File base = boundary != null ? boundary :
                        (shared ? Environment.getExternalStorageDirectory() : app.getExternalFilesDir(null));
                if (base == null) throw new IOException();
                File root = base.getCanonicalFile();
                File dir = folder == null ? root : folder;
                checkFolder(root,dir);
                File[] children = dir.listFiles();
                if (children == null) throw new IOException();
                ArrayList<File> dirs = new ArrayList<>();
                for (File child : children)
                    if (!child.isHidden() && child.isDirectory() && child.equals(child.getCanonicalFile())) dirs.add(child);
                Collections.sort(dirs);
                ui.post(() -> present(() -> folders(shared,root,dir,dirs,0)));
            } catch (IOException | RuntimeException e) {
                ui.post(() -> present(() -> locations("此目录不可用，请重新选择。")));
            }
        },"CarMore-folders").start();
    }

    private void folders(boolean shared, File root, File dir, ArrayList<File> dirs, int start) {
        Activity a = getActivity();
        Manual.Panel p = panel("选择文件夹");
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        TextView style = Manual.optionStyle(a);
        TextView path = new TextView(a);
        Manual.matchText(path,style);
        path.setText(dir.getAbsolutePath());
        list.addView(path,-1,-2);
        if (start > 0) row(p,list,style,"上一页",() -> folders(shared,root,dir,dirs,start-PAGE));
        for (int i=start; i<Math.min(dirs.size(),start+PAGE); i++) {
            File child = dirs.get(i);
            row(p,list,style,child.getName()+"  ›",() -> browse(shared,root,child));
        }
        if (start+PAGE < dirs.size())
            row(p,list,style,"下一页",() -> folders(shared,root,dir,dirs,start+PAGE));
        p.setView(list)
            .setNeutralButton("上一级",v -> {
                if (!take(p)) return;
                if (dir.equals(root)) locations(null);
                else browse(shared,root,dir.getParentFile());
            })
            .setNegativeButton("取消",(d,w) -> finish(p))
            .setPositiveButton("保存至此",(d,w) -> {
                if (take(p)) save(root,dir,bytes,name);
            }).show();
    }

    private void row(Manual.Panel p, LinearLayout list, TextView style, String title, Runnable click) {
        Context c = list.getContext();
        TextView row = new TextView(c);
        Manual.matchText(row,style);
        row.setText(title);
        row.setSingleLine();
        row.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(0x7f0800b6);
        row.setMinHeight(Manual.dp(c,52));
        row.setPadding(Manual.dp(c,12),0,Manual.dp(c,12),0);
        row.setFocusable(true);
        row.setOnClickListener(v -> { if (take(p)) click.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = Manual.dp(c,6);
        list.addView(row,lp);
    }

    private static void checkFolder(File root, File dir) throws IOException {
        if (!dir.isDirectory() || !dir.equals(dir.getCanonicalFile()) || root.getParent() == null
                || !(dir.equals(root) || dir.getPath().startsWith(root.getPath()+File.separator)))
            throw new IOException();
    }

    // Keep the NIO.2 references out of the class loaded on older Android versions.
    private static final class Api26 {
        static OutputStream create(File file) throws IOException {
            try {
                return java.nio.file.Files.newOutputStream(file.toPath(),
                        java.nio.file.StandardOpenOption.CREATE_NEW, java.nio.file.StandardOpenOption.WRITE);
            } catch (java.nio.file.FileAlreadyExistsException exists) { return null; }
        }
    }

    private static OutputStream create(File file) throws IOException {
        if (Build.VERSION.SDK_INT >= 26) return Api26.create(file);
        if (!file.createNewFile()) return null;
        if (!file.equals(file.getCanonicalFile())) throw new IOException();
        return new FileOutputStream(file);
    }

    private void save(File root, File dir, byte[] report, String filename) {
        new Thread(() -> {
            File file = new File(dir,filename);
            try {
                for (int i=0; i<=999; i++) {
                    if (i>0) file = new File(dir,filename.substring(0,filename.length()-4)+" ("+i+").txt");
                    checkFolder(root,dir);
                    OutputStream created = create(file);
                    if (created == null) continue;
                    try (OutputStream out = created) { out.write(report); }
                    catch (IOException | RuntimeException e) {
                        if (file.equals(file.getCanonicalFile())) file.delete();
                        throw e;
                    }
                    result(true,file.getAbsolutePath());
                    return;
                }
                result(false,dir.getAbsolutePath());
            } catch (IOException | RuntimeException e) { result(false,file.getAbsolutePath()); }
        },"CarMore-save").start();
    }

    private void result(boolean ok, String target) {
        ui.post(() -> present(() -> {
            Manual.Panel p = panel(ok ? "日志已保存" : "日志保存失败");
            p.setMessage(target).setPositiveButton("关闭",(d,w) -> finish(p)).show();
        }));
    }
}
