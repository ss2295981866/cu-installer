package com.rblh.cu;

import android.app.Activity;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 在线模组：索引（ETag/304 + 本地缓存）、镜像重试下载、size/sha256 校验、按包结构安装。
 */
public class Online {
    public static final String INDEX = "https://rblh.cn/cu/mods.json";
    private static final String UA = "CUInstaller/1.8 (Android)";

    private static long lastFetchAt = 0L;
    private static List<Item> memCache = null;
    private static String memEtag = null;

    public static class Item {
        public String id = "";
        public String name = "";
        public String version = "";
        public String author = "";
        public String summary = "";
        public String category = "";
        public String page = "";
        public String download = "";
        public String bepinexMin = "";
        public String sha256 = "";
        public long size = 0L;
        public List<String> mirrors = new ArrayList<String>();
        public List<String> compat = new ArrayList<String>();

        public String tagText() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < compat.size(); i++) {
                String c = compat.get(i);
                String t = c;
                if ("release".equalsIgnoreCase(c)) {
                    t = "正式版";
                } else if (c != null && c.toLowerCase().startsWith("demo")) {
                    t = "试玩版 " + c.substring(4).replace("-", ".");
                } else if ("unknown".equalsIgnoreCase(c)) {
                    t = "兼容待确认";
                }
                if (sb.length() > 0) {
                    sb.append("  /  ");
                }
                sb.append(t);
            }
            return sb.toString();
        }

        public String stateText() {
            if (Core.bepVersion() != null && bepinexMin.length() > 0) {
                int c = Tools.cmpVer(Tools.ver(Core.bepVersion()), Tools.ver(bepinexMin));
                if (c < 0) {
                    return "需要 BepInEx " + bepinexMin + "，当前 " + Core.bepVersion();
                }
            }
            return "";
        }
    }

    private static final String HOT = "https://rblh.cn/cu/hot.json";
    private static long lastHotAt = 0L;
    private static java.util.Map<String, Integer> hotCache = null;

    /** 下载量（/cu/hot.json），失败返回空表，不影响列表。 */
    public static java.util.Map<String, Integer> counts(Context ctx) {
        long now = System.currentTimeMillis();
        if (hotCache != null && now - lastHotAt < 300000L) {
            return hotCache;
        }
        java.util.Map<String, Integer> map = new java.util.HashMap<String, Integer>();
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(HOT).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(10000);
            c.setRequestProperty("User-Agent", UA);
            String body = readText(c.getInputStream());
            c.disconnect();
            JSONObject root = new JSONObject(body);
            JSONArray arr = root.optJSONArray("mods");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) {
                        map.put(o.optString("id", ""), o.optInt("downloads", 0));
                    }
                }
            }
            lastHotAt = now;
            hotCache = map;
        } catch (Throwable th) {
        }
        return hotCache == null ? map : hotCache;
    }

    public interface Callback {
        void progress(String text);
        void done(boolean ok, String message);
    }

    /** 启动时用本地索引缓存把 slug→显示名补齐（不联网）。 */
    public static void loadCachedNames(Context ctx) {
        try {
            File cache = new File(ctx.getCacheDir(), "mods-index.json");
            if (!cache.isFile()) {
                return;
            }
            List<Item> items = parse(readText(cache));
            android.content.SharedPreferences sp = Core.prefs(ctx);
            JSONObject map = new JSONObject(sp.getString("online_names", "{}"));
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                if (it.id.length() > 0 && it.name.length() > 0) {
                    map.put(it.id, it.name);
                }
            }
            sp.edit().putString("online_names", map.toString()).apply();
        } catch (Throwable th) {
        }
    }

    /** 30 秒内不重复拉取；网络失败回退本地缓存。 */
    public static List<Item> fetch(Context ctx, boolean force) throws Exception {
        long now = System.currentTimeMillis();
        if (!force && memCache != null && now - lastFetchAt < 30000L) {
            return memCache;
        }
        File cache = new File(ctx.getCacheDir(), "mods-index.json");
        File etagFile = new File(ctx.getCacheDir(), "mods-index.etag");
        String cached = null;
        if (cache.isFile()) {
            cached = readText(cache);
        }
        String etag = etagFile.isFile() ? readText(etagFile).trim() : (memEtag == null ? "" : memEtag);
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(INDEX).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json");
            if (etag.length() > 0) {
                c.setRequestProperty("If-None-Match", etag);
            }
            int code = c.getResponseCode();
            if (code == 304) {
                c.disconnect();
                if (cached == null) {
                    throw new java.io.IOException("索引 304 但本地没有缓存");
                }
                lastFetchAt = now;
                memCache = parse(cached);
                return memCache;
            }
            if (code != 200) {
                c.disconnect();
                throw new java.io.IOException("索引返回 HTTP " + code);
            }
            String body = readText(c.getInputStream());
            String newEtag = c.getHeaderField("ETag");
            c.disconnect();
            writeText(cache, body);
            if (newEtag != null) {
                writeText(etagFile, newEtag);
                memEtag = newEtag;
            }
            lastFetchAt = now;
            memCache = parse(body);
            return memCache;
        } catch (Exception netErr) {
            if (cached != null) {
                lastFetchAt = now;
                memCache = parse(cached);
                return memCache;
            }
            throw netErr;
        }
    }

    private static List<Item> parse(String json) throws Exception {
        List<Item> list = new ArrayList<Item>();
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.optJSONArray("mods");
        if (arr == null) {
            return list;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            Item it = new Item();
            it.id = o.optString("id", "");
            it.name = o.optString("name", "");
            it.version = o.optString("version", "");
            it.author = o.optString("author", "");
            it.summary = o.optString("summary", "");
            it.category = o.optString("category", "");
            it.page = o.optString("page", "");
            it.download = o.optString("download", "");
            it.sha256 = o.optString("sha256", "");
            it.size = o.optLong("size", 0L);
            it.bepinexMin = o.optString("bepinex_min", "");
            JSONArray mirrors = o.optJSONArray("mirrors");
            if (mirrors != null) {
                for (int k = 0; k < mirrors.length(); k++) {
                    String m = mirrors.optString(k, "");
                    if (m.length() > 0) {
                        it.mirrors.add(m);
                    }
                }
            }
            if (it.download.length() == 0 && !it.mirrors.isEmpty()) {
                it.download = it.mirrors.remove(0);
            }
            JSONArray compat = o.optJSONArray("compat");
            if (compat != null) {
                for (int k = 0; k < compat.length(); k++) {
                    it.compat.add(compat.optString(k, ""));
                }
            }
            if (it.name.length() > 0 && it.download.length() > 0) {
                list.add(it);
            }
        }
        return list;
    }

    public static void install(final Activity activity, final Item item, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                File tmp = new File(activity.getCacheDir(), "online_" + System.currentTimeMillis());
                File dl = new File(activity.getCacheDir(), "online_" + System.currentTimeMillis() + ext(item.download));
                try {
                    String state = item.stateText();
                    if (state.length() > 0) {
                        throw new java.io.IOException(state + "，请先在模组页更新 BepInEx");
                    }
                    report(cb, "准备下载…");
                    String usedUrl = downloadWithMirrors(item, dl, cb);
                    if (item.size > 0 && dl.length() != item.size) {
                        throw new java.io.IOException("文件大小不符：" + dl.length() + " / " + item.size + "（索引可能过期）");
                    }
                    if (item.sha256 != null && item.sha256.trim().length() > 0) {
                        report(cb, "校验中…");
                        String sha = sha256(dl);
                        if (!sha.equalsIgnoreCase(item.sha256.trim())) {
                            throw new java.io.IOException("sha256 不符，可能是站长还没更新哈希；请稍后再试或联系站长");
                        }
                    }
                    String slug = slugOf(item);
                    String msg;
                    boolean isJson = dl.getName().toLowerCase().endsWith(".json");
            if (!isJson) {
                isJson = looksLikeJsonFile(dl);
            }
            if (isJson) {
                String fn = dl.getName();
                int idx = fn.indexOf("_", fn.indexOf("_") + 1);
                if (fn.startsWith("dl_") && idx > 0) {
                    fn = fn.substring(idx + 1);
                }
                if (!fn.toLowerCase().endsWith(".json")) {
                    fn = fn + ".json";
                }
                File dir = Core.langDir();
                reportDeploy(activity, dl, new File(dir, fn));
                msg = "已导入语言包 " + fn + " → CasualtiesUnknown_Data/Lang";
            } else if (dl.getName().toLowerCase().endsWith(".dll")) {
                        report(cb, "安装中…");
                        File dir = new File(Core.pluginsDir(), slug);
                        if (exists(dir)) {
                            deleteTreeRoot(dir);
                            reportDeploy(activity, emptyDir(), dir);
                        }
                        dir.mkdirs();
                        String fn = baseName(item.download);
                        reportDeploy(activity, dl, new File(dir, fn));
                        msg = "已装进 plugins/" + slug + "/" + fn;
                    } else {
                        tmp.mkdirs();
                        report(cb, "解压中…");
                        Packer.extract(dl, tmp, null);
                        msg = deploy(activity, tmp, slug, item.name);
                    }
                    recordName(activity, slug, item.name);
                    Core.invalidate();
                    String dup = duplicateDlls();
                    if (dup.length() > 0) {
                        msg = msg + "\n注意：plugins 里有同名 dll（" + dup + "），可能互相覆盖";
                    }
                    done(cb, true, msg);
                } catch (Throwable th) {
                    android.util.Log.e("CUOnline", "install failed: " + item.download, th);
                    done(cb, false, String.valueOf(th));
                } finally {
                    deleteTree(tmp);
                    dl.delete();
                }
            }
        }).start();
    }

    /** 给网页下载渠道（N 网）用：文件已在本地，直接按包结构安装。 */
    public static void installLocal(final Activity activity, final File dl, final String slug, final String displayName, final Callback cb) {
        File tmp = new File(activity.getCacheDir(), "local_" + System.currentTimeMillis());
        try {
            String msg;
            if (dl.getName().toLowerCase().endsWith(".dll")) {
                File dir = new File(Core.pluginsDir(), slug);
                if (exists(dir)) {
                    deleteTreeRoot(dir);
                }
                dir.mkdirs();
                String fn = dl.getName();
                int idx = fn.indexOf("_", fn.indexOf("_") + 1);
                if (fn.startsWith("dl_") && idx > 0) {
                    fn = fn.substring(idx + 1);
                }
                reportDeploy(activity, dl, new File(dir, fn));
                msg = "已装进 plugins/" + slug + "/" + fn;
            } else {
                tmp.mkdirs();
                if (cb != null) {
                    cb.progress("解压中…");
                }
                Packer.extract(dl, tmp, null);
                msg = deploy(activity, tmp, slug, displayName);
            }
            recordName(activity, slug, displayName == null ? slug : displayName);
            Core.invalidate();
            String dup = duplicateDlls();
            if (dup.length() > 0) {
                msg = msg + "（注意：plugins 里有同名 dll：" + dup + "）";
            }
            done(cb, true, msg);
        } catch (Throwable th) {
            android.util.Log.e("CUOnline", "installLocal failed", th);
            done(cb, false, String.valueOf(th));
        } finally {
            deleteTree(tmp);
        }
    }

    /** 记住 slug → 中文显示名，模组列表里显示中文名。 */
    public static void recordName(Context ctx, String slug, String name) {
        try {
            android.content.SharedPreferences sp = Core.prefs(ctx);
            JSONObject map = new JSONObject(sp.getString("online_names", "{}"));
            map.put(slug, name);
            sp.edit().putString("online_names", map.toString()).apply();
        } catch (Throwable th) {
        }
    }

    public static String displayName(Context ctx, String slug) {
        try {
            android.content.SharedPreferences sp = Core.prefs(ctx);
            JSONObject map = new JSONObject(sp.getString("online_names", "{}"));
            String n = map.optString(slug, "");
            if (n.length() > 0) {
                return n;
            }
        } catch (Throwable th) {
        }
        return slug;
    }

    private static String downloadWithMirrors(Item item, File out, Callback cb) throws Exception {
        List<String> urls = new ArrayList<String>();
        urls.add(item.download);
        urls.addAll(item.mirrors);
        Exception last = null;
        for (int i = 0; i < urls.size(); i++) {
            String u = urls.get(i);
            try {
                report(cb, (i == 0 ? "下载中…" : "镜像 " + i + " 重试…"));
                download(u, out);
                if (item.size > 0 && out.length() != item.size) {
                    out.delete();
                    last = new java.io.IOException("大小不符");
                    continue;
                }
                return u;
            } catch (Exception e) {
                out.delete();
                last = e;
                android.util.Log.w("CUOnline", "mirror failed: " + u + " -> " + e);
            }
        }
        throw last == null ? new java.io.IOException("下载失败") : last;
    }

    private static void download(String url, File out) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        InputStream in = c.getInputStream();
        FileOutputStream fos = new FileOutputStream(out);
        byte[] buf = new byte[65536];
        try {
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
        } finally {
            fos.close();
            in.close();
            c.disconnect();
        }
    }

    /** 按包结构决定装到哪；返回提示文案。 */
    private static String deploy(Activity a, File tmp, String slug, String displayName) throws Exception {
        boolean hasDll = !listFiles(tmp, ".dll").isEmpty();
        // 语言包：
        //  · 没有 dll：任意 Lang 目录里的 json，或整包只有 json（且像语言文件）都算语言包
        //  · 有 dll：只认 根目录 Lang/ 或 CasualtiesUnknown_Data/Lang/ 且内容确实像语言文件，
        //            避免把模组自己的资源 Lang 文件夹误当游戏语言包
        List<File> langFiles = new ArrayList<File>();
        collectLangJsons(tmp, langFiles, 0, hasDll);
        int langCount = deployLangFiles(a, langFiles);

        File bep = findDirNamed(tmp, "BepInEx", 0);
        if (bep != null) {
            File bepParent = bep.getParentFile();
            reportDeploy(a, bep, new File(Core.gameDir(), "BepInEx"));
            String[] rootFiles = {"doorstop_config.ini", "winhttp.dll", ".doorstop_version"};
            if (bepParent != null) {
                for (int i = 0; i < rootFiles.length; i++) {
                    File f = new File(bepParent, rootFiles[i]);
                    if (f.isFile()) {
                        reportDeploy(a, f, new File(Core.gameDir(), rootFiles[i]));
                    }
                }
            }
            return "已按游戏根目录铺开（含 BepInEx 结构）" + (langCount > 0 ? ("，语言文件 " + langCount + " 个") : "");
        }
        if (!hasDll && langCount == 0) {
            // 没有 Lang 目录，但整包只有 json 且内容像语言文件（键值对），才算语言包
            List<File> all = listFiles(tmp, ".json");
            List<File> anyOther = new ArrayList<File>();
            collectNonJson(tmp, anyOther, 0);
            boolean allLang = !all.isEmpty() && anyOther.isEmpty();
            for (int i = 0; allLang && i < all.size(); i++) {
                if (!looksLikeLangJson(all.get(i))) {
                    allLang = false;
                }
            }
            if (allLang) {
                langCount = deployLangFiles(a, all);
                return "已导入语言包（" + langCount + " 个 json → CasualtiesUnknown_Data/Lang）";
            }
        }
        if (langCount > 0 && !hasDll) {
            return "已导入语言包（" + langCount + " 个 json → CasualtiesUnknown_Data/Lang）";
        }
        File base = tmp;
        String top = singleTopDir(tmp);
        if (top.length() > 0) {
            base = new File(tmp, top);
        }
        File pluginDir = new File(Core.pluginsDir(), slug);
        if (exists(pluginDir)) {
            deleteTreeRoot(pluginDir);
        }
        reportDeploy(a, base, pluginDir);
        if (!pluginDir.isDirectory()) {
            throw new java.io.IOException("安装失败：写不进 plugins/" + slug);
        }
        String msg = "已装进 plugins/" + slug + "/（" + displayName + "）";
        if (langCount > 0) {
            msg = msg + "，另导入语言文件 " + langCount + " 个";
        }
        return msg;
    }

    /** 递归收集 Lang 目录下的 .json。strict=true 时只认根 Lang 或 CasualtiesUnknown_Data/Lang 且内容像语言文件。 */
    private static void collectLangJsons(File root, File dir, List<File> out, int depth, boolean strict) {
        if (depth > 8 || dir == null) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        if ("lang".equalsIgnoreCase(dir.getName()) && acceptLangDir(root, dir, strict)) {
            for (int i = 0; i < children.length; i++) {
                if (!children[i].isFile()) {
                    continue;
                }
                String n = children[i].getName().toLowerCase();
                boolean json = n.endsWith(".json") || looksLikeJsonFile(children[i]);
                if (json && (!strict || looksLikeLangJson(children[i]))) {
                    out.add(children[i]);
                }
            }
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                collectLangJsons(root, children[i], out, depth + 1, strict);
            }
        }
    }

    private static void collectLangJsons(File root, List<File> out, int depth, boolean strict) {
        collectLangJsons(root, root, out, depth, strict);
    }

    private static void collectLangJsons(File dir, List<File> out, int depth) {
        collectLangJsons(dir, dir, out, depth, false);
    }

    /** 有 dll 的包里，只有「根 Lang」或「CasualtiesUnknown_Data/Lang」才算游戏语言目录。 */
    private static boolean acceptLangDir(File root, File langDir, boolean strict) {
        if (!strict) {
            return true;
        }
        String rel;
        try {
            rel = langDir.getCanonicalPath().substring(root.getCanonicalPath().length()).replace('\\', '/');
        } catch (Throwable th) {
            rel = "/" + langDir.getName();
        }
        while (rel.startsWith("/")) {
            rel = rel.substring(1);
        }
        String low = rel.toLowerCase();
        if (low.equals("lang") || low.endsWith("/lang") && (low.equals("casualtiesunknown_data/lang") || low.endsWith("/casualtiesunknown_data/lang"))) {
            return true;
        }
        return false;
    }

    /** 判断一个 json 像不像语言文件：顶层是对象，且大部分值是字符串（键值对）。 */
    private static boolean looksLikeLangJson(File f) {
        try {
            if (f.length() > 8 * 1024 * 1024) {
                return false;
            }
            String txt = new String(readFileBytes(f), "UTF-8").trim();
            if (!txt.startsWith("{")) {
                return false;
            }
            org.json.JSONObject o = new org.json.JSONObject(txt);
            int strCount = 0;
            int other = 0;
            java.util.Iterator<String> it = o.keys();
            int total = 0;
            while (it.hasNext() && total < 400) {
                String k = it.next();
                Object v = o.opt(k);
                total++;
                if (v instanceof String) {
                    strCount++;
                } else if (v instanceof org.json.JSONObject || v instanceof org.json.JSONArray) {
                    other++;
                }
            }
            return strCount >= 8 && strCount >= other * 2;
        } catch (Throwable th) {
            return false;
        }
    }

    private static byte[] readFileBytes(File f) throws Exception {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        } finally {
            in.close();
        }
    }

    /** 看文件头像不像 JSON（N 网有的语言文件没有扩展名，例如 "WC 2.0"）。 */
    static boolean looksLikeJsonFile(File f) {
        try {
            if (f == null || f.length() < 2 || f.length() > 16 * 1024 * 1024) {
                return false;
            }
            byte[] head = new byte[64];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n;
            try {
                n = in.read(head);
            } finally {
                in.close();
            }
            if (n <= 0) {
                return false;
            }
            String s = new String(head, 0, n, "UTF-8").trim();
            if (s.length() == 0) {
                return false;
            }
            char c = s.charAt(0);
            return c == '{' || c == '[';
        } catch (Throwable th) {
            return false;
        }
    }

    private static int deployLangFiles(Activity a, List<File> files) throws Exception {
        int n = 0;
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            try {
                String name = f.getName();
                if (!name.toLowerCase().endsWith(".json")) {
                    name = name + ".json";
                }
                reportDeploy(a, f, new File(Core.langDir(), name));
                n++;
            } catch (Throwable th) {
                android.util.Log.e("CUOnline", "lang copy failed: " + f, th);
            }
        }
        return n;
    }

    private static void collectNonJson(File dir, List<File> out, int depth) {
        if (depth > 12 || dir == null) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                collectNonJson(children[i], out, depth + 1);
            } else if (!children[i].getName().toLowerCase().endsWith(".json")) {
                String n = children[i].getName();
                if (!n.startsWith(".") && !n.equalsIgnoreCase("Thumbs.db") && !n.equalsIgnoreCase("desktop.ini")) {
                    out.add(children[i]);
                }
            }
        }
    }

    private static List<File> listFiles(File dir, String ext) {
        List<File> out = new ArrayList<File>();
        listFilesRec(dir, ext, out, 0);
        return out;
    }

    private static void listFilesRec(File dir, String ext, List<File> out, int depth) {
        if (depth > 12 || dir == null) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                listFilesRec(children[i], ext, out, depth + 1);
            } else if (children[i].getName().toLowerCase().endsWith(ext)) {
                out.add(children[i]);
            }
        }
    }

    private static File emptyDir() throws Exception {
        File f = File.createTempFile("cu_empty", "");
        f.delete();
        f.mkdirs();
        return f;
    }

    private static void reportDeploy(Activity a, File src, File dst) throws Exception {
        if (Core.isRootPath()) {
            File parent = dst.getParentFile();
            String parentOwner = "$(stat -c %u " + Root.quote(parent.getAbsolutePath()) + ")";
            String copyCmd;
            if (src.isFile()) {
                copyCmd = "mkdir -p " + Root.quote(parent.getAbsolutePath()) + " && cp -f " + Root.quote(src.getAbsolutePath()) + " " + Root.quote(dst.getAbsolutePath());
            } else {
                copyCmd = "mkdir -p " + Root.quote(dst.getAbsolutePath()) + " && cp -rf " + Root.quote(src.getAbsolutePath() + "/.") + " " + Root.quote(dst.getAbsolutePath() + "/");
            }
            String cmd = copyCmd + " && chown -R " + parentOwner + ":" + parentOwner + " " + Root.quote(dst.getAbsolutePath());
            String out = Root.execNs(cmd);
            if (out != null && out.contains("Permission denied")) {
                throw new java.io.IOException("没有写入权限：" + out.trim());
            }
        } else if (src.isFile()) {
            File p = dst.getParentFile();
            if (p != null) {
                p.mkdirs();
            }
            FileInputStream in = new FileInputStream(src);
            FileOutputStream out = new FileOutputStream(dst);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.close();
            in.close();
        } else {
            copyTree(src, dst);
        }
    }

    /** 所有文件都在同一个顶层目录时返回该目录名，否则返回空。 */
    private static String singleTopDir(File dir) {
        File[] children = dir.listFiles();
        if (children == null || children.length == 0) {
            return "";
        }
        String only = null;
        for (int i = 0; i < children.length; i++) {
            if (children[i].getName().startsWith(".")) {
                continue;
            }
            if (!children[i].isDirectory()) {
                return "";
            }
            if (only == null) {
                only = children[i].getName();
            } else {
                return "";
            }
        }
        return only == null ? "" : only;
    }

    private static boolean exists(File f) {
        return Core.isRootPath() ? Root.exists(f.getAbsolutePath()) : f.exists();
    }

    /** 这个模组是否已经装过（目录或 dll 存在）。 */
    public static boolean installed(Context ctx, Item item) {
        try {
            return exists(new File(Core.pluginsDir(), slugOf(item)));
        } catch (Throwable th) {
            return false;
        }
    }

    private static void deleteTreeRoot(File f) {
        if (Core.isRootPath()) {
            Root.execNs("rm -rf " + Root.quote(f.getAbsolutePath()));
        } else {
            deleteTree(f);
        }
    }

    private static String duplicateDlls() {
        List<File> all = new ArrayList<File>();
        collectDlls(Core.pluginsDir(), all);
        java.util.Map<String, Integer> counts = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < all.size(); i++) {
            String n = all.get(i).getName().toLowerCase();
            Integer v = counts.get(n);
            counts.put(n, v == null ? 1 : v + 1);
        }
        StringBuilder sb = new StringBuilder();
        for (String k : counts.keySet()) {
            if (counts.get(k) > 1) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(k);
            }
        }
        return sb.toString();
    }

    private static void report(Callback cb, String s) {
        if (cb != null) {
            cb.progress(s);
        }
    }

    private static void done(Callback cb, boolean ok, String s) {
        if (cb != null) {
            cb.done(ok, s);
        }
    }

    static String slugOf(Item item) {
        String base = item.id != null && item.id.length() > 0 ? item.id : item.name;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < base.length() && sb.length() < 40; i++) {
            char ch = base.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                sb.append(ch);
            } else if (ch >= 'A' && ch <= 'Z') {
                sb.append((char) (ch + 32));
            } else if (ch == '-' || ch == '_') {
                sb.append(ch);
            }
        }
        String s = sb.toString();
        return s.length() == 0 ? "mod" : s;
    }

    private static String baseName(String url) {
        String s = url;
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        int slash = s.lastIndexOf('/');
        if (slash >= 0) {
            s = s.substring(slash + 1);
        }
        try {
            s = java.net.URLDecoder.decode(s, "UTF-8");
        } catch (Throwable th) {
        }
        if (s.length() == 0 || s.indexOf('.') < 0) {
            s = "mod.dll";
        }
        return s;
    }

    private static String ext(String url) {
        String s = url.toLowerCase();
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        if (s.endsWith(".rar")) {
            return ".rar";
        }
        if (s.endsWith(".7z")) {
            return ".7z";
        }
        if (s.endsWith(".tar.gz")) {
            return ".tar.gz";
        }
        if (s.endsWith(".dll")) {
            return ".dll";
        }
        return ".zip";
    }

    private static String readText(File f) throws Exception {
        return readText(new FileInputStream(f));
    }

    private static String readText(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try {
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
        } finally {
            in.close();
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static void writeText(File f, String s) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(s.getBytes("UTF-8"));
        } finally {
            fos.close();
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(f);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            md.update(buf, 0, n);
        }
        in.close();
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dig.length; i++) {
            sb.append(String.format("%02x", dig[i]));
        }
        return sb.toString();
    }

    private static File findDirNamed(File dir, String name, int depth) {
        if (depth > 6) {
            return null;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory() && children[i].getName().equalsIgnoreCase(name)) {
                return children[i];
            }
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                File r = findDirNamed(children[i], name, depth + 1);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static void collectDlls(File dir, List<File> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            if (children[i].isDirectory()) {
                collectDlls(children[i], out);
            } else if (children[i].getName().toLowerCase().endsWith(".dll")) {
                out.add(children[i]);
            }
        }
    }

    private static void copyTree(File src, File dst) throws Exception {
        File[] children = src.listFiles();
        if (children == null) {
            throw new java.io.IOException("源目录为空：" + src);
        }
        dst.mkdirs();
        for (int i = 0; i < children.length; i++) {
            File target = new File(dst, children[i].getName());
            if (children[i].isDirectory()) {
                copyTree(children[i], target);
            } else {
                File p = target.getParentFile();
                if (p != null) {
                    p.mkdirs();
                }
                FileInputStream in = new FileInputStream(children[i]);
                FileOutputStream out = new FileOutputStream(target);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                out.close();
                in.close();
            }
        }
    }

    private static void deleteTree(File f) {
        if (f == null) {
            return;
        }
        File[] children = f.listFiles();
        if (children != null) {
            for (int i = 0; i < children.length; i++) {
                deleteTree(children[i]);
            }
        }
        f.delete();
    }
}
