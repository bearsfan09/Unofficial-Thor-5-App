package com.thor5.gallery;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Unofficial gallery for ATN Thor 5 scopes.
 * Scope tab: list / download / delete recordings over the scope's Wi-Fi (gallery service, TCP 3450).
 * Convert tab: rewrap or re-encode downloaded videos so the phone gallery plays them.
 * Never touches control port 3425.
 */
public class MainActivity extends Activity {
    static final String SCOPE_IP = "192.168.42.1";
    static final int GALLERY_PORT = 3450;
    static final int REQ_PICK = 42, REQ_PERM = 43, REQ_TREE_ORIG = 44, REQ_TREE_CONV = 45;
    TextView tvOrig, tvConv;
    static final String DEF_ORIG = "Movies/Thor5 Originals", DEF_CONV = "Movies/Thor5";
    /** Older download locations that are also shown as originals. */
    static final String[] LEGACY_ORIG = {"Download/thor5-videos", "Download/Thor5"};

    // ---------------------------------------------------------------- themes

    static class Pal {
        final String name; final int bg, card, text, sub, accent, onAccent, radius; final boolean outline;
        Pal(String n, int bg, int card, int text, int sub, int accent, int onAccent, int radius, boolean outline) {
            name = n; this.bg = bg; this.card = card; this.text = text; this.sub = sub;
            this.accent = accent; this.onAccent = onAccent; this.radius = radius; this.outline = outline;
        }
    }
    static Pal p(String n, int bg, int card, int text, int sub, int accent, int onAccent, int radius, boolean outline) {
        return new Pal(n, 0xFF000000 | bg, 0xFF000000 | card, 0xFF000000 | text, 0xFF000000 | sub, 0xFF000000 | accent, 0xFF000000 | onAccent, radius, outline);
    }
    static final Pal[] PALS = {
            p("Midnight", 0x121316, 0x23252B, 0xFFFFFF, 0x9A9DA6, 0x3D7BFF, 0xFFFFFF, 24, false),
            p("Thermal", 0x14061F, 0x2A1140, 0xFFFFFF, 0xC9A6E8, 0xFF4FD8, 0x1A0026, 14, false),
            p("White Hot", 0xF4F4F4, 0xFFFFFF, 0x111111, 0x666666, 0x111111, 0xFFFFFF, 6, false),
            p("Black Hot", 0x000000, 0x1A1A1A, 0xFFFFFF, 0x8C8C8C, 0xFFFFFF, 0x000000, 6, false),
            p("Ironbow", 0x12061A, 0x2B0F3A, 0xFFE9B0, 0xD9A066, 0xFF8A00, 0x1A0A00, 12, false),
            p("Night Vision", 0x020A02, 0x0A1F0A, 0x7CFF6B, 0x3FA33A, 0x39FF14, 0x021002, 2, true),
            p("Red Light", 0x0A0000, 0x1F0505, 0xFF5A4D, 0xA83A32, 0xFF2A1A, 0x000000, 8, true),
            p("Hunter Orange", 0x16130F, 0x2A241C, 0xFFF3E6, 0xB3A28E, 0xFF6A00, 0x1A0B00, 10, false),
            p("Woodland", 0x1B2117, 0x2D3625, 0xE9E6D5, 0x9BA387, 0x8DA34B, 0x141A0D, 8, false),
            p("Desert Tan", 0xE9DFC9, 0xF6EFDF, 0x3B3222, 0x7A6C52, 0x8A6A2F, 0xFFFFFF, 10, false),
            p("Coyote", 0x2B241A, 0x3D3426, 0xF1E6D0, 0xB5A584, 0xC9A45C, 0x241C0E, 4, false),
            p("OD Green", 0x23281C, 0x353C2A, 0xE4E8D4, 0x9DA587, 0xB6C36A, 0x1B2010, 0, false),
            p("Gunmetal", 0x1C1F23, 0x2C3138, 0xE6EAF0, 0x8E97A3, 0x7FA6C9, 0x0F1418, 6, false),
            p("Steel Blue", 0x0F1B2A, 0x1B2C42, 0xEAF2FF, 0x8FA6C4, 0x4DA3FF, 0x06121F, 16, false),
            p("Arctic", 0xEEF4F8, 0xFFFFFF, 0x12202B, 0x5C7385, 0x0A84C6, 0xFFFFFF, 18, false),
            p("Snow", 0xFFFFFF, 0xF0F1F3, 0x1C1C1E, 0x6E6E73, 0x007AFF, 0xFFFFFF, 14, false),
            p("Paper", 0xFAF7F0, 0xFFFFFF, 0x2B2A27, 0x77736A, 0xB5472F, 0xFFFFFF, 4, true),
            p("Blaze Pink", 0x1A0F16, 0x2E1A27, 0xFFEAF4, 0xC495AE, 0xFF3D8B, 0xFFFFFF, 24, false),
            p("Sunset", 0x1F1020, 0x361B33, 0xFFE8D6, 0xC9A08F, 0xFF7847, 0x24100A, 20, false),
            p("Ocean", 0x06161C, 0x0D2A33, 0xE2FAFF, 0x7FB3BF, 0x00C2D1, 0x00181B, 20, false),
            p("Forest", 0x0C1A12, 0x16301F, 0xE6F5EA, 0x86AD92, 0x34C46B, 0x04140A, 12, false),
            p("Amber Terminal", 0x0B0700, 0x1C1300, 0xFFB000, 0xA87400, 0xFFB000, 0x0B0700, 0, true),
            p("Cyber", 0x0A0A14, 0x16162B, 0xE8F7FF, 0x7F8CB8, 0x00F0FF, 0x001318, 0, true),
            p("Synthwave", 0x1A1033, 0x2C1B52, 0xFDE7FF, 0xB493D6, 0xF72585, 0xFFFFFF, 16, false),
            p("Bears", 0x0B162A, 0x14233F, 0xFFFFFF, 0x9AA7BD, 0xC83803, 0xFFFFFF, 10, false),
            p("Crimson", 0x170608, 0x2B0D11, 0xFFECEE, 0xC08A90, 0xD7263D, 0xFFFFFF, 8, false),
            p("Gold", 0x14120B, 0x262214, 0xFFF8DC, 0xB5A46C, 0xE6B422, 0x1A1400, 12, false),
            p("Slate Mono", 0x2A2D32, 0x3A3E45, 0xF2F3F5, 0xA9AEB6, 0xD0D4DA, 0x1A1C20, 30, false),
            p("High Contrast", 0x000000, 0x000000, 0xFFFFFF, 0xFFFFFF, 0xFFE600, 0x000000, 0, true),
            p("Lavender", 0xF3EEFA, 0xFFFFFF, 0x2A2140, 0x756A91, 0x7B4FD6, 0xFFFFFF, 22, false),
    };
    Pal P;

    // ---------------------------------------------------------------- data

    static class PhoneFile {
        Uri uri; String name, rel; long size; boolean converted, checked; Bitmap thumb; String state = "";
        String path() { return rel + name; }
    }
    static class Item {
        String name, path, thumbPath, type; long size, timestamp; boolean checked; Bitmap thumb; String state = "";
        PhoneFile orig; String convPath;
    }

    final List<Item> items = new ArrayList<>();
    final List<PhoneFile> phone = new ArrayList<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    final ExecutorService exec = Executors.newSingleThreadExecutor(); // one job, one scope connection at a time

    ConnectivityManager cm;
    ConnectivityManager.NetworkCallback netCb;
    volatile Network wifi;
    volatile boolean scopeUp, cancel, busy;
    SharedPreferences prefs;

    TextView status, chip;
    ProgressBar bar;
    Button[] tabs = new Button[4];
    View[] panes = new View[4];
    int tab;
    volatile int jobTab;
    boolean webOk, webErr;
    int webRetries;
    final String[] tabStatus = {"", "", "", ""};
    Button bRefresh, bSelAll, bDownload, bDelete, bStop, bWifi, cRefresh, cSelAll, cConvert, cOther, cPlay, cStop;
    ScopeAdapter scopeAdapter;
    PhoneAdapter phoneAdapter;
    WebView web;
    // Live view
    Button bLive, bFull, bCast;
    FrameLayout liveBox;
    android.view.TextureView liveTex;
    TextView liveMsg;
    LiveStream live;
    android.view.Surface liveSurface;
    boolean liveOn, full;
    int liveW = 4, liveH = 3;
    View[] chrome;
    LinearLayout rootView;
    final List<View> lockWhenBusy = new ArrayList<>();

    // ---------------------------------------------------------------- styling helpers

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable shape(Pal q, int fill, boolean stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(q.radius));
        if (stroke) g.setStroke(dp(1) + 1, q.accent);
        return g;
    }

    void paint(Button b, boolean primary) {
        GradientDrawable g = shape(P, primary ? P.accent : P.card, P.outline && !primary);
        if (primary) {
            g.setOrientation(GradientDrawable.Orientation.TL_BR);
            g.setColors(new int[]{mix(P.accent, Color.WHITE, 0.28f), P.accent, mix(P.accent, Color.BLACK, 0.12f)});
        } else if (!P.outline) {
            g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            g.setColors(new int[]{mix(P.card, P.text, 0.05f), P.card});
        }
        b.setBackground(g);
        b.setTextColor(primary ? P.onAccent : P.text);
    }

    Button mkButton(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setMaxLines(1);
        b.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        b.setOnClickListener(v -> { haptic(v); l.onClick(v); });
        press(b);
        paint(b, false);
        return b;
    }

    /** Buttons dip slightly while pressed. */
    void press(View b) {
        b.setOnTouchListener((v, e) -> {
            if (!anim() || v.getTag() instanceof android.animation.Animator) return false;
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70).start();
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
            return false;
        });
    }

    /** A row of equal-size buttons. */
    LinearLayout row(Button... bs) {
        LinearLayout r = new LinearLayout(this);
        r.setBaselineAligned(false);
        for (Button b : bs) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            r.addView(b, lp);
        }
        return r;
    }

    boolean anim() { return prefs.getBoolean("anim", true); }
    void haptic(View v) {
        if (prefs.getBoolean("haptic", true)) v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
    }
    static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** The app's own mark: a scope reticle with a 5 in the middle. */
    static class Logo extends android.graphics.drawable.Drawable {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final int ring, five; int alpha = 255;
        Logo(int ring, int five) { this.ring = ring; this.five = five; }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float s = Math.min(b.width(), b.height()), cx = b.exactCenterX(), cy = b.exactCenterY(), r = s * 0.42f;
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setColor(ring); p.setAlpha(alpha);
            p.setStrokeWidth(s * 0.07f);
            c.drawCircle(cx, cy, r, p);
            p.setStrokeWidth(s * 0.05f);
            float in = r * 0.62f, out = r * 1.16f;
            c.drawLine(cx - out, cy, cx - in, cy, p); c.drawLine(cx + in, cy, cx + out, cy, p);
            c.drawLine(cx, cy - out, cx, cy - in, p); c.drawLine(cx, cy + in, cx, cy + out, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(five); p.setAlpha(alpha);
            p.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTextSize(r * 1.05f);
            android.graphics.Paint.FontMetrics fm = p.getFontMetrics();
            c.drawText("5", cx, cy - (fm.ascent + fm.descent) / 2, p);
        }
        @Override public void setAlpha(int a) { alpha = a; }
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** A thin border with a light that travels around it. */
    class Ring extends android.graphics.drawable.Drawable {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Matrix m = new android.graphics.Matrix();
        final android.graphics.RectF r = new android.graphics.RectF();
        final float radius, width;
        float angle;
        android.graphics.SweepGradient sweep;
        Ring(int radiusDp) {
            radius = dp(radiusDp);
            width = dp(3);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(width);
        }
        @Override protected void onBoundsChange(android.graphics.Rect b) {
            sweep = new android.graphics.SweepGradient(b.exactCenterX(), b.exactCenterY(),
                    new int[]{0x00FFFFFF, 0x00FFFFFF, 0xFFFFE600, 0xFFFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.45f, 0.8f, 0.97f, 1f});
        }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            if (sweep == null || b.isEmpty()) return;
            m.setRotate(angle, b.exactCenterX(), b.exactCenterY());
            sweep.setLocalMatrix(m);
            paint.setShader(sweep);
            r.set(b.left + width / 2, b.top + width / 2, b.right - width / 2, b.bottom - width / 2);
            float rad = Math.min(radius, r.height() / 2);
            c.drawRoundRect(r, rad, rad, paint);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(android.graphics.ColorFilter f) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Pulse plus a travelling border light: marks something as "tap me". Static again once the thing is fine. */
    void pulse(View v, boolean on, int radiusDp) {
        on = on && anim();
        Object t = v.getTag();
        if (on == (t instanceof android.animation.Animator)) return;
        if (!on) {
            ((android.animation.Animator) t).cancel();
            v.setTag(null);
            v.setForeground(null);
            v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f);
            return;
        }
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.6f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.95f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.95f));
        a.setDuration(800);
        a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        final Ring ring = new Ring(radiusDp);
        v.setForeground(ring);
        android.animation.ValueAnimator spin = android.animation.ValueAnimator.ofFloat(0f, 360f);
        spin.setDuration(1600);
        spin.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        spin.setInterpolator(new android.view.animation.LinearInterpolator());
        spin.addUpdateListener(x -> { ring.angle = (Float) x.getAnimatedValue(); ring.invalidateSelf(); });
        android.animation.AnimatorSet set = new android.animation.AnimatorSet();
        set.playTogether(a, spin);
        set.start();
        v.setTag(set);
    }

    void en(View v, boolean e) { v.setEnabled(e); v.setAlpha(e ? 1f : 0.4f); }

    TextView label(String s, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(bold ? P.text : P.sub);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(3), dp(10), dp(3), dp(4));
        return t;
    }

    // ---------------------------------------------------------------- UI

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("thor5", MODE_PRIVATE);
        P = PALS[Math.max(0, Math.min(PALS.length - 1, prefs.getInt("theme", 0)))];
        boolean light = Color.luminance(P.bg) > 0.5f;
        getWindow().getDecorView().setSystemUiVisibility(light
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        getWindow().setBackgroundDrawable(new ColorDrawable(P.bg));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        rootView = root;
        root.setBackgroundColor(P.bg);
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            if (full) v.setPadding(0, 0, 0, 0);
            else v.setPadding(dp(8) + ins.getSystemWindowInsetLeft(), dp(8) + ins.getSystemWindowInsetTop(),
                    dp(8) + ins.getSystemWindowInsetRight(), dp(8) + ins.getSystemWindowInsetBottom());
            return ins.consumeSystemWindowInsets();
        });

        // Header: title + connection light
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(new Logo(P.accent, P.text));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(34), dp(34));
        llp.rightMargin = dp(6);
        head.addView(logo, llp);
        TextView title = new TextView(this);
        title.setText("Unofficial Thor 5 App");
        title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(10, 20, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(P.text);
        title.setPadding(dp(3), 0, 0, 0);
        title.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dp(32), 1f);
        tlp.rightMargin = dp(8);
        head.addView(title, tlp);
        chip = new TextView(this);
        chip.setTextSize(13);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setTextColor(Color.WHITE);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setOnClickListener(v -> { haptic(v); openWifi(); });
        head.addView(chip);
        root.addView(head);

        String[] names = {"Scope", "Convert", "Controls", "Settings"};
        for (int i = 0; i < 4; i++) { final int n = i; tabs[i] = mkButton(names[i], v -> showTab(n)); }
        LinearLayout tabRow = row(tabs);
        root.addView(tabRow);
        View line = new View(this);
        GradientDrawable lg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{P.accent, mix(P.accent, P.bg, 0.5f), P.bg});
        line.setBackground(lg);
        LinearLayout.LayoutParams lnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2));
        lnp.setMargins(dp(3), dp(2), dp(3), dp(4));
        root.addView(line, lnp);

        status = new TextView(this);
        status.setTextColor(P.sub);
        status.setTextSize(13);
        status.setPadding(dp(3), 0, dp(3), 0);
        status.setGravity(Gravity.CENTER_VERTICAL);
        // The status line shares its row with the Live view button, which only shows on the Controls tab.
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        statusRow.addView(status, new LinearLayout.LayoutParams(0, dp(22), 1f));
        bLive = mkButton("Live stream", v -> setLive(!liveOn));
        bLive.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        blp.setMargins(dp(3), 0, dp(3), dp(3));
        statusRow.addView(bLive, blp);
        root.addView(statusRow);
        chrome = new View[]{head, tabRow, line, statusRow};
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(P.accent));
        bar.setVisibility(View.GONE);
        root.addView(bar);

        FrameLayout body = new FrameLayout(this);
        // Faint reticle watermark behind the lists, so an empty screen isn't blank.
        ImageView mark = new ImageView(this);
        Logo wm = new Logo(P.sub, P.sub);
        wm.setAlpha(Color.luminance(P.bg) > 0.5f ? 34 : 26);
        mark.setImageDrawable(wm);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(240), dp(240), Gravity.CENTER);
        body.addView(mark, mlp);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- Scope tab
        LinearLayout sp = new LinearLayout(this);
        sp.setOrientation(LinearLayout.VERTICAL);
        bRefresh = mkButton("Refresh", v -> refresh());
        bSelAll = mkButton("Select all", v -> { boolean all = true; for (Item it : items) all &= it.checked; for (Item it : items) it.checked = !all; scopeAdapter.notifyDataSetChanged(); });
        bDownload = mkButton("Download", v -> download());
        bDelete = mkButton("Delete from scope", v -> confirmDelete());
        bStop = mkButton("Stop", v -> stop());
        bWifi = mkButton("Wi-Fi settings", v -> openWifi());
        sp.addView(row(bRefresh, bSelAll, bDownload));
        sp.addView(row(bDelete, bStop, bWifi));
        ListView sl = new ListView(this);
        scopeAdapter = new ScopeAdapter();
        sl.setAdapter(scopeAdapter);
        sl.setOnItemClickListener((pp, v, pos, id) -> { haptic(v); items.get(pos).checked ^= true; scopeAdapter.notifyDataSetChanged(); });
        sl.setOnItemLongClickListener((pp, v, pos, id) -> { Item it = items.get(pos); if (it.orig != null) play(it.orig.uri); return true; });
        sp.addView(sl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panes[0] = sp;

        // ---- Convert tab
        LinearLayout cp = new LinearLayout(this);
        cp.setOrientation(LinearLayout.VERTICAL);
        cRefresh = mkButton("Refresh", v -> refresh());
        cSelAll = mkButton("Select all", v -> { boolean all = true; for (PhoneFile f : phone) all &= f.checked; for (PhoneFile f : phone) f.checked = !all; phoneAdapter.notifyDataSetChanged(); });
        cConvert = mkButton("Convert…", v -> convertSelected());
        cOther = mkButton("Browse phone…", v -> pickLocal());
        cPlay = mkButton("Play", v -> { for (PhoneFile f : phone) if (f.checked) { play(f.uri); return; } setStatus("Select a video to play."); });
        cStop = mkButton("Stop", v -> stop());
        cp.addView(row(cRefresh, cSelAll, cConvert));
        cp.addView(row(cOther, cPlay, cStop));
        ListView pl = new ListView(this);
        phoneAdapter = new PhoneAdapter();
        pl.setAdapter(phoneAdapter);
        pl.setOnItemClickListener((pp, v, pos, id) -> { haptic(v); phone.get(pos).checked ^= true; phoneAdapter.notifyDataSetChanged(); });
        pl.setOnItemLongClickListener((pp, v, pos, id) -> { play(phone.get(pos).uri); return true; });
        cp.addView(pl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        panes[1] = cp;

        // ---- Controls tab (the scope's own web page)
        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, Bitmap icon) {
                if (url != null && url.contains(SCOPE_IP)) { webErr = false; showStatus(); }
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (url != null && url.contains(SCOPE_IP) && !webErr) { webOk = true; webRetries = 0; showStatus(); }
            }
            @Override public void onReceivedError(WebView v, android.webkit.WebResourceRequest req, android.webkit.WebResourceError err) {
                if (!req.isForMainFrame()) return;
                webOk = false;
                webErr = true;
                v.loadUrl("about:blank");
                showStatus();
                // The phone often drops the first try while it switches Wi-Fi. Retry a couple of times.
                if (scopeUp && webRetries < 2) { webRetries++; ui.postDelayed(() -> { if (scopeUp && !webOk) loadControls(); }, 1500); }
            }
        });
        FrameLayout ctl = new FrameLayout(this);
        ctl.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ctl.addView(buildLive(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panes[2] = ctl;

        panes[3] = buildSettings();

        for (View v : panes)
            body.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        showTab(prefs.getInt("tab", 0));
        updateConn();
        updateButtons();
        askPermission();
        bindWifi();
        refresh();
    }

    View buildSettings() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(P.bg);
        LinearLayout s = new LinearLayout(this);
        s.setOrientation(LinearLayout.VERTICAL);
        sv.addView(s);

        s.addView(label("Folders", 16, true));
        s.addView(label("Originals (downloads from the scope)", 13, false));
        tvOrig = pathView(origDir());
        s.addView(tvOrig);
        Button po = mkButton("Choose folder…", v -> pickFolder(REQ_TREE_ORIG));
        s.addView(label("Converted videos", 13, false));
        tvConv = pathView(convDir());
        Button pc = mkButton("Choose folder…", v -> pickFolder(REQ_TREE_CONV));
        Button reset = mkButton("Reset both to defaults", v -> {
            prefs.edit().putString("origDir", DEF_ORIG).putString("convDir", DEF_CONV).apply();
            tvOrig.setText(DEF_ORIG); tvConv.setText(DEF_CONV);
            setStatus(3, "Folders reset.");
            refresh();
        });
        s.addView(row(po), s.getChildCount() - 1);
        s.addView(tvConv);
        s.addView(row(pc));
        s.addView(label("Pick or create a folder inside Movies, DCIM, Pictures or Download. The gallery shows each folder as its own album.", 12, false));
        s.addView(row(reset));
        lockWhenBusy.add(po); lockWhenBusy.add(pc); lockWhenBusy.add(reset);

        s.addView(label("Auto delete", 16, true));
        s.addView(toggle("After a download is safely on the phone, delete that file from the scope's SD card", "delAfter", false));

        s.addView(label("Feel", 16, true));
        s.addView(toggle("Animations (tab slides, button press, pulsing buttons)", "anim", true));
        s.addView(toggle("Vibrate lightly on taps", "haptic", true));

        s.addView(label("App icon", 16, true));
        s.addView(label("Changes the icon on your home screen. It can take a few seconds to show, and the app may close once.", 12, false));
        final ImageView[] icons = new ImageView[ICONS];
        int curIcon = Math.max(0, Math.min(ICONS - 1, prefs.getInt("icon", 0)));
        // Icon 4 was retired from the picker. Its launcher alias stays so nobody is left without an icon.
        java.util.ArrayList<Integer> show = new java.util.ArrayList<>();
        for (int i = 0; i < ICONS; i++) if (i != 4) show.add(i);
        for (int i = 0; i < show.size(); i += 5) {
            LinearLayout r = new LinearLayout(this);
            for (int j = i; j < i + 5; j++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                if (j >= show.size()) { r.addView(new View(this), lp); continue; }
                final int n = show.get(j);
                ImageView iv = new ImageView(this);
                iv.setImageResource(getResources().getIdentifier(n == 0 ? "ic_launcher" : "ic_" + n, "mipmap", getPackageName()));
                iv.setAdjustViewBounds(true);
                iv.setPadding(dp(5), dp(5), dp(5), dp(5));
                iv.setContentDescription("App icon " + (j + 1));
                iconFrame(iv, n == curIcon);
                press(iv);
                iv.setOnClickListener(v -> {
                    haptic(v);
                    setAppIcon(n);
                    for (int k = 0; k < ICONS; k++) if (icons[k] != null) iconFrame(icons[k], k == n);
                });
                icons[n] = iv;
                r.addView(iv, lp);
            }
            s.addView(r);
        }

        s.addView(label("Look", 16, true));
        int cur = prefs.getInt("theme", 0);
        for (int i = 0; i < PALS.length; i += 3) {
            LinearLayout r = new LinearLayout(this);
            for (int j = i; j < i + 3; j++) {
                final int n = j;
                Pal q = PALS[j];
                Button sw = new Button(this);
                sw.setText((j == cur ? "✓ " : "") + q.name);
                sw.setAllCaps(false);
                sw.setTextSize(12);
                sw.setMaxLines(1);
                sw.setPadding(dp(2), 0, dp(2), 0);
                sw.setMinHeight(0); sw.setMinimumHeight(0); sw.setMinWidth(0); sw.setMinimumWidth(0);
                sw.setStateListAnimator(null);
                sw.setTextColor(q.onAccent);
                GradientDrawable inner = shape(q, q.accent, false);
                inner.setStroke(dp(5), q.bg);
                sw.setBackground(inner);
                press(sw);
                sw.setOnClickListener(v -> {
                    haptic(v);
                    if (busy) { setStatus(3, "Wait for the current job to finish, then change the look."); return; }
                    prefs.edit().putInt("theme", n).apply();
                    recreate();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                r.addView(sw, lp);
            }
            s.addView(r);
        }
        s.addView(label("Unofficial Thor 5 App, compatible with ATN. Version 1.21. Not affiliated with or endorsed by ATN.", 12, false));
        return sv;
    }

    static final int ICONS = 21;

    void iconFrame(ImageView iv, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(Color.TRANSPARENT);
        g.setStroke(dp(3), on ? P.accent : Color.TRANSPARENT);
        iv.setBackground(g);
    }

    /** Each icon is a launcher alias in the manifest. Turn the chosen one on and the rest off. */
    void setAppIcon(int n) {
        try {
            PackageManager pm = getPackageManager();
            String pkg = getPackageName();
            pm.setComponentEnabledSetting(new android.content.ComponentName(pkg, pkg + ".Icon" + n),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            for (int i = 0; i < ICONS; i++)
                if (i != n) pm.setComponentEnabledSetting(new android.content.ComponentName(pkg, pkg + ".Icon" + i),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            prefs.edit().putInt("icon", n).apply();
            setStatus(3, "App icon changed. The home screen can take a few seconds to update.");
        } catch (Exception e) { setStatus(3, "Could not change the icon: " + e.getMessage()); }
    }

    Switch toggle(String text, String key, boolean def) {
        Switch sw = new Switch(this);
        sw.setText(text);
        sw.setTextColor(P.text);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((c, on) -> { prefs.edit().putBoolean(key, on).apply(); haptic(c); showStatus(); });
        sw.setPadding(dp(3), dp(8), dp(3), dp(8));
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(st, new int[]{P.accent, P.sub}));
        sw.setTrackTintList(new ColorStateList(st, new int[]{(P.accent & 0x00FFFFFF) | 0x80000000, (P.sub & 0x00FFFFFF) | 0x66000000}));
        return sw;
    }

    TextView pathView(String v) {
        TextView t = new TextView(this);
        t.setText(v);
        t.setTextColor(P.text);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(3), dp(2), dp(3), dp(4));
        return t;
    }

    void pickFolder(int req) {
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), req); }
        catch (Exception e) { setStatus(3, "This phone has no folder picker."); }
    }

    /** Turns the picker's answer into a path like Movies/Thor5, or explains why it can't be used. */
    void folderPicked(int req, Uri tree) {
        String id = android.provider.DocumentsContract.getTreeDocumentId(tree);
        int c = id.indexOf(':');
        String vol = c < 0 ? "" : id.substring(0, c), path = cleanDir(c < 0 ? id : id.substring(c + 1));
        if (!vol.equals("primary")) { setStatus(3, "Pick a folder on the phone's own storage, not an SD card or cloud drive."); return; }
        if (path == null) { setStatus(3, "Pick a folder inside Movies, DCIM, Pictures or Download."); return; }
        boolean orig = req == REQ_TREE_ORIG;
        if (path.equalsIgnoreCase(orig ? convDir() : origDir())) { setStatus(3, "Originals and converted need different folders."); return; }
        prefs.edit().putString(orig ? "origDir" : "convDir", path).apply();
        (orig ? tvOrig : tvConv).setText(path);
        setStatus(3, (orig ? "Originals" : "Converted videos") + " will go to " + path + ".");
        refresh();
    }

    EditText edit(String v) {
        EditText e = new EditText(this);
        e.setText(v);
        e.setSingleLine(true);
        e.setTextColor(P.text);
        e.setTextSize(15);
        e.setBackgroundTintList(ColorStateList.valueOf(P.accent));
        return e;
    }

    static String cleanDir(String d) {
        d = d.trim().replace('\\', '/').replaceAll("/+", "/").replaceAll("^/|/$", "");
        if (d.contains("..")) return null;
        for (String root : new String[]{"Movies", "DCIM", "Pictures", "Download"})
            if (d.equalsIgnoreCase(root) || d.toLowerCase(Locale.US).startsWith(root.toLowerCase(Locale.US) + "/"))
                return root + d.substring(root.length());
        return null;
    }

    String origDir() { return prefs.getString("origDir", DEF_ORIG); }
    String convDir() { return prefs.getString("convDir", DEF_CONV); }

    void loadControls() {
        webErr = false;
        web.loadUrl("http://" + SCOPE_IP + "/");
        showStatus();
    }

    void showTab(int n) {
        boolean again = tab == n;
        int from = tab;
        if (n != 2 && liveOn) setLive(false);
        tab = n;
        prefs.edit().putInt("tab", n).apply();
        for (int i = 0; i < 4; i++) {
            panes[i].animate().cancel();
            panes[i].setAlpha(1f); panes[i].setTranslationX(0f);
            panes[i].setVisibility(i == n ? View.VISIBLE : View.GONE);
            paint(tabs[i], i == n);
        }
        if (!again && anim() && panes[n].isLaidOut()) {
            panes[n].setAlpha(0f);
            panes[n].setTranslationX(dp(n > from ? 28 : -28));
            panes[n].animate().alpha(1f).translationX(0f).setDuration(190)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        // On its own tab, the Controls button doubles as a refresh button and says so.
        if (n == 2) {
            android.text.SpannableString t = new android.text.SpannableString("Controls\n(refresh)");
            t.setSpan(new android.text.style.RelativeSizeSpan(0.72f), 9, t.length(), 0);
            tabs[2].setMaxLines(2);
            tabs[2].setLineSpacing(0, 0.85f);
            tabs[2].setText(t);
        } else {
            tabs[2].setMaxLines(1);
            tabs[2].setText("Controls");
        }
        showStatus();
        // Load the scope's page when it isn't loaded yet, or reload it when Controls is tapped again.
        if (n == 2 && scopeUp && (again || !webOk)) { webRetries = 0; loadControls(); }
    }

    @Override
    public void onBackPressed() {
        if (full) { setFull(false); return; }
        if (tab == 2 && liveOn) { setLive(false); return; }
        if (tab == 2 && web.canGoBack()) { web.goBack(); return; }
        if (tab != 0) { showTab(0); return; }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- live view

    View buildLive() {
        liveBox = new FrameLayout(this);
        liveBox.setBackgroundColor(Color.BLACK);
        liveBox.setVisibility(View.GONE);
        liveTex = new android.view.TextureView(this);
        liveBox.addView(liveTex, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        liveTex.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int w, int h) { if (liveOn) startStream(); }
            @Override public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int w, int h) {}
            @Override public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) { stopStream(); return true; }
            @Override public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) {}
        });
        liveBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) v.post(this::fitLive); });
        liveMsg = new TextView(this);
        liveMsg.setTextColor(Color.WHITE);
        liveMsg.setTextSize(14);
        liveMsg.setGravity(Gravity.CENTER);
        liveMsg.setPadding(dp(24), dp(24), dp(24), dp(24));
        liveBox.addView(liveMsg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        liveBox.setOnClickListener(v -> { if (liveOn && live == null) startStream(); });

        bFull = mkButton("Full screen", v -> setFull(!full));
        bCast = mkButton("Smart View", v -> cast());
        LinearLayout bar = new LinearLayout(this);
        for (Button b : new Button[]{bCast, bFull}) {
            b.setPadding(dp(12), 0, dp(12), 0);
            b.setAlpha(0.88f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
            lp.setMargins(dp(4), dp(6), dp(4), 0);
            bar.addView(b, lp);
        }
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        blp.rightMargin = dp(4);
        liveBox.addView(bar, blp);
        return liveBox;
    }

    /** Keep the picture's shape: as large as fits, centred, black bars around it. */
    void fitLive() {
        int bw = liveBox.getWidth(), bh = liveBox.getHeight();
        if (bw == 0 || bh == 0) return;
        int w = bw, h = (int) ((long) bw * liveH / liveW);
        if (h > bh) { h = bh; w = (int) ((long) bh * liveW / liveH); }
        ViewGroup.LayoutParams lp = liveTex.getLayoutParams();
        if (lp.width != w || lp.height != h) { lp.width = w; lp.height = h; liveTex.setLayoutParams(lp); }
    }

    void setLive(boolean on) {
        if (on && busy) { android.widget.Toast.makeText(this, "Wait for the current job to finish, then start the live stream.", android.widget.Toast.LENGTH_LONG).show(); return; }
        liveOn = on;
        bLive.setText(on ? "Back to controls" : "Live stream");
        paint(bLive, on);
        liveBox.setVisibility(on ? View.VISIBLE : View.GONE);
        web.setVisibility(on ? View.GONE : View.VISIBLE);
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            liveMsg.setVisibility(View.VISIBLE);
            liveMsg.setText(scopeUp ? "Connecting to the scope's live view…" : "Connect to scope's AP Wi-Fi, then the live view starts.");
            liveBox.post(this::fitLive);
            if (scopeUp) startStream();
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (full) setFull(false);
            stopStream();
        }
    }

    void startStream() {
        if (!liveOn || live != null || !liveTex.isAvailable()) return;
        if (liveSurface != null) liveSurface.release();
        liveSurface = new android.view.Surface(liveTex.getSurfaceTexture());
        final LiveStream[] me = new LiveStream[1];
        me[0] = live = new LiveStream(liveSurface, new LiveStream.Listener() {
            @Override public void onState(String text, boolean playing) {
                ui.post(() -> {
                    if (live != me[0]) return;
                    if (!playing && text.startsWith("Live view stopped")) {
                        live = null;
                        liveMsg.setText(text + "\n\nTap here to try again.");
                        liveMsg.setVisibility(View.VISIBLE);
                    } else {
                        liveMsg.setText(text);
                        liveMsg.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
                    }
                });
            }
            @Override public void onSize(int w, int h) {
                ui.post(() -> { if (live == me[0] && w > 0 && h > 0) { liveW = w; liveH = h; fitLive(); } });
            }
        });
        live.start();
    }

    void stopStream() {
        if (live != null) { live.stop(); live = null; }
    }

    /** Full screen turns the phone sideways and hides everything except the picture and its two buttons. */
    void setFull(boolean on) {
        full = on;
        for (View v : chrome) v.setVisibility(on ? View.GONE : View.VISIBLE);
        if (on) bar.setVisibility(View.GONE);
        bFull.setText(on ? "Exit full screen" : "Full screen");
        setRequestedOrientation(on ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        boolean light = Color.luminance(P.bg) > 0.5f;
        getWindow().getDecorView().setSystemUiVisibility(on
                ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                : light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
        rootView.requestApplyInsets();
        if (!on) showStatus();
    }

    /** Opens the phone's screen mirroring picker (Smart View on Samsung). The app can't start mirroring by itself. */
    void cast() {
        Intent[] tries = {
                getPackageManager().getLaunchIntentForPackage("com.samsung.android.smartmirroring"),
                new Intent("com.samsung.wfd.LAUNCH_WFD_PICKER_DLG"),
                new Intent("android.settings.CAST_SETTINGS"),
                new Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
        };
        for (Intent i : tries) {
            if (i == null) continue;
            try { startActivity(i); return; } catch (Exception ignored) {}
        }
        android.widget.Toast.makeText(this, "Swipe down from the top of the screen and tap Smart View (or Cast).", android.widget.Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (liveOn && scopeUp) startStream();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (live != null) { stopStream(); if (liveMsg != null) { liveMsg.setText("Live view paused.\n\nTap here to start it again."); liveMsg.setVisibility(View.VISIBLE); } }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopStream();
        cancel = true;
        pulse(chip, false, 0); pulse(tabs[2], false, 0);
        try { if (netCb != null) cm.unregisterNetworkCallback(netCb); } catch (Exception ignored) {}
        try { cm.bindProcessToNetwork(null); } catch (Exception ignored) {}
        exec.shutdownNow();
    }

    void openWifi() {
        try { startActivity(new Intent(Settings.Panel.ACTION_WIFI)); }
        catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    void stop() { cancel = true; setStatus("Stopping after the current step…"); }

    /** Each tab keeps its own message. A running job writes to the tab it was started from. */
    void setStatus(String s) { final int t = busy ? jobTab : tab; setStatus(t, s); }
    void setStatus(int t, String s) { ui.post(() -> { tabStatus[t] = s; showStatus(); }); }
    void showStatus() {
        String s = tabStatus[tab];
        if (tab == 2) s = !scopeUp ? "Connect to scope's AP Wi-Fi." : webErr ? "Couldn't load the scope's page. Tap Controls to try again." : "";
        // One line that shrinks to fit the width; only multi-line reports are allowed to wrap.
        boolean multi = s.contains("\n");
        ViewGroup.LayoutParams lp = status.getLayoutParams();
        if (multi) {
            status.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            status.setTextSize(13);
            status.setMaxLines(8);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        } else {
            status.setMaxLines(1);
            lp.height = dp(22);
            status.setAutoSizeTextTypeUniformWithConfiguration(7, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        status.setLayoutParams(lp);
        status.setText(s);
        status.setVisibility(s.isEmpty() ? (tab == 2 ? View.INVISIBLE : View.GONE) : View.VISIBLE);
        bLive.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        if (busy && tab != jobTab) bar.setVisibility(View.GONE);
        pulse(chip, !scopeUp, 20);
        pulse(tabs[2], tab == 2 && scopeUp && !webOk, P.radius);
    }

    void setProgress(long done, long total) {
        ui.post(() -> {
            if (total <= 0 || tab != jobTab) { bar.setVisibility(View.GONE); return; }
            bar.setVisibility(View.VISIBLE);
            bar.setProgress((int) Math.max(0, Math.min(1000, done * 1000 / total)));
        });
    }

    void setBusy(boolean b) {
        if (b && !busy) jobTab = tab;
        busy = b;
        ui.post(() -> {
            if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); bar.setVisibility(View.GONE); }
            updateButtons();
        });
    }

    void updateButtons() {
        en(bRefresh, !busy); en(cRefresh, !busy);
        en(bSelAll, !items.isEmpty()); en(cSelAll, !phone.isEmpty());
        en(bDownload, !busy && scopeUp && !items.isEmpty());
        en(bDelete, !busy && scopeUp && !items.isEmpty());
        en(bStop, busy); en(cStop, busy);
        en(cConvert, !busy && !phone.isEmpty());
        en(cOther, !busy);
        en(cPlay, !phone.isEmpty());
        for (View v : lockWhenBusy) en(v, !busy);
    }

    void updateConn() {
        ui.post(() -> {
            chip.setText(scopeUp ? "● Connected" : "● Not connected, tap");
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(20));
            g.setColor(scopeUp ? 0xFF1E8E3E : 0xFFC62828);
            chip.setBackground(g);
            if (!scopeUp && !busy) tabStatus[0] = "Connect to scope's AP Wi-Fi.";
            if (!scopeUp) webOk = false;
            if (scopeUp && liveOn && live == null) startStream();
            showStatus();
            updateButtons();
        });
    }

    static String mb(long b) { return String.format(Locale.US, "%.1f MB", b / 1048576.0); }

    View rowView(View cv, boolean checked, Bitmap thumb, String head, String sub) {
        LinearLayout row;
        if (cv == null) {
            row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(5), 0, dp(5));
            CheckBox cb = new CheckBox(this);
            cb.setFocusable(false); cb.setClickable(false);
            cb.setButtonTintList(ColorStateList.valueOf(P.accent));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable tb = new GradientDrawable();
            tb.setColor(P.card);
            tb.setCornerRadius(dp(Math.min(P.radius, 10)));
            iv.setBackground(tb);
            iv.setClipToOutline(true);
            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            txt.setPadding(dp(10), 0, 0, 0);
            TextView h = new TextView(this);
            h.setTextColor(P.text); h.setTextSize(15); h.setTypeface(Typeface.DEFAULT_BOLD);
            TextView s = new TextView(this);
            s.setTextColor(P.sub); s.setTextSize(12);
            txt.addView(h); txt.addView(s);
            row.addView(cb);
            row.addView(iv, new LinearLayout.LayoutParams(dp(104), dp(78)));
            row.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else row = (LinearLayout) cv;
        ((CheckBox) row.getChildAt(0)).setChecked(checked);
        ImageView iv = (ImageView) row.getChildAt(1);
        if (thumb != null) iv.setImageBitmap(thumb); else iv.setImageDrawable(null);
        LinearLayout txt = (LinearLayout) row.getChildAt(2);
        ((TextView) txt.getChildAt(0)).setText(head);
        ((TextView) txt.getChildAt(1)).setText(sub);
        return row;
    }

    class ScopeAdapter extends BaseAdapter {
        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View cv, ViewGroup parent) {
            Item it = items.get(i);
            String date = it.timestamp > 0 ? DateFormat.format("yyyy-MM-dd HH:mm", new Date(it.timestamp * 1000L)).toString() : "";
            String sub = mb(it.size) + "   " + date
                    + "\nOriginal: " + (it.orig != null ? it.orig.path() : "not downloaded")
                    + (it.convPath != null ? "\nConverted: " + it.convPath : "")
                    + (it.state.isEmpty() ? "" : "\n" + it.state);
            return rowView(cv, it.checked, it.thumb, it.name, sub);
        }
    }

    class PhoneAdapter extends BaseAdapter {
        public int getCount() { return phone.size(); }
        public Object getItem(int i) { return phone.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View cv, ViewGroup parent) {
            PhoneFile f = phone.get(i);
            String sub = (f.converted ? "CONVERTED" : "ORIGINAL") + "   " + mb(f.size) + "\n" + f.path()
                    + (f.state.isEmpty() ? "" : "\n" + f.state);
            return rowView(cv, f.checked, f.thumb, f.name, sub);
        }
    }

    /** Open in the phone's own gallery player when there is one, otherwise let Android offer apps. */
    void play(Uri u) {
        // An exact type matters: players that list video/mp4 do not match a "video/*" request.
        String[] pkgs = {"com.sec.android.gallery3d", "com.samsung.android.video", "com.google.android.apps.photos", null};
        for (String pkg : pkgs) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(u, "video/mp4");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (pkg != null) i.setPackage(pkg);
                startActivity(i);
                return;
            } catch (Exception e) { /* try the next one */ }
        }
        setStatus("No app could open that video.");
    }

    // ---------------------------------------------------------------- permissions + Wi-Fi

    void askPermission() {
        String[] want = Build.VERSION.SDK_INT >= 33
                ? new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES}
                : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
        if (checkSelfPermission(want[0]) != PackageManager.PERMISSION_GRANTED) requestPermissions(want, REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_PERM) refresh();
    }

    /** The scope's Wi-Fi has no internet, so Android would route over mobile data. Pin the app to Wi-Fi. */
    void bindWifi() {
        cm = getSystemService(ConnectivityManager.class);
        NetworkRequest req = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        netCb = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network n) {
                wifi = n;
                cm.bindProcessToNetwork(n);
            }
            @Override public void onLinkPropertiesChanged(Network n, LinkProperties lp) {
                boolean up = false;
                for (LinkAddress a : lp.getLinkAddresses())
                    if (a.getAddress().getHostAddress().startsWith("192.168.42.")) up = true;
                boolean was = scopeUp;
                wifi = n;
                scopeUp = up;
                updateConn();
                if (up && !was) ui.post(() -> { if (!busy) refresh(); if (tab == 2 && !webOk) { webRetries = 0; loadControls(); } });
            }
            @Override public void onLost(Network n) {
                if (n.equals(wifi)) {
                    wifi = null;
                    scopeUp = false;
                    cm.bindProcessToNetwork(null);
                    updateConn();
                }
            }
        };
        cm.requestNetwork(req, netCb);
    }

    // ---------------------------------------------------------------- scope protocol

    /** One request per connection: 32 bytes 0x00..0x1F, 4-byte BE length, UTF-8 JSON. Same framing back. */
    JSONObject galleryRequest(JSONObject req) throws Exception {
        Network n = wifi;
        try (Socket s = (n != null ? n.getSocketFactory().createSocket() : new Socket())) {
            s.connect(new InetSocketAddress(SCOPE_IP, GALLERY_PORT), 6000);
            s.setSoTimeout(15000);
            byte[] body = req.toString().getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            for (int i = 0; i < 32; i++) bo.write(i);
            int len = body.length;
            bo.write(len >>> 24); bo.write(len >>> 16); bo.write(len >>> 8); bo.write(len);
            bo.write(body);
            OutputStream os = s.getOutputStream();
            os.write(bo.toByteArray());
            os.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            byte[] head = new byte[32];
            in.readFully(head);
            int rl = in.readInt();
            if (rl <= 0 || rl > 16 * 1024 * 1024) throw new IOException("Bad reply length " + rl);
            byte[] resp = new byte[rl];
            in.readFully(resp);
            return new JSONObject(new String(resp, StandardCharsets.UTF_8));
        }
    }

    /** Other firmware may return paths without the http://host part. */
    static String absUrl(String p) {
        if (p == null || p.isEmpty()) return null;
        if (p.startsWith("http://") || p.startsWith("https://")) return p;
        return "http://" + SCOPE_IP + (p.startsWith("/") ? "" : "/") + p;
    }

    HttpURLConnection open(String url, long from) throws IOException {
        URL u = new URL(url);
        Network n = wifi;
        HttpURLConnection c = (HttpURLConnection) (n != null ? n.openConnection(u) : u.openConnection());
        c.setConnectTimeout(8000);
        c.setReadTimeout(30000);
        if (from > 0) c.setRequestProperty("Range", "bytes=" + from + "-");
        return c;
    }

    // ---------------------------------------------------------------- refresh (phone + scope)

    List<PhoneFile> scan(String rel, boolean converted, Set<String> seen) {
        List<PhoneFile> out = new ArrayList<>();
        String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH};
        Uri col = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        try (Cursor c = getContentResolver().query(col, cols, MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                new String[]{rel + "/"}, MediaStore.MediaColumns.DISPLAY_NAME)) {
            while (c != null && c.moveToNext()) {
                PhoneFile f = new PhoneFile();
                f.uri = ContentUris.withAppendedId(col, c.getLong(0));
                f.name = c.getString(1);
                f.size = c.getLong(2);
                f.rel = c.getString(3);
                f.converted = converted;
                if (f.name != null && seen.add(f.uri.toString())) out.add(f);
            }
        } catch (Exception ignored) {}
        return out;
    }

    static String base(String name) {
        String b = name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "").replaceAll(" \\(\\d+\\)$", "");
        int i = b.indexOf("_h264");
        if (i < 0) i = b.indexOf("_hevc");
        if (i > 0) b = b.substring(0, i);
        return b.toUpperCase(Locale.US);
    }

    List<PhoneFile> scanPhone() {
        Set<String> seen = new HashSet<>();
        List<PhoneFile> all = new ArrayList<>(scan(convDir(), true, seen));
        all.addAll(scan(origDir(), false, seen));
        for (String d : LEGACY_ORIG) all.addAll(scan(d, false, seen));
        return all;
    }

    void link(List<Item> scope, List<PhoneFile> ph) {
        for (Item it : scope) {
            it.orig = null; it.convPath = null;
            String b = base(it.name);
            for (PhoneFile f : ph) {
                if (!base(f.name).equals(b)) continue;
                if (f.converted) { if (it.convPath == null) it.convPath = f.path(); }
                else if (f.size == it.size && it.orig == null) it.orig = f;
            }
        }
    }

    void refresh() {
        if (busy) return;
        setBusy(true);
        cancel = false;
        final Set<String> selScope = new HashSet<>(), selPhone = new HashSet<>();
        for (Item it : items) if (it.checked) selScope.add(it.name);
        for (PhoneFile f : phone) if (f.checked) selPhone.add(f.uri.toString());
        exec.execute(() -> {
            try {
                List<PhoneFile> ph = scanPhone();
                for (PhoneFile f : ph) f.checked = selPhone.contains(f.uri.toString());
                List<Item> got = new ArrayList<>();
                String msg;
                setStatus(1, ph.size() + " videos on the phone. Select some, then Convert.");
                if (scopeUp) {
                    try {
                        setStatus(0, "Asking the scope for its recordings…");
                        JSONObject req = new JSONObject();
                        req.put("skip", 0);
                        req.put("count", 1000);
                        req.put("action", "GALLERY_GET_LIST");
                        JSONArray arr = galleryRequest(req).optJSONArray("items");
                        long total = 0;
                        if (arr != null) for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.getJSONObject(i);
                            Item it = new Item();
                            it.name = o.optString("name");
                            it.path = absUrl(o.optString("path"));
                            it.thumbPath = absUrl(o.optString("pathThumb", null));
                            if (it.name.isEmpty() && it.path != null) it.name = it.path.substring(it.path.lastIndexOf('/') + 1);
                            it.size = o.optLong("size");
                            it.timestamp = o.optLong("timestamp");
                            it.type = o.optString("type", "VIDEO");
                            it.checked = selScope.contains(it.name);
                            total += it.size;
                            got.add(it);
                        }
                        msg = got.size() + " files on the scope (" + mb(total) + "). Select some, then Download.";
                    } catch (Exception e) {
                        msg = "Couldn't reach the scope: " + e.getMessage();
                    }
                } else {
                    msg = "Connect to scope's AP Wi-Fi.";
                }
                link(got, ph);
                ui.post(() -> {
                    items.clear(); items.addAll(got);
                    phone.clear(); phone.addAll(ph);
                    scopeAdapter.notifyDataSetChanged();
                    phoneAdapter.notifyDataSetChanged();
                    updateButtons();
                });
                setStatus(0, msg);
                for (PhoneFile f : ph) {
                    if (cancel) break;
                    try { f.thumb = getContentResolver().loadThumbnail(f.uri, new Size(208, 156), null); } catch (Exception ignored) {}
                    ui.post(() -> phoneAdapter.notifyDataSetChanged());
                }
                for (Item it : got) {
                    if (cancel || !scopeUp) break;
                    if (it.thumbPath == null || it.thumbPath.isEmpty()) continue;
                    try {
                        HttpURLConnection c = open(it.thumbPath, 0);
                        try (InputStream in = c.getInputStream()) {
                            BitmapFactory.Options op = new BitmapFactory.Options();
                            op.inSampleSize = 2;
                            it.thumb = BitmapFactory.decodeStream(in, null, op);
                        } finally { c.disconnect(); }
                        ui.post(() -> scopeAdapter.notifyDataSetChanged());
                    } catch (Exception ignored) {}
                }
            } finally {
                setBusy(false);
            }
        });
    }

    /** Re-reads the phone folders after a job, without talking to the scope. */
    void rescanPhone() {
        List<PhoneFile> ph = scanPhone();
        List<Item> cur = new ArrayList<>(items);
        link(cur, ph);
        for (PhoneFile f : ph) {
            try { f.thumb = getContentResolver().loadThumbnail(f.uri, new Size(208, 156), null); } catch (Exception ignored) {}
        }
        ui.post(() -> {
            phone.clear(); phone.addAll(ph);
            scopeAdapter.notifyDataSetChanged();
            phoneAdapter.notifyDataSetChanged();
            updateButtons();
        });
    }

    void state(Item it, String s) { it.state = s; ui.post(() -> scopeAdapter.notifyDataSetChanged()); }
    void state(PhoneFile f, String s) { f.state = s; ui.post(() -> phoneAdapter.notifyDataSetChanged()); }

    // ---------------------------------------------------------------- download

    void download() {
        if (busy) return;
        List<Item> todo = new ArrayList<>();
        for (Item it : items) if (it.checked) todo.add(it);
        if (todo.isEmpty()) { setStatus("Tap videos to select them (or Select all), then Download."); return; }
        final boolean delAfter = prefs.getBoolean("delAfter", false);
        final String dir = origDir();
        setBusy(true);
        cancel = false;
        exec.execute(() -> {
            int ok = 0, fail = 0, skipped = 0, deleted = 0;
            for (int i = 0; i < todo.size() && !cancel; i++) {
                Item it = todo.get(i);
                String pre = "(" + (i + 1) + "/" + todo.size() + ") ";
                File tmp = new File(getExternalCacheDir() != null ? getExternalCacheDir() : getCacheDir(), it.name + ".part");
                try {
                    if (it.orig != null) { skipped++; state(it, "already on phone"); }
                    else {
                        state(it, "downloading…");
                        fetch(it, tmp, pre);
                        if (cancel) { state(it, "stopped (will resume next time)"); break; }
                        boolean video = isVideo(it.name, it.type);
                        String rel = video ? dir : "Pictures/Thor5";
                        Uri u = insert(it.name, mimeFor(it.name), rel, video);
                        copyTo(tmp, u, pre, it.name);
                        publish(u);
                        tmp.delete();
                        state(it, "✓ saved to " + rel);
                        ok++;
                    }
                    if (delAfter && !cancel) {
                        try { deleteOnScope(it); state(it, it.state + ", deleted from scope"); deleted++; }
                        catch (Exception e) { state(it, it.state + ", scope delete failed: " + e.getMessage()); }
                    }
                } catch (Exception e) {
                    fail++;
                    state(it, "failed: " + e.getMessage());
                }
            }
            rescanPhone();
            setStatus((cancel ? "Stopped. " : "Done. ") + ok + " downloaded to " + dir
                    + (skipped > 0 ? ", " + skipped + " already on phone" : "")
                    + (fail > 0 ? ", " + fail + " failed" : "")
                    + (delAfter ? ", " + deleted + " deleted from scope" : "")
                    + ".");
            setBusy(false);
            if (deleted > 0) ui.post(this::refresh);
        });
    }

    static boolean isVideo(String name, String type) {
        String n = name.toUpperCase(Locale.US);
        return n.endsWith(".MP4") || n.endsWith(".MOV") || ("VIDEO".equalsIgnoreCase(type) && !n.endsWith(".JPG"));
    }

    static String mimeFor(String n) {
        n = n.toLowerCase(Locale.US);
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".mov")) return "video/quicktime";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        return "application/octet-stream";
    }

    void fetch(Item it, File tmp, String pre) throws IOException {
        long have = tmp.exists() ? tmp.length() : 0;
        if (it.size > 0 && have == it.size) return;
        if (it.size > 0 && have > it.size) { tmp.delete(); have = 0; }
        HttpURLConnection c = open(it.path, have);
        int code = c.getResponseCode();
        boolean append = have > 0 && code == 206;
        if (!append) have = 0;
        if (code != 200 && code != 206) throw new IOException("HTTP " + code);
        long total = it.size > 0 ? it.size : have + Math.max(0, c.getContentLengthLong());
        long t0 = System.currentTimeMillis(), start = have, lastUi = 0;
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp, append)) {
            byte[] buf = new byte[256 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                have += r;
                long now = System.currentTimeMillis();
                if (now - lastUi > 400) {
                    lastUi = now;
                    double rate = (have - start) / Math.max(0.001, (now - t0) / 1000.0);
                    setStatus(pre + "Downloading " + it.name + "  " + mb(have) + " / " + mb(total)
                            + String.format(Locale.US, "  (%.1f MB/s)", rate / 1048576.0));
                    setProgress(have, total);
                }
                if (cancel) return;
            }
        } finally { c.disconnect(); }
        if (it.size > 0 && have != it.size)
            throw new IOException("incomplete (" + mb(have) + " of " + mb(it.size) + "), tap Download again to resume");
    }

    /** Creates a pending file in the given shared folder (Movies/…, DCIM/…, Pictures/… or Download/…). */
    Uri insert(String name, String mime, String rel, boolean video) throws IOException {
        Uri col;
        if (rel.startsWith("Download")) col = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        else if (video) col = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        else col = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        v.put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis());
        Uri u = getContentResolver().insert(col, v);
        if (u == null) throw new IOException("phone storage refused the file");
        return u;
    }

    /** Makes the file visible and stamps today's date (the scope's clock is unset, so its dates are 2022). */
    void publish(Uri u) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        getContentResolver().update(u, v, null, null);
        ContentValues d = new ContentValues();
        d.put(MediaStore.MediaColumns.DATE_TAKEN, System.currentTimeMillis());
        try { getContentResolver().update(u, d, null, null); } catch (Exception ignored) {}
    }

    void copyTo(File src, Uri dst, String pre, String name) throws IOException {
        long total = src.length(), done = 0, last = 0;
        try (InputStream in = new FileInputStream(src);
             OutputStream out = getContentResolver().openOutputStream(dst, "w")) {
            byte[] buf = new byte[512 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) {
                out.write(buf, 0, r);
                done += r;
                long now = System.currentTimeMillis();
                if (now - last > 400) { last = now; setStatus(pre + "Saving " + name + "  " + mb(done) + " / " + mb(total)); setProgress(done, total); }
            }
        } catch (IOException e) {
            getContentResolver().delete(dst, null, null);
            throw e;
        }
    }

    // ---------------------------------------------------------------- delete on scope

    /**
     * Same request ATN Connect 5 sends from its gallery: {"names":["ATNX0009.MP4"],"action":"GALLERY_DELETE"}.
     * Always exactly one plain file name per request, so it can never mean "everything".
     */
    void deleteOnScope(Item it) throws Exception {
        String n = it.name;
        if (n == null || !n.matches("[A-Za-z0-9_\\-]{1,64}\\.[A-Za-z0-9]{1,5}"))
            throw new IOException("refusing odd file name '" + n + "'");
        JSONObject req = new JSONObject();
        JSONArray names = new JSONArray();
        names.put(n);
        req.put("names", names);
        req.put("action", "GALLERY_DELETE");
        String res = galleryRequest(req).optString("result", "");
        if (!res.isEmpty() && !res.equalsIgnoreCase("OK")) throw new IOException("scope said " + res);
    }

    void confirmDelete() {
        if (busy) return;
        List<Item> sel = new ArrayList<>();
        for (Item it : items) if (it.checked) sel.add(it);
        if (sel.isEmpty()) { setStatus("Select the files to delete from the scope first."); return; }
        StringBuilder sb = new StringBuilder();
        int unsaved = 0;
        for (Item it : sel) {
            boolean saved = it.orig != null || it.convPath != null;
            if (!saved) unsaved++;
            sb.append(it.name).append(saved ? "  (on phone)" : "  ⚠ NOT on phone").append('\n');
        }
        String msg = sb + "\nThis permanently removes them from the scope's SD card. Phone copies are not touched.";
        if (unsaved > 0) msg += "\n\n⚠ " + unsaved + " of these are NOT on your phone and will be gone for good.";
        new AlertDialog.Builder(this)
                .setTitle("Delete " + sel.size() + " file(s) from the scope?")
                .setMessage(msg)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> runDelete(sel))
                .show();
    }

    void runDelete(List<Item> sel) {
        setBusy(true);
        cancel = false;
        exec.execute(() -> {
            int ok = 0, fail = 0;
            for (Item it : sel) {
                if (cancel) break;
                try {
                    setStatus("Deleting " + it.name + " from the scope…");
                    deleteOnScope(it);
                    state(it, "deleted from scope");
                    ok++;
                    Thread.sleep(300);
                } catch (Exception e) {
                    fail++;
                    state(it, "delete failed: " + e.getMessage());
                }
            }
            setStatus(ok + " deleted from scope" + (fail > 0 ? ", " + fail + " failed" : "") + ".");
            setBusy(false);
            ui.post(this::refresh);
        });
    }

    // ---------------------------------------------------------------- convert

    static class Src { Uri uri; String name; long size; PhoneFile file; }

    static final String[] FORMATS = {
            "Rewrap only (recommended first). Same video, untouched, in a clean MP4 file. Takes seconds, no quality loss.",
            "H.264 MP4. Re-encodes the video. Plays on everything; best for texting and social media.",
            "HEVC (H.265) MP4. Re-encodes to about half the size at similar quality. Needs a newer phone or TV to play."};
    static final int[] FPS = {0, 60, 30, 24, 15};
    static final String[] FPS_L = {"Keep original (recommended). Smoothest, no frames dropped.", "60 fps. Very smooth, larger file.", "30 fps. The standard for sharing.", "24 fps. Movie look, a bit smaller.", "15 fps. Smallest file, choppy motion."};
    static final int[] MBPS = {0, 2, 4, 8, 12, 20};
    static final String[] MBPS_L = {"Auto (recommended). Matches the original's quality.", "2 Mbps. Small file for texting; soft detail.", "4 Mbps. Good for social media.", "8 Mbps. Good quality.", "12 Mbps. High quality.", "20 Mbps. Largest file, best detail."};

    void convertSelected() {
        List<Src> srcs = new ArrayList<>();
        for (PhoneFile f : phone) if (f.checked) {
            Src s = new Src(); s.uri = f.uri; s.name = f.name; s.size = f.size; s.file = f;
            srcs.add(s);
        }
        if (srcs.isEmpty()) { setStatus("Tap videos to select them, then Convert."); return; }
        convertDialog(srcs);
    }

    /** A list of options where every line wraps, so nothing is cut off. */
    android.widget.RadioGroup radios(String[] opts, int sel) {
        android.widget.RadioGroup g = new android.widget.RadioGroup(this);
        for (int i = 0; i < opts.length; i++) {
            android.widget.RadioButton r = new android.widget.RadioButton(this);
            r.setId(1000 + i);
            r.setText(opts[i]);
            r.setTextSize(14);
            r.setPadding(dp(4), dp(6), 0, dp(6));
            g.addView(r, new android.widget.RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        g.check(1000 + Math.max(0, Math.min(opts.length - 1, sel)));
        return g;
    }
    static int picked(android.widget.RadioGroup g) { return Math.max(0, g.getCheckedRadioButtonId() - 1000); }
    static void enable(android.widget.RadioGroup g, boolean on) {
        g.setAlpha(on ? 1f : 0.4f);
        for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).setEnabled(on);
    }

    static int autoBitrate(Transcoder.Spec sp, int fmt, int fps) {
        long b = sp.bitrate > 0 ? sp.bitrate : 8000000;
        if (fmt == 2) b = b * 6 / 10;
        if (fps > 0 && sp.fps > fps + 1) b = (long) (b * Math.max(0.6, fps / sp.fps));
        return (int) Math.max(1000000, Math.min(40000000, b));
    }

    void convertDialog(List<Src> srcs) {
        if (busy) return;
        Src first = srcs.get(0);
        Transcoder.Spec sp0;
        try { sp0 = Transcoder.probe(this, first.uri, first.size); }
        catch (Exception e) { setStatus("Can't read " + first.name + ": " + e.getMessage()); return; }
        final Transcoder.Spec sp = sp0;

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(20), dp(8), dp(20), 0);
        TextView from = new TextView(this);
        from.setText("FROM  " + first.name + (srcs.size() > 1 ? "  (+" + (srcs.size() - 1) + " more)" : "") + "\n" + sp.describe());
        v.addView(from);
        TextView l1 = new TextView(this); l1.setText("\nFormat"); l1.setTypeface(Typeface.DEFAULT_BOLD); v.addView(l1);
        android.widget.RadioGroup sf = radios(FORMATS, prefs.getInt("cFmt", 0)); v.addView(sf);
        TextView l2 = new TextView(this); l2.setText("\nFrame rate (re-encode only)"); l2.setTypeface(Typeface.DEFAULT_BOLD); v.addView(l2);
        android.widget.RadioGroup sr = radios(FPS_L, prefs.getInt("cFps", 0)); v.addView(sr);
        TextView l3 = new TextView(this); l3.setText("\nBitrate: quality and file size (re-encode only)"); l3.setTypeface(Typeface.DEFAULT_BOLD); v.addView(l3);
        android.widget.RadioGroup sb = radios(MBPS_L, prefs.getInt("cMbps", 0)); v.addView(sb);
        TextView to = new TextView(this);
        v.addView(to);

        Runnable upd = () -> {
            int fmt = picked(sf);
            boolean re = fmt != 0;
            enable(sr, re); enable(sb, re);
            String t;
            if (!re) {
                t = "Same video and audio, untouched, in a clean MP4 file. Same size (" + mb(sp.size) + "). Takes seconds.";
            } else {
                int fps = FPS[picked(sr)];
                if (fps > 0 && sp.fps > 0 && fps >= sp.fps - 1) fps = 0;
                int mbps = MBPS[picked(sb)];
                int br = mbps > 0 ? mbps * 1000000 : autoBitrate(sp, fmt, fps);
                t = (fmt == 1 ? "H.264" : "HEVC (H.265)") + ", " + (sp.w & ~1) + "x" + (sp.h & ~1) + ", "
                        + (fps > 0 ? fps + " fps" : String.format(Locale.US, "%.4g fps (kept)", sp.fps))
                        + String.format(Locale.US, ", %.1f Mbps", br / 1e6)
                        + (sp.durUs > 0 ? ", about " + mb((long) (br / 8.0 * sp.durUs / 1e6)) : "")
                        + "\nAudio: " + (sp.aMime.isEmpty() ? "none" : Transcoder.Spec.codecName(sp.aMime) + " copied as-is")
                        + "\nRe-encoding takes roughly as long as the video plays. Frame rates above the original are ignored.";
            }
            to.setText("\nTO  " + convDir() + "\n" + t);
        };
        android.widget.RadioGroup.OnCheckedChangeListener l = (g, id) -> upd.run();
        sf.setOnCheckedChangeListener(l); sr.setOnCheckedChangeListener(l); sb.setOnCheckedChangeListener(l);
        upd.run();

        ScrollView sc = new ScrollView(this);
        sc.addView(v);
        new AlertDialog.Builder(this)
                .setTitle("Convert " + srcs.size() + " video" + (srcs.size() > 1 ? "s" : ""))
                .setView(sc)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Convert", (d, w) -> {
                    int fmt = picked(sf), fi = picked(sr), bi = picked(sb);
                    prefs.edit().putInt("cFmt", fmt).putInt("cFps", fi).putInt("cMbps", bi).apply();
                    runConvert(srcs, fmt, FPS[fi], MBPS[bi]);
                })
                .show();
    }

    void runConvert(List<Src> srcs, int fmt, int fpsWanted, int mbps) {
        final String dir = convDir();
        setBusy(true);
        cancel = false;
        exec.execute(() -> {
            int ok = 0, fail = 0;
            List<String> notes = new ArrayList<>();
            for (int i = 0; i < srcs.size() && !cancel; i++) {
                Src s = srcs.get(i);
                String pre = "(" + (i + 1) + "/" + srcs.size() + ") ";
                Uri out = null;
                boolean done = false;
                try {
                    if (s.file != null) state(s.file, "converting…");
                    Transcoder.Spec sp = Transcoder.probe(this, s.uri, s.size);
                    int fps = fpsWanted;
                    if (fps > 0 && sp.fps > 0 && fps >= sp.fps - 1) fps = 0;
                    int br = mbps > 0 ? mbps * 1000000 : autoBitrate(sp, fmt, fps);
                    String b = s.name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "");
                    String outName = fmt == 0 ? b + ".mp4"
                            : b + (fmt == 1 ? "_h264_" : "_hevc_") + (fps > 0 ? fps : Math.round(sp.fps)) + "fps_" + Math.round(br / 1e6) + "M.mp4";
                    out = insert(outName, "video/mp4", dir, true);
                    List<String> dropped = new ArrayList<>();
                    final long[] last = {0};
                    Transcoder.Progress pr = new Transcoder.Progress() {
                        public void on(long pos, long dur) {
                            long now = System.currentTimeMillis();
                            if (now - last[0] < 400 || dur <= 0) return;
                            last[0] = now;
                            setStatus(pre + "Converting " + s.name + "  " + Math.min(100, pos * 100 / dur) + "%");
                            setProgress(pos, dur);
                        }
                        public boolean cancelled() { return cancel; }
                    };
                    try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(out, "rw")) {
                        if (fmt == 0) Transcoder.rewrap(this, s.uri, pfd.getFileDescriptor(), pr, dropped);
                        else Transcoder.transcode(this, s.uri, pfd.getFileDescriptor(), fmt == 1 ? "video/avc" : "video/hevc", fps, br, pr, dropped);
                    }
                    publish(out);
                    done = true;
                    ok++;
                    if (s.file != null) state(s.file, "✓ converted to " + dir + "/" + outName);
                    if (!dropped.isEmpty()) notes.add(s.name + ": left out " + dropped + " (MP4 can't hold it)");
                } catch (Exception e) {
                    fail++;
                    String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    notes.add(s.name + ": " + m);
                    if (s.file != null) state(s.file, "failed: " + m);
                } finally {
                    if (!done && out != null) try { getContentResolver().delete(out, null, null); } catch (Exception ignored) {}
                }
            }
            rescanPhone();
            String msg = (cancel ? "Stopped. " : "Done. ") + ok + " converted into " + dir + (fail > 0 ? ", " + fail + " failed" : "") + ".";
            if (!notes.isEmpty()) msg += "\n" + String.join("\n", notes);
            setStatus(msg);
            setBusy(false);
        });
    }

    void pickLocal() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if ((req == REQ_TREE_ORIG || req == REQ_TREE_CONV) && res == RESULT_OK && data != null && data.getData() != null) {
            folderPicked(req, data.getData());
            return;
        }
        if (req != REQ_PICK || res != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null)
            for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        List<Src> srcs = new ArrayList<>();
        for (Uri u : uris) {
            Src s = new Src();
            s.uri = u;
            s.name = "video_" + System.currentTimeMillis() + ".mp4";
            try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
                if (c != null && c.moveToFirst()) { if (c.getString(0) != null) s.name = c.getString(0); s.size = c.getLong(1); }
            } catch (Exception ignored) {}
            srcs.add(s);
        }
        if (!srcs.isEmpty()) convertDialog(srcs);
    }
}
