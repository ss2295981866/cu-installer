package com.rblh.cu;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/* loaded from: classes.dex */
public class Skin {
    private static final String P = "cu_skin";
    private static final int REQ = 9101;
    private static Bitmap sBmp;
    private static Bitmap sBlur;
    private static ImageView sBgView;
    private static long sBlurStamp = -1L;
    private static float sGlobalLum = 0.4f;
    private static final java.util.WeakHashMap<View, Boolean> sScrollHooked = new java.util.WeakHashMap<View, Boolean>();
    private static final java.util.WeakHashMap<View, int[]> sGlassPos = new java.util.WeakHashMap<View, int[]>();
    private static Bitmap sFill;
    private static final String[] STYLES = {"无（不透明）", "毛玻璃", "液态玻璃", "液态玻璃（无模糊）", "极简描边", "拟态", "荧光暗玻璃", "彩色渐变玻璃"};
    private static final String[] STYLE_KEYS = {"none", "frost", "liquid", "liquid_clear", "outline", "neumorph", "glow", "tint"};
    private static long sStamp = -1;
    /** 多屏 / 多 Activity 时各 root 的底图与模糊图分开存，避免互相串。 */
    private static final java.util.WeakHashMap<View, Bitmap[]> sRootBmp = new java.util.WeakHashMap<View, Bitmap[]>();
    private static final java.util.WeakHashMap<View, Long> sRootStamp = new java.util.WeakHashMap<View, Long>();
    private static final java.util.WeakHashMap<View, Float> sRootLum = new java.util.WeakHashMap<View, Float>();
    private static View sRootNow;
    private static int sFillW = -1;
    private static int sFillH = -1;

    public interface Picker {
        void pick(int i);
    }

    public static SharedPreferences sp(Context context) {
        return context.getSharedPreferences(P, 0);
    }

    public static File bgFile(Context context) {
        return new File(context.getFilesDir(), "skin_bg.jpg");
    }

    private static String style(Context context) {
        String string = sp(context).getString("glass_style", null);
        if (string == null) {
            return sp(context).getBoolean("glass", true) ? "frost" : "none";
        }
        return string;
    }

    private static String styleName(String str) {
        int i = 0;
        while (true) {
            String[] strArr = STYLE_KEYS;
            if (i >= strArr.length) {
                return STYLES[1];
            }
            if (strArr[i].equals(str)) {
                return STYLES[i];
            }
            i++;
        }
    }

    /** AGSL 边缘透镜开关。实测在部分机型上会把背景采样错位、出现大块色斑，默认关闭。 */
    private static final boolean USE_LENS = true;

    private static boolean isLiquid(String style) {
        return "liquid".equals(style) || "liquid_clear".equals(style);
    }

    private static int styleIndex(String str) {
        int i = 0;
        while (true) {
            String[] strArr = STYLE_KEYS;
            if (i >= strArr.length) {
                return 1;
            }
            if (strArr[i].equals(str)) {
                return i;
            }
            i++;
        }
    }

    private static int dp(Context context, float f) {
        return (int) ((f * context.getResources().getDisplayMetrics().density) + 0.5f);
    }

    public static void attach(Context context, LinearLayout linearLayout) {
        if (context == null || linearLayout == null) {
            return;
        }
        try {
            LinearLayout linearLayoutCard = Ui.card(context);
            linearLayoutCard.addView(Ui.cardHeader(context, "外观", "主题色、自定义背景与玻璃样式。"));
            String str = bgFile(context).exists() ? "已设置" : "未设置";
            String strStyleName = styleName(style(context));
            linearLayoutCard.addView(Ui.desc(context, "背景图：" + str + "（" + ("stretch".equals(sp(context).getString("bg_mode", "fill")) ? "拉伸" : "填充") + "）\u3000玻璃：" + strStyleName));
            linearLayoutCard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Skin.menu((Activity) view.getContext());
                }
            });
            linearLayout.addView(linearLayoutCard);
        } catch (Throwable th) {
        }
    }

    static String modeName(int i) {
        if (i == 1) {
            return "深色";
        }
        if (i == 2) {
            return "浅色";
        }
        return "跟随系统";
    }

    static void modePicker(final Activity activity) {
        String[] strArr = {"跟随系统", "深色", "浅色"};
        modal(activity, "显示模式", strArr, Theme.mode(), new Picker() {
            @Override
            public void pick(int i) {
                Theme.setMode(activity, i);
                activity.recreate();
            }
        });
    }

    public static void menu(final Activity activity) {
        if (activity == null) {
            return;
        }
        final boolean zEquals = "stretch".equals(sp(activity).getString("bg_mode", "fill"));
        String strStyle = style(activity);
        String[] strArr = new String[6];
        strArr[0] = "主题色";
        strArr[1] = "选择背景图";
        StringBuilder sb = new StringBuilder();
        sb.append("背景显示：");
        sb.append(zEquals ? "拉伸" : "填充");
        strArr[2] = sb.toString();
        strArr[3] = "玻璃样式：" + styleName(strStyle);
        strArr[4] = "显示模式：" + modeName(Theme.mode());
        strArr[5] = "移除背景";
        modal(activity, "外观", strArr, -1, new Picker() {
            @Override
            public void pick(int i) {
                if (i == 0) {
                    Skin.themePicker(activity);
                    return;
                }
                if (i == 1) {
                    Skin.pickImage(activity);
                    return;
                }
                if (i == 2) {
                    Skin.sp(activity).edit().putString("bg_mode", zEquals ? "fill" : "stretch").apply();
                    Bitmap unused = Skin.sFill = null;
                    activity.recreate();
                } else {
                    if (i == 3) {
                        Skin.stylePicker(activity);
                        return;
                    }
                    if (i == 4) {
                        Skin.modePicker(activity);
                        return;
                    }
                    Skin.bgFile(activity).delete();
                    Bitmap unused2 = Skin.sBmp = null;
                    long unused3 = Skin.sStamp = -1L;
                    Bitmap unused4 = Skin.sFill = null;
                    activity.recreate();
                }
            }
        });
    }

    public static void themePicker(final Activity activity) {
        modal(activity, "主题色", Theme.NAMES, Theme.index(), new Picker() {
            @Override
            public void pick(int i) {
                Theme.setIndex(activity, i);
            }
        });
    }

    public static void stylePicker(final Activity activity) {
        modal(activity, "玻璃样式", STYLES, styleIndex(style(activity)), new Picker() {
            @Override
            public void pick(int i) {
                Skin.sp(activity).edit().putString("glass_style", Skin.STYLE_KEYS[i]).apply();
                activity.recreate();
            }
        });
    }

    public static void modal(Activity activity, String str, String[] strArr, int i, final Picker picker) {
        try {
            ViewGroup viewGroup = (ViewGroup) activity.findViewById(android.R.id.content);
            if (viewGroup == null) {
                return;
            }
            final FrameLayout frameLayout = new FrameLayout(activity);
            frameLayout.setBackgroundColor(-1442840576);
            frameLayout.setClickable(true);
            frameLayout.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Skin.dismiss(frameLayout);
                }
            });
            LinearLayout linearLayout = new LinearLayout(activity);
            linearLayout.setOrientation(1);
            int iDp = dp(activity, 20.0f);
            linearLayout.setPadding(iDp, iDp, iDp, dp(activity, 8.0f));
            GradientDrawable gradientDrawable = new GradientDrawable();
            String strStyle = style(activity);
            boolean light = !Ui.isDark();
            if (isLiquid(strStyle)) {
                gradientDrawable.setColors(light ? new int[]{0xE6FFFFFF, 0xCCDDE5F0, 0xF2FFFFFF} : new int[]{-650492073, -1508961254, -234222061});
                gradientDrawable.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
                gradientDrawable.setStroke(dp(activity, 1.0f), light ? 0x44000000 : 1728053247);
            } else if ("glow".equals(strStyle)) {
                gradientDrawable.setColor(light ? 0xF2FFFFFF : -234353646);
                gradientDrawable.setStroke(dp(activity, 1.0f), Theme.accent());
            } else if ("tint".equals(strStyle)) {
                gradientDrawable.setColors(light ? new int[]{(Theme.accent() & 0xFFFFFF) | 0x66000000, 0x663B82F6, 0x66EC4899} : new int[]{(Theme.accent() & 16777215) | 1711276032, 1432397306, 1727296182});
                gradientDrawable.setOrientation(GradientDrawable.Orientation.TL_BR);
                gradientDrawable.setStroke(dp(activity, 1.0f), light ? 0x33000000 : 1442840575);
            } else if ("outline".equals(strStyle)) {
                gradientDrawable.setColor(light ? 0xF2FFFFFF : -435548653);
                gradientDrawable.setStroke(dp(activity, 1.0f), light ? 0x55000000 : -1426063361);
            } else {
                gradientDrawable.setColor(light ? 0xF2FFFFFF : -133229542);
                gradientDrawable.setStroke(dp(activity, 1.0f), light ? 0x22000000 : 587202559);
            }
            gradientDrawable.setCornerRadius(dp(activity, 20.0f));
            linearLayout.setBackground(gradientDrawable);
            TextView textView = new TextView(activity);
            textView.setText(str);
            textView.setTextSize(20.0f);
            textView.setTextColor(Ui.TEXT);
            textView.setTypeface(Typeface.DEFAULT_BOLD);
            textView.setPadding(0, 0, 0, dp(activity, 6.0f));
            linearLayout.addView(textView);
            int i2 = 0;
            while (i2 < strArr.length) {
                TextView textView2 = new TextView(activity);
                StringBuilder sb = new StringBuilder();
                sb.append(i2 == i ? "●  " : "     ");
                sb.append(strArr[i2]);
                textView2.setText(sb.toString());
                textView2.setTextSize(16.0f);
                textView2.setTextColor(i2 == i ? Theme.accent() : Ui.TEXT);
                textView2.setPadding(dp(activity, 2.0f), dp(activity, 12.0f), dp(activity, 2.0f), dp(activity, 12.0f));
                final int fi2 = i2;
                textView2.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Skin.dismiss(frameLayout);
                        picker.pick(fi2);
                    }
                });
                linearLayout.addView(textView2);
                i2++;
            }
            TextView textView3 = new TextView(activity);
            textView3.setText("取消");
            textView3.setTextSize(16.0f);
            textView3.setTextColor(Ui.SUB);
            textView3.setGravity(17);
            textView3.setPadding(0, dp(activity, 10.0f), 0, dp(activity, 10.0f));
            textView3.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    Skin.dismiss(frameLayout);
                }
            });
            linearLayout.addView(textView3);
            FrameLayout.LayoutParams layoutParams = new FrameLayout.LayoutParams(Math.min(dp(activity, 320.0f), activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 48.0f)), -2);
            layoutParams.gravity = 17;
            frameLayout.addView(linearLayout, layoutParams);
            viewGroup.addView(frameLayout, new FrameLayout.LayoutParams(-1, -1));
            frameLayout.setAlpha(0.0f);
            frameLayout.animate().alpha(1.0f).setDuration(150L).start();
        } catch (Throwable th) {
        }
    }

    static class Bridge {
        private final Activity a;
        private final Picker cb;
        private final View overlay;
        private final WebView web;

        Bridge(Activity activity, View view, WebView webView, Picker picker) {
            this.a = activity;
            this.overlay = view;
            this.web = webView;
            this.cb = picker;
        }

        @JavascriptInterface
        public void pick(final int i) {
            this.a.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Bridge.this.close();
                    Bridge.this.cb.pick(i);
                }
            });
        }

        @JavascriptInterface
        public void cancel() {
            this.a.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Bridge.this.close();
                }
            });
        }

        public void close() {
            try {
                ((ViewGroup) this.overlay.getParent()).removeView(this.overlay);
            } catch (Throwable th) {
            }
            try {
                this.web.destroy();
            } catch (Throwable th2) {
            }
        }
    }

    public static void dismiss(final View view) {
        try {
            view.animate().alpha(0.0f).setDuration(120L).withEndAction(new Runnable() {
                @Override
                public void run() {
                    try {
                        ((ViewGroup) view.getParent()).removeView(view);
                    } catch (Throwable th) {
                    }
                }
            }).start();
        } catch (Throwable th) {
            try {
                ((ViewGroup) view.getParent()).removeView(view);
            } catch (Throwable th2) {
            }
        }
    }

    public static void pickImage(Activity activity) {
        try {
            Intent intent = new Intent("android.intent.action.GET_CONTENT");
            intent.setType("image/*");
            intent.addCategory("android.intent.category.OPENABLE");
            activity.startActivityForResult(Intent.createChooser(intent, "选择背景图"), REQ);
        } catch (Throwable th) {
        }
    }

    public static void onResult(Activity activity, int i, int i2, Intent intent) {
        if (i != REQ || i2 != -1 || intent == null || intent.getData() == null) {
            return;
        }
        try {
            Uri data = intent.getData();
            InputStream inputStreamOpenInputStream = activity.getContentResolver().openInputStream(data);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(inputStreamOpenInputStream, null, options);
            if (inputStreamOpenInputStream != null) {
                inputStreamOpenInputStream.close();
            }
            int iMax = Math.max(activity.getResources().getDisplayMetrics().widthPixels, activity.getResources().getDisplayMetrics().heightPixels);
            int i3 = 1;
            while (true) {
                int i4 = i3 * 2;
                if (Math.max(options.outWidth, options.outHeight) / i4 < iMax) {
                    break;
                } else {
                    i3 = i4;
                }
            }
            BitmapFactory.Options options2 = new BitmapFactory.Options();
            options2.inSampleSize = i3;
            InputStream inputStreamOpenInputStream2 = activity.getContentResolver().openInputStream(data);
            Bitmap bitmapDecodeStream = BitmapFactory.decodeStream(inputStreamOpenInputStream2, null, options2);
            if (inputStreamOpenInputStream2 != null) {
                inputStreamOpenInputStream2.close();
            }
            if (bitmapDecodeStream == null) {
                return;
            }
            int width = bitmapDecodeStream.getWidth();
            int height = bitmapDecodeStream.getHeight();
            int iMax2 = Math.max(width, height);
            if (iMax2 != iMax) {
                float f = iMax / iMax2;
                width = Math.max(2, Math.round(width * f));
                height = Math.max(2, Math.round(height * f));
            }
            Bitmap bitmapCreateScaledBitmap = Bitmap.createScaledBitmap(bitmapDecodeStream, width, height, true);
            FileOutputStream fileOutputStream = new FileOutputStream(bgFile(activity));
            bitmapCreateScaledBitmap.compress(Bitmap.CompressFormat.JPEG, 95, fileOutputStream);
            fileOutputStream.close();
            sBmp = null;
            sStamp = -1L;
            sFill = null;
            activity.recreate();
        } catch (Throwable th) {
        }
    }

    public static void applyLater(final Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            Runnable runnable = new Runnable() {
                @Override
                public void run() {
                    Skin.apply(activity);
                }
            };
            activity.getWindow().getDecorView().postDelayed(runnable, 120L);
            activity.getWindow().getDecorView().postDelayed(runnable, 520L);
        } catch (Throwable th) {
        }
    }

    private static final String TAG_BG = "skin_bg_view";
    private static final String TAG_SCRIM = "skin_scrim_view";

    public static void apply(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            View content = activity.findViewById(android.R.id.content);
            View root = content != null ? ((ViewGroup) content).getChildAt(0) : activity.getWindow().getDecorView();
            if (root == null) {
                return;
            }
            File fileBgFile = bgFile(activity);
            boolean hasImg = fileBgFile.exists();
            boolean liquid = isLiquid(style(activity));
            Bitmap bitmap;
            Bitmap[] pair = sRootBmp.get(root);
            if (hasImg) {
                long jLastModified = fileBgFile.lastModified();
                Long st = sRootStamp.get(root);
                if (pair == null || pair[0] == null || st == null || st.longValue() != jLastModified) {
                    Bitmap bmp = BitmapFactory.decodeFile(fileBgFile.getAbsolutePath());
                    Bitmap bl = blurDown(bmp);
                    pair = new Bitmap[]{bmp, bl};
                    sRootBmp.put(root, pair);
                    sRootStamp.put(root, Long.valueOf(jLastModified));
                    sRootLum.put(root, Float.valueOf(globalLum(bl)));
                }
                bitmap = pair[0];
            } else if (liquid) {
                // 没有背景图：程序生成一张「环境光」底图，让液态玻璃也有可折射的内容
                int aw = root.getWidth() > 0 ? root.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
                int ah = root.getHeight() > 0 ? root.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
                if (pair == null || pair[0] == null || pair[0].getWidth() != aw || pair[0].getHeight() != ah) {
                    Bitmap bmp = ambient(activity, aw, ah);
                    Bitmap bl = blurDown(bmp);
                    pair = new Bitmap[]{bmp, bl};
                    sRootBmp.put(root, pair);
                    sRootStamp.put(root, Long.valueOf(-2L));
                    sRootLum.put(root, Float.valueOf(globalLum(bl)));
                }
                bitmap = pair[0];
            } else {
                removeBgViews(root);
                paint(root, style(activity));
                hookScroll(root);
                return;
            }
            if (bitmap == null) {
                return;
            }
            boolean stretch = "stretch".equals(sp(activity).getString("bg_mode", "fill"));
            if (!(root instanceof ViewGroup)) {
                return;
            }
            ViewGroup vg = (ViewGroup) root;
            ImageView iv = (ImageView) vg.findViewWithTag(TAG_BG);
            if (iv == null) {
                iv = new ImageView(activity);
                iv.setTag(TAG_BG);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                vg.addView(iv, 0, new FrameLayout.LayoutParams(-1, -1));
            }
            iv.setScaleType(stretch ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(bitmap);
            iv.setAlpha(1.0f);
            if (!isLiquid(style(activity)) && Build.VERSION.SDK_INT >= 31) {
                try {
                    Object effect = Class.forName("android.graphics.RenderEffect")
                            .getMethod("createBlurEffect", float.class, float.class, Shader.TileMode.class)
                            .invoke(null, 24.0f, 24.0f, Shader.TileMode.CLAMP);
                    View.class.getMethod("setRenderEffect", Class.forName("android.graphics.RenderEffect"))
                            .invoke(iv, effect);
                } catch (Throwable th) {
                }
            } else if (Build.VERSION.SDK_INT >= 31) {
                try {
                    View.class.getMethod("setRenderEffect", Class.forName("android.graphics.RenderEffect"))
                            .invoke(iv, new Object[]{null});
                } catch (Throwable th) {
                }
            }
            View scrim = vg.findViewWithTag(TAG_SCRIM);
            boolean liquidScrim = isLiquid(style(activity));
            if (scrim == null) {
                scrim = new View(activity);
                scrim.setTag(TAG_SCRIM);
                vg.addView(scrim, 1, new FrameLayout.LayoutParams(-1, -1));
            }
            if (liquidScrim) {
                // 顶部加一层渐变，保证标题在花哨底图上仍然看得清
                GradientDrawable topScrim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        Ui.isDark() ? new int[]{0x73000000, 0x00000000, 0x00000000} : new int[]{0x4DFFFFFF, 0x00000000, 0x00000000});
                scrim.setBackground(topScrim);
            } else {
                scrim.setBackgroundColor(Ui.isDark() ? 0x59000000 : 0x33FFFFFF);
            }
            for (int i3 = vg.getChildCount() - 1; i3 >= 0; i3--) {
                View child = vg.getChildAt(i3);
                if (child == iv || child == scrim) {
                    continue;
                }
                clearColorBackgrounds(child);
            }
            sRootNow = root;
            paint(root, style(activity));
            sRootNow = null;
            hookScroll(root);
        } catch (Throwable th) {
        }
    }

    /** 滚动时玻璃要重新采样背景，否则内容会「粘」在卡片上。 */
    private static void hookScroll(final View root) {
        try {
            if (sScrollHooked.containsKey(root)) {
                return;
            }
            sScrollHooked.put(root, Boolean.TRUE);
            root.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
                @Override
                public void onScrollChanged() {
                    invalidateGlass(root);
                }
            });
            // 页面切换、动画位移时也要重新采样：每帧检查玻璃视图的位置有没有变
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    refreshMovedGlass(root);
                    return true;
                }
            });
        } catch (Throwable th) {
        }
    }

    private static void refreshMovedGlass(View view) {
        if (view == null) {
            return;
        }
        try {
            if (view.getBackground() instanceof Glass) {
                int[] loc = new int[2];
                view.getLocationOnScreen(loc);
                int[] prev = sGlassPos.get(view);
                if (prev == null || prev[0] != loc[0] || prev[1] != loc[1]) {
                    sGlassPos.put(view, loc);
                    view.invalidate();
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) view;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    refreshMovedGlass(vg.getChildAt(i));
                }
            }
        } catch (Throwable th) {
        }
    }

    private static void invalidateGlass(View view) {
        if (view == null) {
            return;
        }
        try {
            if (view.getBackground() instanceof Glass) {
                view.invalidate();
            }
            if (view instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) view;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    invalidateGlass(vg.getChildAt(i));
                }
            }
        } catch (Throwable th) {
        }
    }

    /** 整张底图的平均亮度（0~1）。滚动时不变，避免玻璃忽明忽暗。 */
    private static float globalLum(Bitmap bmp) {
        if (bmp == null) {
            return 0.4f;
        }
        try {
            int n = 0;
            float sum = 0.0f;
            int step = Math.max(1, Math.min(bmp.getWidth(), bmp.getHeight()) / 24);
            for (int y = step / 2; y < bmp.getHeight(); y += step) {
                for (int x = step / 2; x < bmp.getWidth(); x += step) {
                    int c = bmp.getPixel(x, y);
                    sum += 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255);
                    n++;
                }
            }
            return n == 0 ? 0.4f : sum / (n * 255.0f);
        } catch (Throwable th) {
            return 0.4f;
        }
    }

    private static boolean bitmapSizeMismatch(int w, int h) {
        return sBmp == null || sBmp.getWidth() != w || sBmp.getHeight() != h;
    }

    /** 程序生成的环境光底图：底色 + 主题色光斑 + 一道斜向光带 */
    private static Bitmap ambient(Context ctx, int w, int h) {
        try {
            Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(Ui.BG);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            int accent = Theme.accent();
            int a1 = (accent & 0xFFFFFF) | 0x99000000;
            int a2 = (accent & 0xFFFFFF) | 0x40000000;
            p.setShader(new android.graphics.RadialGradient(w * 0.18f, h * 0.12f, Math.max(w, h) * 0.55f,
                    new int[]{a1, a2, 0x00FFFFFF}, new float[]{0.0f, 0.45f, 1.0f}, Shader.TileMode.CLAMP));
            c.drawRect(0.0f, 0.0f, (float) w, (float) h, p);
            int accent2 = (accent & 0xFFFFFF) | 0x73000000;
            p.setShader(new android.graphics.RadialGradient(w * 0.92f, h * 0.88f, Math.max(w, h) * 0.5f,
                    new int[]{Ui.isDark() ? 0x33FFFFFF : 0x66FFFFFF, accent2, 0x00FFFFFF}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
            c.drawRect(0.0f, 0.0f, (float) w, (float) h, p);
            p.setShader(new LinearGradient(0.0f, 0.0f, (float) w, (float) (h * 0.6f),
                    new int[]{0x44FFFFFF, 0x00FFFFFF, 0x00000000}, new float[]{0.0f, 0.5f, 1.0f}, Shader.TileMode.CLAMP));
            c.drawRect(0.0f, 0.0f, (float) w, (float) h, p);
            p.setShader(null);
            return bmp;
        } catch (Throwable th) {
            return null;
        }
    }

    /** 真·平滑模糊：1/2 分辨率下做 3 次可分离盒式模糊（近似高斯），再放大回来。 */
    private static Bitmap blurDown(Bitmap src) {
        if (src == null) {
            return null;
        }
        try {
            int w0 = src.getWidth();
            int h0 = src.getHeight();
            int w = Math.max(64, w0 / 2);
            int h = Math.max(64, h0 / 2);
            Bitmap small = Bitmap.createScaledBitmap(src, w, h, true);
            int[] pix = new int[w * h];
            small.getPixels(pix, 0, w, 0, 0, w, h);
            int[] tmp = new int[w * h];
            int r = 5;
            for (int pass = 0; pass < 2; pass++) {
                boxH(pix, tmp, w, h, r);
                boxV(tmp, pix, w, h, r);
            }
            small.setPixels(pix, 0, w, 0, 0, w, h);
            return Bitmap.createScaledBitmap(small, w0, h0, true);
        } catch (Throwable th) {
            return src;
        }
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int win = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sr = 0;
            int sg = 0;
            int sb = 0;
            for (int k = -r; k <= r; k++) {
                int c = in[row + clamp(k, 0, w - 1)];
                sr += (c >> 16) & 255;
                sg += (c >> 8) & 255;
                sb += c & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = (0xFF000000) | ((sr / win) << 16) | ((sg / win) << 8) | (sb / win);
                int add = in[row + clamp(x + r + 1, 0, w - 1)];
                int sub = in[row + clamp(x - r, 0, w - 1)];
                sr += ((add >> 16) & 255) - ((sub >> 16) & 255);
                sg += ((add >> 8) & 255) - ((sub >> 8) & 255);
                sb += (add & 255) - (sub & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int win = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int sr = 0;
            int sg = 0;
            int sb = 0;
            for (int k = -r; k <= r; k++) {
                int c = in[clamp(k, 0, h - 1) * w + x];
                sr += (c >> 16) & 255;
                sg += (c >> 8) & 255;
                sb += c & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = (0xFF000000) | ((sr / win) << 16) | ((sg / win) << 8) | (sb / win);
                int add = in[clamp(y + r + 1, 0, h - 1) * w + x];
                int sub = in[clamp(y - r, 0, h - 1) * w + x];
                sr += ((add >> 16) & 255) - ((sub >> 16) & 255);
                sg += ((add >> 8) & 255) - ((sub >> 8) & 255);
                sb += (add & 255) - (sub & 255);
            }
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static void clearColorBackgrounds(View view) {
        if (view == null) {
            return;
        }
        try {
            if (view.getBackground() instanceof ColorDrawable) {
                view.setBackground(null);
            }
            if (view instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) view;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    clearColorBackgrounds(vg.getChildAt(i));
                }
            }
        } catch (Throwable th) {
        }
    }

    private static void removeBgViews(View root) {
        if (!(root instanceof ViewGroup)) {
            return;
        }
        ViewGroup vg = (ViewGroup) root;
        View bg = vg.findViewWithTag(TAG_BG);
        if (bg != null) {
            vg.removeView(bg);
        }
        View scrim = vg.findViewWithTag(TAG_SCRIM);
        if (scrim != null) {
            vg.removeView(scrim);
        }
    }

    private static Bitmap centerCrop(Bitmap bitmap, int i, int i2) {
        try {
            float fMax = Math.max(i / bitmap.getWidth(), i2 / bitmap.getHeight());
            int iMax = Math.max(i, Math.round(bitmap.getWidth() * fMax));
            int iMax2 = Math.max(i2, Math.round(bitmap.getHeight() * fMax));
            return Bitmap.createBitmap(Bitmap.createScaledBitmap(bitmap, iMax, iMax2, true), (iMax - i) / 2, (iMax2 - i2) / 2, i, i2);
        } catch (Throwable th) {
            return bitmap;
        }
    }

    private static void paint(View view, String str) {
        try {
            Drawable background = view.getBackground();
            if ((background instanceof GradientDrawable) && !(view instanceof TextView)) {
                if (view instanceof ScrollView) {
                    view.setBackground(null);
                } else {
                    GradientDrawable gradientDrawable = (GradientDrawable) background.mutate();
                    boolean light = !Ui.isDark();
                    boolean glassSet = false;
                    Bitmap[] rp = sRootNow == null ? null : sRootBmp.get(sRootNow);
                    Bitmap lens = null;
                    if (rp != null) {
                        lens = "liquid_clear".equals(str) ? rp[0] : rp[1];
                    }
                    if (isLiquid(str) && lens != null && (view instanceof LinearLayout) && !(view instanceof Button)) {
                        float corner = gradientDrawable.getCornerRadius();
                        if (corner <= 0.0f) {
                            corner = dp(view.getContext(), 18.0f);
                        }
                        ImageView bgv = sRootNow == null ? null : (ImageView) sRootNow.findViewWithTag(TAG_BG);
                        Float lumo = sRootNow == null ? null : sRootLum.get(sRootNow);
                        float lum = lumo == null ? 0.4f : lumo.floatValue();
                        view.setBackground(new Glass(view, lens, bgv, lens.getWidth(), lens.getHeight(), corner, dp(view.getContext(), 1.0f), light ? 0x99FFFFFF : 0x33FFFFFF, light, lum));
                        glassSet = true;
                    } else if (isLiquid(str)) {
                        // 非卡片（页面容器、外壳）不要套玻璃：去掉背景，否则整屏会出现一圈描边
                        view.setBackground(null);
                        glassSet = true;
                    } else if ("frost".equals(str)) {
                        gradientDrawable.setAlpha(light ? 235 : 225);
                        gradientDrawable.setStroke(0, 0);
                    } else if ("outline".equals(str)) {
                        if (light) {
                            gradientDrawable.setAlpha(255);
                            gradientDrawable.setColor(0xD9FFFFFF);
                            gradientDrawable.setStroke(dp(view.getContext(), 1.0f), 0x66000000);
                        } else {
                            gradientDrawable.setAlpha(22);
                            gradientDrawable.setStroke(dp(view.getContext(), 1.0f), -1711276033);
                        }
                    } else if ("neumorph".equals(str)) {
                        gradientDrawable.setAlpha(255);
                        gradientDrawable.setColors(light ? new int[]{0xFFFFFFFF, 0xFFE9EDF3} : new int[]{-133229542, -14011070});
                        gradientDrawable.setOrientation(GradientDrawable.Orientation.TL_BR);
                        gradientDrawable.setStroke(dp(view.getContext(), 1.0f), light ? 0x33000000 : 587202559);
                    } else if ("glow".equals(str)) {
                        gradientDrawable.setAlpha(250);
                        gradientDrawable.setStroke(dp(view.getContext(), 1.0f), Theme.accent());
                    } else if ("tint".equals(str)) {
                        gradientDrawable.setAlpha(255);
                        gradientDrawable.setColors(light ? new int[]{(Theme.accent() & 0xFFFFFF) | 0x4D000000, 0x333B82F6, 0x3DEC4899} : new int[]{(Theme.accent() & 16777215) | 1291845632, 861971962, 1039430326});
                        gradientDrawable.setOrientation(GradientDrawable.Orientation.TL_BR);
                        gradientDrawable.setStroke(dp(view.getContext(), 1.0f), light ? Theme.accent() : 1124073471);
                    } else {
                        gradientDrawable.setAlpha(255);
                        gradientDrawable.setStroke(0, 0);
                    }
                    if (!glassSet) {
                        view.setBackground(gradientDrawable);
                    }
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup viewGroup = (ViewGroup) view;
                for (int i = 0; i < viewGroup.getChildCount(); i++) {
                    paint(viewGroup.getChildAt(i), str);
                }
            }
        } catch (Throwable th) {
        }
    }

    static class Glass extends Drawable {
        private final Bitmap bg;
        private final ImageView bgView;
        private final Matrix matrix;
        private final Path clip;
        private final Paint paint;
        private final Paint adapt = new Paint(1);
        private final Paint rim;
        private final Paint lens;
        private final Paint fill;
        private final View owner;
        private final float radius;
        private final int sh;
        private final float stroke;
        private final int sw;
        private final int tint;
        private final boolean dark;
        private final float lum;

        private int lastW = -1;
        private int lastH = -1;
        private Shader tintShader;
        private Shader sheenShader;
        private Shader shadeShader;
        private Shader rimShader;

        Glass(View view, Bitmap bitmap, ImageView bgView, int i, int i2, float f, float f2, int i3, boolean light, float lum) {
            this.bgView = bgView;
            this.lum = lum;
            this.matrix = new Matrix();
            this.paint = new Paint(1);
            this.rim = new Paint(1);
            this.lens = new Paint(3);
            this.fill = new Paint(1);
            this.clip = new Path();
            this.owner = view;
            this.bg = bitmap;
            this.sw = Math.max(1, i);
            this.sh = Math.max(1, i2);
            this.radius = f;
            this.stroke = f2;
            this.tint = i3;
            this.dark = !light;
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(f2);
            rim.setStyle(Paint.Style.STROKE);
        }

        @Override
        public void draw(Canvas canvas) {
            RectF r = new RectF(getBounds());
            Path path = this.clip;
            path.reset();
            path.addRoundRect(r, this.radius, this.radius, Path.Direction.CW);
            // 外圈软阴影（没被 clip 掉），避免卡片和花哨底图糊成一片
            try {
                this.fill.setShader(null);
                this.fill.setColor(this.dark ? 0x40000000 : 0x33000000);
                RectF shadow = new RectF(r.left - this.stroke, r.top - this.stroke * 0.4f, r.right + this.stroke, r.bottom + this.stroke * 2.2f);
                canvas.drawRoundRect(shadow, this.radius + this.stroke, this.radius + this.stroke, this.fill);
            } catch (Throwable th) {
            }
            canvas.save();
            canvas.clipPath(path);

            // 1) 折射底图：采样背景，略微放大做出「玻璃凸起」的位移
            Bitmap b = this.bg;
            Rect src = null;
            if (b != null && !b.isRecycled()) {
                // 用背景 ImageView 实际显示的矩阵，反算出卡片背后对应的底图区域
                // （FIT_XY / CENTER_CROP 都能对上，不会出现错位、重影）
                float zoom = 1.0f;
                float growX = r.width() * (zoom - 1.0f) / 2.0f;
                float growY = r.height() * (zoom - 1.0f) / 2.0f;
                src = sampleRect(r, growX, growY, b);
                RectF dst = new RectF(r.left - growX, r.top - growY, r.right + growX, r.bottom + growY);
                boolean lensed = false;
                if (USE_LENS && Build.VERSION.SDK_INT >= 33) {
                    try {
                        Object shader = buildLensShader(r, b);
                        if (shader != null) {
                            this.lens.setShader((Shader) shader);
                            canvas.drawRoundRect(r, this.radius, this.radius, this.lens);
                            this.lens.setShader(null);
                            lensed = true;
                        }
                    } catch (Throwable th) {
                    }
                }
                if (!lensed) {
                    try {
                        canvas.drawBitmap(b, src, dst, this.lens);
                    } catch (Throwable th2) {
                    }
                }

            } else {
                this.fill.setColor(this.tint);
                canvas.drawRoundRect(r, this.radius, this.radius, this.fill);
            }

            // 1.5) 自适应：用整张底图的平均亮度（不随滚动变化，避免闪烁），亮底压暗、暗底提亮
            try {
                float lum = this.lum;
                if (this.dark) {
                    float a = (lum - 0.55f) * 0.9f;
                    if (a < 0.0f) {
                        a = 0.0f;
                    }
                    if (a > 0.32f) {
                        a = 0.32f;
                    }
                    this.adapt.setColor(((int) (a * 255.0f)) << 24);
                } else {
                    float a = (0.5f - lum) * 0.9f;
                    if (a < 0.0f) {
                        a = 0.0f;
                    }
                    if (a > 0.35f) {
                        a = 0.35f;
                    }
                    this.adapt.setColor(0x00FFFFFF | (((int) (a * 255.0f)) << 24));
                }
                canvas.drawRoundRect(r, this.radius, this.radius, this.adapt);
            } catch (Throwable th) {
            }

            if (this.lastW != (int) r.width() || this.lastH != (int) r.height()) {
                this.lastW = (int) r.width();
                this.lastH = (int) r.height();
                buildShaders(r);
            }

            // 2) 玻璃染色层（带主题色倾向）
            this.paint.setShader(this.tintShader);
            canvas.drawRoundRect(r, this.radius, this.radius, this.paint);
            this.paint.setShader(null);

            // 3) 顶部高光：一道从左上斜下来的柔光
            this.paint.setShader(this.sheenShader);
            canvas.drawRoundRect(r, this.radius, this.radius, this.paint);
            this.paint.setShader(null);

            // 4) 底部内阴影，让边缘有厚度
            this.paint.setShader(this.shadeShader);
            canvas.drawRoundRect(r, this.radius, this.radius, this.paint);
            this.paint.setShader(null);

            // 5) 外圈暗边 + 左上亮边（rim light）
            this.rim.setStrokeWidth(this.stroke);
            this.rim.setColor(this.dark ? 0x33000000 : 0x22000000);
            this.rim.setShader(null);
            canvas.drawRoundRect(inset(r, this.stroke / 2.0f), this.radius - this.stroke / 2.0f, this.radius - this.stroke / 2.0f, this.rim);

            this.rim.setStrokeWidth(this.stroke * 1.6f);
            this.rim.setShader(this.rimShader);
            float in = this.stroke * 0.75f;
            canvas.drawRoundRect(inset(r, in), Math.max(0.0f, this.radius - in), Math.max(0.0f, this.radius - in), this.rim);
            this.rim.setShader(null);
            canvas.restore();
        }

        /** 按背景实际显示矩阵反算一张底图区域（grow 为向外多取的像素） */
        private Rect sampleRect(RectF r, float growX, float growY, Bitmap b) {
            Rect out;
            int[] loc = new int[2];
            int[] bgLoc = new int[2];
            try {
                this.owner.getLocationOnScreen(loc);
                if (this.bgView != null) {
                    this.bgView.getLocationOnScreen(bgLoc);
                }
            } catch (Throwable th) {
            }
            try {
                float[] pts = new float[]{
                        loc[0] - bgLoc[0] - growX, loc[1] - bgLoc[1] - growY,
                        loc[0] - bgLoc[0] + r.width() + growX, loc[1] - bgLoc[1] + r.height() + growY};
                if (this.bgView != null) {
                    this.bgView.getImageMatrix().invert(this.matrix);
                    this.matrix.mapPoints(pts);
                }
                int x0 = clamp((int) pts[0], 0, b.getWidth() - 1);
                int y0 = clamp((int) pts[1], 0, b.getHeight() - 1);
                int x1 = clamp((int) pts[2], x0 + 1, b.getWidth());
                int y1 = clamp((int) pts[3], y0 + 1, b.getHeight());
                out = new Rect(x0, y0, x1, y1);
            } catch (Throwable th) {
                out = new Rect(0, 0, b.getWidth(), b.getHeight());
            }
            return out;
        }

        /** 卡片边缘的平滑透镜：AGSL（API 33+），把采样点往中心拉，越靠边拉得越多。 */
        private Object buildLensShader(RectF r, Bitmap b) throws Exception {
            if (this.bgView == null) {
                return null;
            }
            int[] loc = new int[2];
            int[] bgLoc = new int[2];
            this.owner.getLocationOnScreen(loc);
            this.bgView.getLocationOnScreen(bgLoc);
            Matrix m = new Matrix(this.bgView.getImageMatrix());
            m.postTranslate((float) (bgLoc[0] - loc[0]), (float) (bgLoc[1] - loc[1]));
            android.graphics.BitmapShader bs = new android.graphics.BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            bs.setLocalMatrix(m);
            Class<?> cls = Class.forName("android.graphics.RuntimeShader");
            Object sh = cls.getConstructor(String.class).newInstance(
                    "uniform shader content;" +
                    "uniform float2 center;" +
                    "uniform float2 halfSize;" +
                    "uniform float radius;" +
                    "uniform float edge;" +
                    "uniform float strength;" +
                    "half4 main(float2 p) {" +
                    "  float2 q = abs(p - center) - (halfSize - float2(radius, radius));" +
                    "  float d = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;" +
                    "  float t = smoothstep(-edge, 0.0, d);" +
                    "  float2 dir = p - center;" +
                    "  float len = length(dir);" +
                    "  if (len < 0.001) { return content.eval(p); }" +
                    "  dir = dir / len;" +
                    "  float2 sp = p - dir * (t * t * edge * strength);" +
                    "  return content.eval(sp);" +
                    "}");
            cls.getMethod("setInputShader", String.class, Shader.class).invoke(sh, "content", bs);
            float dens = this.owner.getResources().getDisplayMetrics().density;
            cls.getMethod("setFloatUniform", String.class, float[].class).invoke(sh, "center",
                    new float[]{r.centerX(), r.centerY()});
            cls.getMethod("setFloatUniform", String.class, float[].class).invoke(sh, "halfSize",
                    new float[]{r.width() / 2.0f, r.height() / 2.0f});
            cls.getMethod("setFloatUniform", String.class, float[].class).invoke(sh, "radius",
                    new float[]{this.radius});
            cls.getMethod("setFloatUniform", String.class, float[].class).invoke(sh, "edge",
                    new float[]{dens * 14.0f});
            cls.getMethod("setFloatUniform", String.class, float[].class).invoke(sh, "strength",
                    new float[]{0.7f});
            return sh;
        }

        /** 内侧缩进矩形 */
        private static RectF inset(RectF r, float d) {
            return new RectF(r.left + d, r.top + d, r.right - d, r.bottom - d);
        }

        private static int clamp(int v, int lo, int hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }

        private void buildShaders(RectF r) {
            if (r.width() <= 1.0f || r.height() <= 1.0f) {
                return;
            }
            float cx = r.centerX();
            float cy = r.centerY();
            float w = r.width();
            float h = r.height();
            int tintA = this.dark ? 0x12000000 : 0x4DFFFFFF;
            int tintB = this.dark ? 0x14AFBDD6 : 0x40DCE6F5;
            int tintC = this.dark ? 0x12000000 : 0x4DFFFFFF;
            this.tintShader = new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{tintA, tintB, tintC}, new float[]{0.0f, 0.55f, 1.0f}, Shader.TileMode.CLAMP);
            // 斜向高光：左上到右下，顶部强、底部弱
            this.sheenShader = new LinearGradient(r.left, r.top, cx, cy + h * 0.35f,
                    new int[]{this.dark ? 0x12FFFFFF : 0x66FFFFFF, this.dark ? 0x04FFFFFF : 0x26FFFFFF, 0x00FFFFFF},
                    new float[]{0.0f, 0.28f, 1.0f}, Shader.TileMode.CLAMP);
            this.shadeShader = new LinearGradient(cx, r.bottom - h * 0.45f, cx, r.bottom,
                    new int[]{0x00000000, this.dark ? 0x26000000 : 0x14000000},
                    new float[]{0.0f, 1.0f}, Shader.TileMode.CLAMP);
            this.rimShader = new LinearGradient(r.left, r.top, r.right, r.bottom,
                    new int[]{this.dark ? 0xE6FFFFFF : 0xFFFFFFFF, this.dark ? 0x4DFFFFFF : 0x66FFFFFF,
                            0x00000000, this.dark ? 0x4DFFFFFF : 0x33000000},
                    new float[]{0.0f, 0.35f, 0.72f, 1.0f}, Shader.TileMode.CLAMP);
        }

        @Override
        public void setAlpha(int i) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return -3;
        }
    }
}
