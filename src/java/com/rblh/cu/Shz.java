package com.rblh.cu;

import android.content.pm.PackageManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;

/**
 * Shizuku / Sui 提供的 ADB（shell）或 root 级权限，用于访问 Android 13+ 下受限的 /data 目录。
 * 只做静默检查：有权限就用，没有就自动发起一次请求（不弹自家对话框）。
 */
public class Shz {
    public static final int REQ = 4701;
    private static boolean sInited;
    private static boolean sRequested;

    public static boolean alive() {
        try {
            return rikka.shizuku.Shizuku.pingBinder();
        } catch (Throwable th) {
            return false;
        }
    }

    public static boolean granted() {
        try {
            if (!alive() || rikka.shizuku.Shizuku.isPreV11()) {
                return false;
            }
            return rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable th) {
            return false;
        }
    }

    public static int uid() {
        try {
            return rikka.shizuku.Shizuku.getUid();
        } catch (Throwable th) {
            return -1;
        }
    }

    public static void init() {
        if (sInited) {
            return;
        }
        sInited = true;
        try {
            rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(new rikka.shizuku.Shizuku.OnBinderReceivedListener() {
                @Override
                public void onBinderReceived() {
                    requestIfNeeded();
                }
            });
            rikka.shizuku.Shizuku.addRequestPermissionResultListener(new rikka.shizuku.Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    try {
                        Root.resetCache();
                    } catch (Throwable th) {
                    }
                }
            });
        } catch (Throwable th) {
        }
        requestIfNeeded();
    }

    private static void requestIfNeeded() {
        try {
            if (!alive() || rikka.shizuku.Shizuku.isPreV11()) {
                return;
            }
            if (rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                Root.resetCache();
                return;
            }
            if (sRequested || rikka.shizuku.Shizuku.shouldShowRequestPermissionRationale()) {
                return;
            }
            sRequested = true;
            rikka.shizuku.Shizuku.requestPermission(REQ);
        } catch (Throwable th) {
        }
    }

    /** 用 Shizuku 的身份跑一条 shell 命令（shell uid 或 root uid，取决于 Shizuku 的启动方式）。 */
    public static String exec(String cmd) {
        try {
            Method m = rikka.shizuku.Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            Process p = (Process) m.invoke(null, new String[]{"/system/bin/sh", "-c", cmd}, null, null);
            String out = read(p.getInputStream());
            String err = read(p.getErrorStream());
            p.waitFor();
            Root.lastOut = "cmd=" + cmd + " | out=" + out + " | err=" + err;
            return out == null ? "" : out;
        } catch (Throwable th) {
            Root.lastOut = "cmd=" + cmd + " | shizuku exception=" + th;
            return "";
        }
    }

    static String read(InputStream in) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = in.read(b)) > 0) {
                bos.write(b, 0, n);
            }
            in.close();
            return bos.toString("UTF-8");
        } catch (Throwable th) {
            return "";
        }
    }
}
