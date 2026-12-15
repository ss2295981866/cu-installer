package com.rblh.cu;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

/* loaded from: classes.dex */
public class Root {
    public static final String GAMESIR_GAME_DIR = "/data/user/0/com.xiaoji.egggame/files/Steam/steamapps/common/Casualties Unknown";
    public static final String GAMESIR_GAME_DIR_DEMO = "/data/user/0/com.xiaoji.egggame/files/Steam/steamapps/common/Casualties Unknown Demo";
    private static Boolean cached = null;
    public static String lastOut = "";

    private static long cachedAt = 0L;

    private static int backend = 0;
    private static long backendAt = 0L;

    public static void resetCache() {
        cached = null;
        cachedAt = 0L;
        backend = 0;
        backendAt = 0L;
    }

    /** 1=su(root，最高)，2=Shizuku(ADB/root)，3=无。5 秒缓存。 */
    private static int backend() {
        if (backend != 0 && System.currentTimeMillis() - backendAt < 5000L) {
            return backend;
        }
        backendAt = System.currentTimeMillis();
        if (suAvailable()) {
            backend = 1;
        } else if (Shz.granted()) {
            backend = 2;
        } else {
            backend = 3;
        }
        return backend;
    }

    /** root（su）是否可用。5 秒缓存。 */
    public static boolean suAvailable() {
        try {
            Process processExec = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            String str = read(processExec.getInputStream());
            processExec.waitFor();
            return str != null && str.contains("uid=0");
        } catch (Throwable th) {
            return false;
        }
    }

    /** 是否具备特权（root 或 Shizuku/ADB）。默认优先 root。 */
    public static boolean available() {
        return backend() != 3;
    }

    private static boolean useShizuku() {
        return backend() == 2;
    }

    public static String exec(String str) {
        if (useShizuku()) {
            return Shz.exec(str);
        }
        try {
            Process processExec = Runtime.getRuntime().exec(new String[]{"su", "-c", str});
            String str2 = read(processExec.getInputStream());
            String str3 = read(processExec.getErrorStream());
            processExec.waitFor();
            lastOut = "cmd=" + str + " | out=" + str2 + " | err=" + str3;
            return str2 == null ? "" : str2;
        } catch (Throwable th) {
            lastOut = "cmd=" + str + " | exception=" + th;
            return "";
        }
    }

    public static String execNs(String str) {
        if (useShizuku()) {
            // Shizuku 是 root 身份时也能进全局挂载命名空间；ADB 身份则直接执行
            if (Shz.uid() == 0) {
                String out = Shz.exec("nsenter -t 1 -m -- sh -c " + shellQuote(str));
                if (out != null && out.length() > 0) {
                    return out;
                }
            }
            return Shz.exec(str);
        }
        return exec("nsenter -t 1 -m -- sh -c " + shellQuote(str));
    }

    public static String quote(String str) {
        return shellQuote(str);
    }

    private static String shellQuote(String str) {
        return "'" + str.replace("'", "'\\''") + "'";
    }

    private static String read(InputStream inputStream) {
        try {
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            byte[] bArr = new byte[4096];
            while (true) {
                int i = inputStream.read(bArr);
                if (i > 0) {
                    byteArrayOutputStream.write(bArr, 0, i);
                } else {
                    try {
                        break;
                    } catch (Throwable th) {
                    }
                }
            }
            inputStream.close();
            return byteArrayOutputStream.toString("UTF-8");
        } catch (Throwable th2) {
            return "";
        }
    }

    public static boolean exists(String str) {
        return execNs("test -e " + shellQuote(str) + " && echo YES || echo NO").contains("YES");
    }

    public static String[] list(String str) {
        String strExecNs = execNs("ls " + shellQuote(str) + " 2>/dev/null");
        if (strExecNs == null || strExecNs.trim().length() == 0) {
            return new String[0];
        }
        return strExecNs.trim().split("\n");
    }

    public static boolean rename(String str, String str2) {
        return execNs("mv -f " + shellQuote(str) + " " + shellQuote(str2) + "; echo DONE").contains("DONE");
    }

    public static boolean remove(String str) {
        return execNs("rm -rf " + shellQuote(str) + "; echo DONE").contains("DONE");
    }

    public static boolean copyFile(File file, String str) {
        String dest = shellQuote(str);
        return execNs("mkdir -p \"$(dirname " + dest + ")\" && cp -f " + shellQuote(file.getAbsolutePath()) + " " + dest
                + " && OWN=$(stat -c %u \"$(dirname " + dest + ")\") && chown \"$OWN:$OWN\" " + dest
                + " && chmod 644 " + dest + " && echo DONE").contains("DONE");
    }

    public static boolean copyDir(File file, String str) {
        String str2 = "/data/local/tmp/cui_dir_" + System.currentTimeMillis();
        return execNs("mkdir -p " + shellQuote(str2) + " && cd " + shellQuote(file.getParent()) + " && tar -cf " + shellQuote(str2 + "/a.tar") + " " + shellQuote(file.getName()) + " 2>/dev/null && mkdir -p " + shellQuote(str) + " && cd " + shellQuote(str) + " && tar -xf " + shellQuote(str2 + "/a.tar") + " 2>/dev/null; rm -rf " + shellQuote(str2) + "; echo DONE").contains("DONE");
    }

    public static boolean copyDirContents(File file, String str) {
        String dest = shellQuote(str);
        return execNs("mkdir -p " + dest + " && cp -rf " + shellQuote(file.getAbsolutePath()) + "/. " + dest + "/"
                + " && OWN=$(stat -c %u \"$(dirname " + dest + ")\") && chown -R \"$OWN:$OWN\" " + dest
                + " && chmod -R u+rwX,go+rX " + dest
                + " && echo DONE").contains("DONE");
    }

    private static void copyTo(File file, String str) throws Exception {
        FileInputStream fileInputStream = new FileInputStream(file);
        FileOutputStream fileOutputStream = new FileOutputStream(str);
        try {
            byte[] bArr = new byte[65536];
            while (true) {
                int i = fileInputStream.read(bArr);
                if (i > 0) {
                    fileOutputStream.write(bArr, 0, i);
                } else {
                    try {
                        break;
                    } catch (Throwable th) {
                    }
                }
            }
            fileInputStream.close();
            fileOutputStream.close();
            File file2 = new File(str);
            file2.setReadable(true, false);
            file2.setExecutable(false, false);
        } catch (Throwable th2) {
            try {
                fileInputStream.close();
            } catch (Throwable th3) {
            }
            fileOutputStream.close();
            throw th2;
        }
    }
}
