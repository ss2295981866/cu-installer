package com.rblh.cu;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Message;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * N 网（Nexus Mods）免 Key 渠道：
 * - 列表 / 搜索：匿名 GraphQL（api.nexusmods.com/v2/graphql）
 * - 下载：内嵌 WebView 打开 Files 页，用户登录后点 Slow Download，
 *         拦截下载请求，带 Cookie / UA / Referer 拿到文件后自动安装。
 */
public class Nexus {

    public static final String DOMAIN = "scavprototype";
    public static final int FALLBACK_GAME_ID = 8391;
    private static final String GQL = "https://api.nexusmods.com/v2/graphql";
    private static final String UA = "CUInstaller/2.1 (Android; mod manager)";
    private static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static int sGameId = -1;

    public static class Mod {
        public int modId = 0;
        public int gameId = FALLBACK_GAME_ID;
        public String name = "";
        public String summary = "";
        public String author = "";
        public int downloads = 0;
        public int endorsements = 0;
        public String updatedAt = "";
        public String version = "";
        public String category = "";

        public String tagText() {
            String c = category;
            return c == null ? "" : c;
        }
    }

    public interface Callback {
        void progress(String text);
        void done(boolean ok, String message);
    }

    // ---------------------------------------------------------------- GraphQL

    private static String gql(String query) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(GQL).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", UA);
        JSONObject body = new JSONObject();
        body.put("query", query);
        byte[] bytes = body.toString().getBytes("UTF-8");
        c.setFixedLengthStreamingMode(bytes.length);
        java.io.OutputStream os = c.getOutputStream();
        os.write(bytes);
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = readText(in);
        c.disconnect();
        if (code == 401 || code == 403) {
            throw new java.io.IOException("N 网接口拒绝访问（HTTP " + code + "）");
        }
        if (code != 200) {
            throw new java.io.IOException("N 网接口返回 HTTP " + code);
        }
        JSONObject root = new JSONObject(text);
        if (root.has("errors")) {
            throw new java.io.IOException("N 网接口返回错误：" + root.optJSONArray("errors"));
        }
        if (!root.has("data")) {
            throw new java.io.IOException("N 网接口没有返回 data");
        }
        return text;
    }

    public static int gameId() {
        if (sGameId > 0) {
            return sGameId;
        }
        try {
            String q = "{ games(filter: { domainName: [{ value: \"" + esc(DOMAIN) + "\", op: EQUALS }] }, count: 1) { nodes { id } } }";
            JSONObject root = new JSONObject(gql(q));
            JSONArray nodes = root.optJSONObject("data").optJSONObject("games").optJSONArray("nodes");
            if (nodes != null && nodes.length() > 0) {
                sGameId = nodes.optJSONObject(0).optInt("id", 0);
            }
        } catch (Throwable th) {
        }
        if (sGameId <= 0) {
            sGameId = FALLBACK_GAME_ID;
        }
        return sGameId;
    }

    /** sort: downloads / endorsements / updatedAt */
    public static List<Mod> list(String keyword, String sort, int offset, int count) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("{ mods(filter: { gameDomainName: [{ value: \"").append(esc(DOMAIN)).append("\", op: EQUALS }]");
        if (keyword != null && keyword.trim().length() > 0) {
            sb.append(", name: [{ value: \"").append(esc(keyword.trim())).append("\", op: WILDCARD }]");
        }
        sb.append(" }");
        sb.append(", sort: [{ ").append(sort).append(": { direction: DESC } }]");
        sb.append(", count: ").append(count).append(", offset: ").append(offset).append(") {");
        sb.append(" totalCount nodes { modId gameId name summary author downloads endorsements updatedAt version modCategory { name } } } }");
        JSONObject root = new JSONObject(gql(sb.toString()));
        JSONObject mods = root.optJSONObject("data").optJSONObject("mods");
        List<Mod> out = new ArrayList<Mod>();
        JSONArray nodes = mods.optJSONArray("nodes");
        if (nodes != null) {
            for (int i = 0; i < nodes.length(); i++) {
                JSONObject n = nodes.optJSONObject(i);
                if (n == null) {
                    continue;
                }
                Mod m = new Mod();
                m.modId = n.optInt("modId", 0);
                m.gameId = n.optInt("gameId", FALLBACK_GAME_ID);
                m.name = n.optString("name", "");
                m.summary = n.optString("summary", "");
                m.author = n.optString("author", "");
                m.downloads = n.optInt("downloads", 0);
                m.endorsements = n.optInt("endorsements", 0);
                m.updatedAt = n.optString("updatedAt", "");
                m.version = n.optString("version", "");
                JSONObject cat = n.optJSONObject("modCategory");
                m.category = cat == null ? "" : cat.optString("name", "");
                out.add(m);
            }
        }
        return out;
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ");
    }

    // ---------------------------------------------------------------- WebView

    public interface WebDone {
        void onFinished(boolean ok, String message);
    }

    /** 打开某模组的 Files 页；Slow Download 的下载会被拦截并自动安装。 */
    public static void openWeb(final Activity activity, final int modId, final String modName, final WebDone onDone) {
        final Dialog[] holder = new Dialog[1];
        LinearLayout box = Ui.column(activity);
        int pad = Ui.dp(activity, 12.0f);
        box.setPadding(pad, pad, pad, pad);
        box.setBackgroundColor(Ui.BG);

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(0);
        bar.setGravity(16);
        TextView title = Ui.tv(activity, "N 网下载 · " + (modName == null ? "" : modName), 15.0f, Ui.TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.0f));
        bar.addView(title);
        final String filesUrl = "https://www.nexusmods.com/" + DOMAIN + "/mods/" + modId + "?tab=files";
        Button browser = Ui.smallBtn(activity, "浏览器", Ui.CARD2);
        browser.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                try {
                    activity.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(filesUrl)));
                } catch (Throwable th) {
                }
            }
        });
        bar.addView(browser);
        Button close = Ui.smallBtn(activity, "关闭", Ui.CARD2);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            }
        });
        bar.addView(close);
        box.addView(bar);

        final TextView tip = Ui.tv(activity, "登录后点 Slow Download（免费账号即可），程序会自动接管下载并安装。", 12.0f, Ui.SUB);
        tip.setPadding(0, Ui.dp(activity, 6.0f), 0, Ui.dp(activity, 6.0f));
        box.addView(tip);

        final WebView web = new WebView(activity);
        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setLoadWithOverviewMode(true);
        st.setUseWideViewPort(true);
        st.setCacheMode(WebSettings.LOAD_DEFAULT);
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(web, true);
        } catch (Throwable th) {
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (looksLikeFile(url)) {
                    startDownload(activity, url, view.getUrl(), view.getSettings().getUserAgentString(), modName, tip, onDone);
                    return true;
                }
                return false;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (looksLikeFile(url)) {
                    startDownload(activity, url, view.getUrl(), view.getSettings().getUserAgentString(), modName, tip, onDone);
                    return true;
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                try {
                    CookieManager.getInstance().flush();
                } catch (Throwable th) {
                }
            }
        });

        web.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition, String mimetype, long contentLength) {
                startDownload(activity, url, web.getUrl(), web.getSettings().getUserAgentString(), modName, tip, onDone);
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                // Slow Download 通常用 window.open / target=_blank：收回来在同一个 WebView 里打开
                try {
                    WebView.HitTestResult r = view.getHitTestResult();
                    String extra = r == null ? null : r.getExtra();
                    if (extra != null && extra.length() > 0 && extra.startsWith("http")) {
                        web.loadUrl(extra);
                        return false;
                    }
                } catch (Throwable th) {
                }
                try {
                    final WebView tmp = new WebView(activity);
                    tmp.setWebViewClient(new WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                            String url = request.getUrl().toString();
                            MainThreadLoad(web, url);
                            tmp.destroy();
                            return true;
                        }
                    });
                    WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                    transport.setWebView(tmp);
                    resultMsg.sendToTarget();
                    return true;
                } catch (Throwable th) {
                    return false;
                }
            }
        });

        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1.0f));
        Dialog dlg = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.setContentView(box, new ViewGroup.LayoutParams(-1, -1));
        dlg.show();
        try {
            Window w = dlg.getWindow();
            if (w != null) {
                w.setLayout(-1, -1);
            }
        } catch (Throwable th) {
        }
        holder[0] = dlg;
        web.loadUrl(filesUrl);
    }

    private static void MainThreadLoad(final WebView web, final String url) {
        web.post(new Runnable() {
            @Override
            public void run() {
                web.loadUrl(url);
            }
        });
    }

    private static boolean looksLikeFile(String url) {
        if (url == null) {
            return false;
        }
        String u = url.toLowerCase();
        int q = u.indexOf('?');
        String path = q >= 0 ? u.substring(0, q) : u;
        String[] exts = {".zip", ".rar", ".7z", ".tar", ".gz", ".tgz", ".xz", ".pak", ".nro", ".pck", ".bin", ".jar", ".mrpack"};
        boolean ext = false;
        for (int i = 0; i < exts.length; i++) {
            if (path.endsWith(exts[i])) {
                ext = true;
                break;
            }
        }
        String host = "";
        try {
            host = new URL(url).getHost();
        } catch (Throwable th) {
        }
        boolean nexusHost = host != null && (host.endsWith("nexusmods.com") || host.endsWith("nexus-cdn.com"));
        String[] fileHosts = {"cf-files.nexusmods.com", "supporter-files.nexusmods.com", "files.nexusmods.com"};
        for (int i = 0; i < fileHosts.length; i++) {
            if (fileHosts[i].equalsIgnoreCase(host)) {
                nexusHost = true;
            }
        }
        return nexusHost && ext;
    }

    /** 用 WebView 的 Cookie / UA / Referer 把文件下载到应用缓存，然后自动安装。 */
    private static void startDownload(final Activity activity, final String url, final String referer,
                                      final String ua, final String modName, final TextView tip, final WebDone onDone) {
        String ck = null;
        try {
            ck = CookieManager.getInstance().getCookie(url);
        } catch (Throwable th) {
        }
        final String cookie = ck;
        tip.setText("已捕获下载，正在下载…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                File dl = null;
                try {
                    if (!url.toLowerCase().contains(".nexusmods.com") && url.toLowerCase().contains("nexus-cdn.com")) {
                        // 继续
                    }
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", ua);
                    c.setRequestProperty("Accept", "*/*");
                    if (cookie != null && cookie.length() > 0) {
                        c.setRequestProperty("Cookie", cookie);
                    }
                    if (referer != null && referer.length() > 0) {
                        c.setRequestProperty("Referer", referer);
                    }
                    int code = c.getResponseCode();
                    if (code != 200) {
                        throw new java.io.IOException("下载地址返回 HTTP " + code + "（可能需要重新登录 N 网）");
                    }
                    String cd = c.getHeaderField("Content-Disposition");
                    String filename = filenameFrom(cd);
                    if (filename.length() == 0) {
                        filename = filenameFromUrl(url);
                    }
                    File dir = new File(activity.getCacheDir(), "nexus");
                    dir.mkdirs();
                    dl = new File(dir, "dl_" + System.currentTimeMillis() + "_" + safeName(filename));
                    InputStream in = c.getInputStream();
                    FileOutputStream fos = new FileOutputStream(dl);
                    byte[] buf = new byte[65536];
                    int n;
                    long total = 0;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        total += n;
                    }
                    fos.close();
                    in.close();
                    c.disconnect();
                    if (total <= 0) {
                        throw new java.io.IOException("下载到的文件为空");
                    }
                    final String name = filename;
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tip.setText("下载完成，安装中…");
                        }
                    });
                    final File fdl = dl;
                    String slug = safeSlug(modName != null && modName.length() > 0 ? modName : name);
                    Online.installLocal(activity, fdl, slug, modName != null && modName.length() > 0 ? modName : name, new Online.Callback() {
                        @Override
                        public void progress(final String text) {
                            activity.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    tip.setText(text);
                                }
                            });
                        }

                        @Override
                        public void done(final boolean ok, final String message) {
                            activity.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    tip.setText(ok ? ("已安装：" + message) : ("安装失败：" + message));
                                    if (onDone != null) {
                                        onDone.onFinished(ok, message);
                                    }
                                }
                            });
                            fdl.delete();
                        }
                    });
                } catch (Throwable th) {
                    final String msg = String.valueOf(th);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            tip.setText("下载失败：" + msg);
                            if (onDone != null) {
                                onDone.onFinished(false, msg);
                            }
                        }
                    });
                }
            }
        }).start();
    }

    private static String filenameFrom(String cd) {
        if (cd == null) {
            return "";
        }
        int i = cd.toLowerCase().indexOf("filename=");
        if (i < 0) {
            return "";
        }
        String s = cd.substring(i + 9).trim();
        if (s.startsWith("\"")) {
            int e = s.indexOf('"', 1);
            if (e > 0) {
                s = s.substring(1, e);
            }
        } else {
            int e = s.indexOf(';');
            if (e >= 0) {
                s = s.substring(0, e);
            }
        }
        try {
            s = java.net.URLDecoder.decode(s, "UTF-8");
        } catch (Throwable th) {
        }
        return s;
    }

    private static String filenameFromUrl(String url) {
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
        if (s.length() == 0) {
            s = "mod.zip";
        }
        return s;
    }

    private static String safeName(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String r = sb.toString();
        return r.length() > 80 ? r.substring(r.length() - 80) : r;
    }

    private static String safeSlug(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < 40; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            } else if (c >= 'A' && c <= 'Z') {
                sb.append((char) (c + 32));
            } else if (c == '-' || c == '_') {
                sb.append(c);
            }
        }
        String r = sb.toString();
        return r.length() == 0 ? "mod" : r;
    }

    private static String readText(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
        }
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }
}
