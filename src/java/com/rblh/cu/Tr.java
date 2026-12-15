package com.rblh.cu;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * 模组简介翻译。多渠道可选：
 *  free   - MyMemory 免费接口（默认，不需要 Key）
 *  baidu  - 百度翻译（需要 AppID + 密钥）
 *  deepl  - DeepL（需要 Auth Key，:fx 结尾用 api-free）
 */
public class Tr {
    public static final String P = "cu_installer";
    private static final String CHANNEL = "tr_channel";
    private static final String BAIDU_APPID = "tr_baidu_appid";
    private static final String BAIDU_KEY = "tr_baidu_key";
    private static final String DEEPL_KEY = "tr_deepl_key";
    private static final String[] KEYS = {"free", "baidu", "deepl"};
    private static final String[] NAMES = {"免费（默认，无需 Key）", "百度翻译（需 AppID + 密钥）", "DeepL（需 Auth Key）"};

    public interface Cb {
        void done(boolean ok, String text);
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(P, 0);
    }

    public static String channel(Context c) {
        String s = sp(c).getString(CHANNEL, "free");
        if (!"baidu".equals(s) && !"deepl".equals(s)) {
            s = "free";
        }
        return s;
    }

    private static String channelName(String s) {
        if ("baidu".equals(s)) {
            return "百度翻译";
        }
        if ("deepl".equals(s)) {
            return "DeepL";
        }
        return "免费（MyMemory）";
    }

    // ------------------------------------------------------------ 设置界面

    public static void attach(final Activity activity, LinearLayout parent) {
        try {
            LinearLayout card = Ui.card(activity);
            final String ch = channel(activity);
            card.addView(Ui.cardHeader(activity, "翻译", "N 网模组简介的翻译渠道。\n免费渠道无需 Key；百度 / DeepL 需在下方填写自己的 Key。"));
            TextView cur = Ui.tv(activity, "当前：", 13.0f, Ui.SUB);
            cur.setPadding(0, Ui.dp(activity, 6.0f), 0, 0);
            cur.setText("当前：" + channelName(ch));
            card.addView(cur);
            Button btn = Ui.smallBtn(activity, "修改翻译渠道", Ui.CARD2);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    new android.app.AlertDialog.Builder(activity)
                            .setTitle("翻译渠道")
                            .setItems(NAMES, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialogInterface, int i) {
                                    final String key = KEYS[i];
                                    sp(activity).edit().putString(CHANNEL, key).apply();
                                    if ("baidu".equals(key)) {
                                        askText(activity, "百度翻译 AppID", sp(activity).getString(BAIDU_APPID, ""), false, new StringCb() {
                                            @Override
                                            public void on(String appid) {
                                                sp(activity).edit().putString(BAIDU_APPID, appid).apply();
                                                askText(activity, "百度翻译密钥", sp(activity).getString(BAIDU_KEY, ""), true, new StringCb() {
                                                    @Override
                                                    public void on(String v) {
                                                        sp(activity).edit().putString(BAIDU_KEY, v).apply();
                                                        Ui.toast(activity, "已设为 百度翻译");
                                                        if (activity instanceof MainActivity) {
                                                            ((MainActivity) activity).showMain(3);
                                                        }
                                                    }
                                                });
                                            }
                                        });
                                    } else if ("deepl".equals(key)) {
                                        askText(activity, "DeepL Auth Key", sp(activity).getString(DEEPL_KEY, ""), true, new StringCb() {
                                            @Override
                                            public void on(String v) {
                                                sp(activity).edit().putString(DEEPL_KEY, v).apply();
                                                Ui.toast(activity, "已设为 DeepL");
                                                if (activity instanceof MainActivity) {
                                                    ((MainActivity) activity).showMain(3);
                                                }
                                            }
                                        });
                                    } else {
                                        Ui.toast(activity, "已设为 免费");
                                        if (activity instanceof MainActivity) {
                                            ((MainActivity) activity).showMain(3);
                                        }
                                    }
                                }
                            })
                            .setNegativeButton("取消", (DialogInterface.OnClickListener) null)
                            .show();
                }
            });
            card.addView(btn);
            parent.addView(card);
        } catch (Throwable th) {
        }
    }

    private interface StringCb {
        void on(String v);
    }

    private static void askText(Activity act, String title, String hint, boolean password, final StringCb cb) {
        final EditText et = new EditText(act);
        et.setSingleLine(true);
        et.setText(hint);
        if (password) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        int p = Ui.dp(act, 16.0f);
        et.setPadding(p, p, p, p);
        new android.app.AlertDialog.Builder(act)
                .setTitle(title)
                .setView(et)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int i) {
                        cb.on(et.getText().toString().trim());
                    }
                })
                .setNegativeButton("取消", (DialogInterface.OnClickListener) null)
                .show();
    }

    // ------------------------------------------------------------ 翻译

    /** 名字和简介分开翻：合在一起时翻译器会把名字当成标题原样保留。 */
    public static void translatePair(final Context ctx, final String name, final String summary, final Cb cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String ch = channel(ctx);
                    String n = tr(ctx, ch, name);
                    String s = summary == null || summary.length() == 0 ? "" : tr(ctx, ch, summary);
                    if (cb != null) {
                        cb.done(true, n + "\n" + s);
                    }
                } catch (Throwable th) {
                    if (cb != null) {
                        cb.done(false, String.valueOf(th));
                    }
                }
            }
        }).start();
    }

    private static String tr(Context ctx, String ch, String text) throws Exception {
        if (text == null || text.trim().length() == 0) {
            return "";
        }
        return translateChunked(ctx, ch, text);
    }

    /** 异步翻译，text 可包含换行；cb 在调用线程回调（需自己 post 到 UI）。 */
    public static void translate(final Context ctx, final String text, final Cb cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String ch = channel(ctx);
                    String result = translateChunked(ctx, ch, text);
                    if (cb != null) {
                        cb.done(true, result);
                    }
                } catch (Throwable th) {
                    if (cb != null) {
                        cb.done(false, String.valueOf(th));
                    }
                }
            }
        }).start();
    }

    private static String translateChunked(Context ctx, String ch, String text) throws Exception {
        if (text == null) {
            return "";
        }
        // 按行拆开，每块 ≤ 300 字符（免费接口 500 字节限制）
        List<String> chunks = new ArrayList<String>();
        String[] lines = text.split("\n");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (cur.length() + line.length() + 1 > 300) {
                if (cur.length() > 0) {
                    chunks.add(cur.toString());
                    cur.setLength(0);
                }
                while (line.length() > 300) {
                    chunks.add(line.substring(0, 300));
                    line = line.substring(300);
                }
            }
            if (cur.length() > 0) {
                cur.append('\n');
            }
            cur.append(line);
        }
        if (cur.length() > 0) {
            chunks.add(cur.toString());
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(translateOne(ctx, ch, chunks.get(i)));
        }
        return out.toString();
    }

    private static String translateOne(Context ctx, String ch, String q) throws Exception {
        if ("baidu".equals(ch)) {
            return baidu(ctx, q);
        }
        if ("deepl".equals(ch)) {
            return deepl(ctx, q);
        }
        return free(ctx, q);
    }

    private static String free(Context ctx, String q) throws Exception {
        String u = "https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(q, "UTF-8") + "&langpair=en|zh-CN";
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "CUInstaller/2.2 (Android)");
        String body = read(c);
        c.disconnect();
        JSONObject o = new JSONObject(body);
        JSONObject rd = o.optJSONObject("responseData");
        String t = rd == null ? "" : rd.optString("translatedText", "");
        if (t.length() == 0) {
            throw new java.io.IOException("免费翻译返回为空");
        }
        return t;
    }

    private static String baidu(Context ctx, String q) throws Exception {
        String appid = sp(ctx).getString(BAIDU_APPID, "").trim();
        String key = sp(ctx).getString(BAIDU_KEY, "").trim();
        if (appid.length() == 0 || key.length() == 0) {
            throw new java.io.IOException("还没填百度翻译的 AppID / 密钥（设置 → 翻译）");
        }
        String salt = String.valueOf(System.currentTimeMillis());
        String sign = md5(appid + q + salt + key);
        String u = "https://fanyi-api.baidu.com/api/trans/vip/translate?q=" + URLEncoder.encode(q, "UTF-8")
                + "&from=en&to=zh&appid=" + URLEncoder.encode(appid, "UTF-8")
                + "&salt=" + salt + "&sign=" + sign;
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        String body = read(c);
        c.disconnect();
        JSONObject o = new JSONObject(body);
        if (o.has("error_code")) {
            throw new java.io.IOException("百度翻译错误：" + o.optString("error_code") + " " + o.optString("error_msg"));
        }
        JSONArray arr = o.optJSONArray("trans_result");
        StringBuilder sb = new StringBuilder();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                if (i > 0) {
                    sb.append('\n');
                }
                sb.append(arr.optJSONObject(i).optString("dst", ""));
            }
        }
        return sb.toString();
    }

    private static String deepl(Context ctx, String q) throws Exception {
        String key = sp(ctx).getString(DEEPL_KEY, "").trim();
        if (key.length() == 0) {
            throw new java.io.IOException("还没填 DeepL 的 Auth Key（设置 → 翻译）");
        }
        String host = key.endsWith(":fx") ? "https://api-free.deepl.com/v2/translate" : "https://api.deepl.com/v2/translate";
        HttpURLConnection c = (HttpURLConnection) new URL(host).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setRequestProperty("Authorization", "DeepL-Auth-Key " + key);
        String body = "text=" + URLEncoder.encode(q, "UTF-8") + "&target_lang=ZH";
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.close();
        String r = read(c);
        c.disconnect();
        JSONObject o = new JSONObject(r);
        JSONArray arr = o.optJSONArray("translations");
        if (arr == null || arr.length() == 0) {
            throw new java.io.IOException("DeepL 返回为空");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(arr.optJSONObject(i).optString("text", ""));
        }
        return sb.toString();
    }

    private static String read(HttpURLConnection c) throws Exception {
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            sb.append(line).append('\n');
        }
        r.close();
        return sb.toString();
    }

    private static String md5(String s) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        byte[] d = md.digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i++) {
            sb.append(String.format("%02x", d[i]));
        }
        return sb.toString();
    }
}
