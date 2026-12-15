package com.rblh.cu;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import com.rblh.cu.Packer;
import com.rblh.cu.Skin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/* loaded from: classes.dex */
public class Instances {
    public static final int REQ = 9201;
    public static final int REQ_DIR = 9202;

    public static void attach(final Activity activity, LinearLayout linearLayout) {
        try {
            LinearLayout linearLayoutCard = Ui.card(activity);
            linearLayoutCard.addView(Ui.cardHeader(activity, "游戏实例", "切换实例或选择已有游戏目录。"));
            linearLayoutCard.addView(Ui.desc(activity, summary()));
            linearLayoutCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Instances.manage(activity);
                }
            });
            linearLayout.addView(linearLayoutCard);
            if (sScanCache == null || System.currentTimeMillis() - sScanAt > 20000L) {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            scan();
                        } catch (Throwable th) {
                        }
                    }
                }).start();
            }
        } catch (Throwable th) {
        }
    }

    static String summary() {
        File fileGameDir = Core.gameDir();
        String base = "当前：" + (fileGameDir == null ? "?" : fileGameDir.getName());
        if (sScanCache != null && System.currentTimeMillis() - sScanAt < 20000L) {
            return base + "\u3000共 " + sScanCache.size() + " 个实例";
        }
        return base;
    }

    static boolean hasExe(File file) {
        if (new File(file, "CasualtiesUnknown.exe").isFile()) {
            return true;
        }
        File[] fileArrListFiles = file.listFiles();
        if (fileArrListFiles == null) {
            return false;
        }
        for (int i = 0; i < fileArrListFiles.length; i++) {
            if (fileArrListFiles[i].isFile() && fileArrListFiles[i].getName().equalsIgnoreCase("CasualtiesUnknown.exe")) {
                return true;
            }
        }
        return false;
    }

    static void add(List<File> list, File file) {
        String absolutePath = file.getAbsolutePath();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getAbsolutePath().equals(absolutePath)) {
                return;
            }
        }
        list.add(file);
    }

    private static List<File> sScanCache;
    private static long sScanAt;

    static void invalidate() {
        sScanCache = null;
        sScanAt = 0L;
    }

    static List<File> scan() {
        long now = System.currentTimeMillis();
        if (sScanCache != null && now - sScanAt < 20000L) {
            return sScanCache;
        }
        ArrayList arrayList = new ArrayList();
        String[] strArr = {Core.SD, Core.SD + "/Download", Core.SD + "/Documents", Core.SD + "/Games", Core.SD + "/PC", Core.SD + "/游戏"};
        for (int i = 0; i < 6; i++) {
            File file = new File(strArr[i]);
            if (!file.isDirectory()) {
                continue;
            }
            if (hasExe(file)) {
                add(arrayList, file);
            }
            File[] fileArrListFiles = file.listFiles();
            if (fileArrListFiles == null) {
                continue;
            }
            for (int i2 = 0; i2 < fileArrListFiles.length; i2++) {
                if (fileArrListFiles[i2].isDirectory() && (hasExe(fileArrListFiles[i2]) || isBep(fileArrListFiles[i2]))) {
                    add(arrayList, fileArrListFiles[i2]);
                }
            }
            scanDeep(file, arrayList, 0);
        }
        sScanCache = arrayList;
        sScanAt = now;
        return arrayList;
    }

    /** 再往下一层找（兼容游戏目录放在 BepInEx 里的移植版）。 */
    private static void scanDeep(File dir, List<File> out, int depth) {
        if (dir == null || depth > 1 || !dir.isDirectory()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            File one = children[i];
            if (!one.isDirectory()) {
                continue;
            }
            String name = one.getName();
            if (name.startsWith(".") || name.equalsIgnoreCase("Android") || name.equalsIgnoreCase("DCIM")
                    || name.equalsIgnoreCase("Pictures") || name.equalsIgnoreCase("Music") || name.equalsIgnoreCase("Movies")) {
                continue;
            }
            File[] inner = one.listFiles();
            if (inner == null) {
                continue;
            }
            boolean found = false;
            for (int k = 0; k < inner.length; k++) {
                if (inner[k].isDirectory() && hasExe(inner[k])) {
                    add(out, inner[k]);
                    found = true;
                }
            }
            if (!found) {
                scanDeep(one, out, depth + 1);
            }
        }
    }

    static int activeIndex(List<File> list) {
        File fileGameDir = Core.gameDir();
        if (fileGameDir == null) {
            return -1;
        }
        String absolutePath = fileGameDir.getAbsolutePath();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).getAbsolutePath().equals(absolutePath)) {
                return i;
            }
        }
        return -1;
    }

    static void manage(final Activity activity) {
        // 扫描放后台做，避免在设置页/点按钮时卡住界面
        if (sScanCache != null && System.currentTimeMillis() - sScanAt < 20000L) {
            showManage(activity, sScanCache);
            return;
        }
        toast(activity, "正在扫描实例…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<File> list = scan();
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!activity.isFinishing()) {
                            showManage(activity, list);
                        }
                    }
                });
            }
        }).start();
    }

    private static void showManage(final Activity activity, final List<File> listScan) {
        int iActiveIndex = activeIndex(listScan);
        String[] strArr = new String[listScan.size() + 1];
        int i = 0;
        while (i < listScan.size()) {
            StringBuilder sb = new StringBuilder();
            sb.append(listScan.get(i).getName());
            sb.append(i == iActiveIndex ? "（当前）" : "");
            strArr[i] = sb.toString();
            i++;
        }
        strArr[listScan.size()] = "＋ 选择游戏目录 / BepInEx 目录…";
        Skin.modal(activity, "游戏实例", strArr, -1, new Skin.Picker() {
            @Override
            public void pick(int i2) {
                if (i2 != listScan.size()) {
                    if (i2 < 0 || i2 >= listScan.size()) {
                        return;
                    }
                    Instances.switchTo(activity, (File) listScan.get(i2));
                    return;
                }
                Instances.pickDir(activity);
            }
        });
    }

    static void switchTo(final Activity activity, final File file) {
        new AlertDialog.Builder(activity).setTitle("切换实例").setMessage("把当前游戏目录切换到：\n" + file.getAbsolutePath()).setPositiveButton("切换", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialogInterface, int i) {
                Core.setCustomDir(activity, file.getAbsolutePath());
                Instances.invalidate();
                activity.recreate();
            }
        }).setNegativeButton("取消", (DialogInterface.OnClickListener) null).show();
    }

    static void pickDir(Activity activity) {
        try {
            Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT_TREE");
            intent.addFlags(1);
            activity.startActivityForResult(intent, REQ_DIR);
        } catch (Throwable th) {
            toast(activity, "打不开目录选择器：" + th);
        }
    }

    static String treePath(Uri uri) {
        String lastPathSegment;
        String str;
        try {
            lastPathSegment = DocumentsContract.getTreeDocumentId(uri);
        } catch (Throwable th) {
            lastPathSegment = null;
        }
        if (lastPathSegment == null) {
            lastPathSegment = uri.getLastPathSegment();
        }
        if (lastPathSegment == null) {
            return null;
        }
        int iIndexOf = lastPathSegment.indexOf(58);
        String strSubstring = iIndexOf >= 0 ? lastPathSegment.substring(0, iIndexOf) : "primary";
        String strSubstring2 = iIndexOf >= 0 ? lastPathSegment.substring(iIndexOf + 1) : "";
        if ("primary".equals(strSubstring)) {
            str = Core.SD;
        } else {
            str = "/storage/" + strSubstring;
        }
        if (strSubstring2.length() == 0) {
            return str;
        }
        return str + "/" + strSubstring2;
    }

    static void pickArchive(Activity activity) {
        try {
            Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
            intent.addCategory("android.intent.category.OPENABLE");
            intent.setType("*/*");
            activity.startActivityForResult(intent, REQ);
        } catch (Throwable th) {
            toast(activity, "打不开文件选择器：" + th);
        }
    }

    public static void onResult(final Activity activity, int i, int i2, Intent intent) {
        if (i2 != -1 || intent == null || intent.getData() == null) {
            return;
        }
        final Uri data = intent.getData();
        if (i == 9202) {
            String strTreePath = treePath(data);
            if (strTreePath == null) {
                toast(activity, "无法识别该目录");
                return;
            }
            File fileFindGame = findGame(new File(strTreePath));
            if (fileFindGame == null) {
                toast(activity, "这个目录里没有找到 CasualtiesUnknown.exe");
                return;
            }
            Core.setCustomDir(activity, fileFindGame.getAbsolutePath());
            toast(activity, "已选择：" + fileFindGame.getAbsolutePath());
            activity.recreate();
            return;
        }
        String strDisplayName = displayName(activity, data);
        if (strDisplayName == null || strDisplayName.length() == 0) {
            strDisplayName = "game.zip";
        }
        final String strSanitize = sanitize(strDisplayName);
        toast(activity, "正在复制压缩包…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File file = new File(activity.getCacheDir(), "import-" + System.currentTimeMillis() + ".bin");
                try {
                    InputStream inputStreamOpenInputStream = activity.getContentResolver().openInputStream(data);
                    FileOutputStream fileOutputStream = new FileOutputStream(file);
                    byte[] bArr = new byte[65536];
                    while (true) {
                        int i3 = inputStreamOpenInputStream.read(bArr);
                        if (i3 <= 0) {
                            fileOutputStream.close();
                            inputStreamOpenInputStream.close();
                            final File fileUniqueDir = Instances.uniqueDir(new File("/storage/emulated/0/Download"), Instances.stripExt(strSanitize));
                            fileUniqueDir.mkdirs();
                            activity.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    Instances.extract(activity, file, fileUniqueDir, strSanitize);
                                }
                            });
                            return;
                        }
                        fileOutputStream.write(bArr, 0, i3);
                    }
                } catch (Throwable th) {
                    Log.e("Instances", "import failed", th);
                    file.delete();
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Instances.toast(activity, "导入失败：" + th);
                        }
                    });
                }
            }
        }).start();
    }

    static void extract(Activity activity, File file, File file2, String str) {
        Log.i("Instances", "extract start " + file.getAbsolutePath() + " -> " + file2.getAbsolutePath() + " (" + file.length() + " bytes)");
        ProgressBar progressBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        TextView textView = new TextView(activity);
        textView.setText("0%");
        textView.setTextColor(-1);
        textView.setTextSize(14.0f);
        TextView textView2 = new TextView(activity);
        textView2.setText(str);
        textView2.setTextColor(-1711276033);
        textView2.setTextSize(12.0f);
        LinearLayout linearLayout = new LinearLayout(activity);
        linearLayout.setOrientation(1);
        int iDp = dp(activity, 20);
        linearLayout.setPadding(iDp, dp(activity, 10), iDp, dp(activity, 6));
        try {
            progressBar.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        } catch (Throwable th) {
        }
        linearLayout.addView(textView);
        linearLayout.addView(progressBar);
        linearLayout.addView(textView2);
        AlertDialog alertDialogCreate = new AlertDialog.Builder(activity).setTitle("正在解压 " + str).setView(linearLayout).setCancelable(false).create();
        alertDialogCreate.show();
        try {
            alertDialogCreate.getWindow().setBackgroundDrawable(new ColorDrawable(-233169628));
        } catch (Throwable th2) {
        }
        new Thread(new AnonymousClass5(file, file2, activity, progressBar, textView, textView2, alertDialogCreate)).start();
    }

    
    static class AnonymousClass5 implements Runnable {
        final /* synthetic */ Activity val$a;
        final /* synthetic */ File val$dest;
        final /* synthetic */ AlertDialog val$dlg;
        final /* synthetic */ ProgressBar val$pb;
        final /* synthetic */ File val$src;
        final /* synthetic */ TextView val$sub;
        final /* synthetic */ TextView val$tv;

        AnonymousClass5(File file, File file2, Activity activity, ProgressBar progressBar, TextView textView, TextView textView2, AlertDialog alertDialog) {
            this.val$src = file;
            this.val$dest = file2;
            this.val$a = activity;
            this.val$pb = progressBar;
            this.val$tv = textView;
            this.val$sub = textView2;
            this.val$dlg = alertDialog;
        }

        @Override
        public void run() {
            try {
                Packer.extract(this.val$src, this.val$dest, new Packer.Progress() {
                    @Override
                    public void on(final int i, final String str) {
                        AnonymousClass5.this.val$a.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                AnonymousClass5.this.val$pb.setProgress(i);
                                AnonymousClass5.this.val$tv.setText(i + "%");
                                AnonymousClass5.this.val$sub.setText(str);
                            }
                        });
                    }
                });
                Log.i("Instances", "extract done, scanning " + this.val$dest.getAbsolutePath());
                final File fileFindGame = Instances.findGame(this.val$dest);
                if (fileFindGame == null) {
                    throw new IOException("压缩包里没找到 CasualtiesUnknown.exe");
                }
                Core.setCustomDir(this.val$a, fileFindGame.getAbsolutePath());
                this.val$src.delete();
                this.val$a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        AnonymousClass5.this.val$dlg.dismiss();
                        Instances.toast(AnonymousClass5.this.val$a, "已安装：" + fileFindGame.getAbsolutePath());
                        AnonymousClass5.this.val$a.recreate();
                    }
                });
            } catch (Throwable th) {
                Log.e("Instances", "extract failed", th);
                this.val$a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        AnonymousClass5.this.val$dlg.dismiss();
                        Instances.toast(AnonymousClass5.this.val$a, "解压失败：" + th.getMessage());
                    }
                });
            }
        }
    }

    /** 这个目录是不是一个「BepInEx 实例」：自身是 BepInEx 根，或下一层有 BepInEx。 */
    static boolean isBep(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return false;
        }
        if (new File(dir, "core/BepInEx.dll").isFile() || new File(dir, "plugins").isDirectory()) {
            return true;
        }
        File b = new File(dir, "BepInEx");
        return b.isDirectory() && (new File(b, "core/BepInEx.dll").isFile() || new File(b, "plugins").isDirectory());
    }

    static File findGame(File file) {
        if (hasExe(file)) {
            return file;
        }
        File deep = findGameDeep(file, 0);
        if (deep != null) {
            return deep;
        }
        // 移植版：允许直接把 BepInEx 目录（或含 BepInEx 的目录）加为实例
        if (isBep(file)) {
            return file;
        }
        File[] list = file.listFiles();
        if (list != null) {
            for (int i = 0; i < list.length; i++) {
                if (list[i].isDirectory() && isBep(list[i])) {
                    return list[i];
                }
            }
        }
        return null;
    }

    /** 递归找游戏目录（最多 3 层），兼容「游戏放在 BepInEx 里」这类移植版结构。 */
    private static File findGameDeep(File dir, int depth) {
        if (dir == null || depth > 3 || !dir.isDirectory()) {
            return null;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory() && hasExe(children[i])) {
                return children[i];
            }
        }
        for (int i = 0; i < children.length; i++) {
            File one = children[i];
            if (!one.isDirectory()) {
                continue;
            }
            String name = one.getName();
            if (name.startsWith(".") || name.equalsIgnoreCase("Android") || name.equalsIgnoreCase("DCIM")
                    || name.equalsIgnoreCase("Pictures") || name.equalsIgnoreCase("Music") || name.equalsIgnoreCase("Movies")) {
                continue;
            }
            File r = findGameDeep(one, depth + 1);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    static File uniqueDir(File file, String str) {
        File file2 = new File(file, str);
        if (!file2.exists()) {
            return file2;
        }
        for (int i = 2; i < 1000; i++) {
            File file3 = new File(file, str + "-" + i);
            if (!file3.exists()) {
                return file3;
            }
        }
        return new File(file, str + "-" + System.currentTimeMillis());
    }

    static String stripExt(String str) {
        String lowerCase = str.toLowerCase();
        String[] strArr = {".tar.gz", ".tgz", ".zip", ".rar", ".7z"};
        for (int i = 0; i < 5; i++) {
            if (lowerCase.endsWith(strArr[i])) {
                return str.substring(0, str.length() - strArr[i].length());
            }
        }
        return str;
    }

    static String sanitize(String str) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < str.length(); i++) {
            char cCharAt = str.charAt(i);
            if (cCharAt == '/' || cCharAt == '\\' || cCharAt == ':' || cCharAt == '*' || cCharAt == '?' || cCharAt == '\"' || cCharAt == '<' || cCharAt == '>' || cCharAt == '|') {
                sb.append('_');
            } else {
                sb.append(cCharAt);
            }
        }
        String strTrim = sb.toString().trim();
        return strTrim.length() == 0 ? "instance" : strTrim;
    }

    static String displayName(android.app.Activity activity, android.net.Uri uri) {
        android.database.Cursor cursor = null;
        try {
            cursor = activity.getContentResolver().query(uri,
                    new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (Throwable th) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable th) {
                }
            }
        }
        String path = uri.getPath();
        return path == null ? null : new java.io.File(path).getName();
    }

    static int dp(Activity activity, int i) {
        return (int) ((i * activity.getResources().getDisplayMetrics().density) + 0.5f);
    }

    static void toast(Activity activity, String str) {
        Toast.makeText(activity, str, 1).show();
    }
}
