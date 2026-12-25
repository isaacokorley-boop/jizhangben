package com.kk.jizhangben;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * 记账本 - 本地多账号记账
 * 数据格式与 Muse 空间 ji-zhang-ben 导出格式完全兼容 (format=ji-zhang-ben-backup, format_version=1)
 * 内部存储就是同一份 JSON 结构，导出/导入与空间互通。
 */
public class MainActivity extends Activity {
    // 蓝灰设计系统（参考股票中心/欧易：蓝灰、首屏大字、红涨绿跌）
    static final int BG = 0xFFEDF1F6, CARD = 0xFFFFFFFF, PRIMARY = 0xFF24507E,
        PRIMARY_D = 0xFF173A5E, PRIMARY_L = 0xFF3E7CB1, CHIP = 0xFFE8F0F8,
        TEXT = 0xFF16232F, MUTED = 0xFF71808F, FAINT = 0xFF9AA9B8,
        RED = 0xFFD93A3A, GREEN = 0xFF15985C, AMBER = 0xFFE08A1E,
        LINE = 0xFFE2E9F1, WHITE70 = 0xB3FFFFFF;
    static final int[] AVATAR_COLORS = {0xFF24507E, 0xFF3E7CB1, 0xFF2E8B7A, 0xFF7A5EA8,
        0xFFC2603E, 0xFF4A6FA5, 0xFF8A6D3B, 0xFF5B7C99};
    JSONObject data; // {accounts:[], phones:[], transactions:[]}
    LinearLayout root, content, navBar;
    TextView fab;
    String tab = "home";
    FrameLayout frame; LinearLayout undoBar; TextView undoText;
    android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    String txQuery = "", txKindFilter = "all";
    boolean txAllMonths = true; int txMonthOffset = 0;
    File storeFile;
    static final int REQ_EXPORT_JSON = 1, REQ_EXPORT_CSV = 2, REQ_IMPORT = 3, REQ_PHOTO = 4;
    JSONObject photoTargetTx; ImageView photoPreview; TextView photoHint; boolean recurringChecked;
    String pendingPhoto; // 新记账时先选的照片文件名，保存后挂到账目上

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        storeFile = new File(getFilesDir(), "jizhangben.json");
        load();
        getWindow().setStatusBarColor(PRIMARY_D);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // 顶栏：深蓝渐变 + 标题/日期
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackground(grad(PRIMARY_D, PRIMARY, 0));
        top.setPadding(dp(20), dp(16), dp(20), dp(16));
        LinearLayout tt = new LinearLayout(this);
        tt.setOrientation(LinearLayout.VERTICAL);
        tt.addView(tv("记账本", 21, Color.WHITE, true));
        SimpleDateFormat df = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);
        df.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        TextView sub = tv(df.format(new Date()), 12, WHITE70, false);
        sub.setPadding(0, dp(2), 0, 0);
        tt.addView(sub);
        top.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = tv("本地账本", 11, Color.WHITE, true);
        badge.setBackground(round(0x33FFFFFF, 20, 0));
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));
        top.addView(badge);
        root.addView(top);
        // 内容 + 悬浮记账按钮
        frame = new FrameLayout(this);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(128));
        sv.setClipToPadding(false);
        sv.addView(content);
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        fab = tv("＋", 28, Color.WHITE, false);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(round(PRIMARY, 30, 0));
        fab.setElevation(dp(6));
        fab.setOnClickListener(v -> dialogTx(null));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(58), dp(58));
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.setMargins(0, 0, dp(18), dp(18));
        frame.addView(fab, flp);
        undoBar = new LinearLayout(this);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setBackground(round(0xFF22303F, 14, 0));
        undoBar.setPadding(dp(16), dp(6), dp(8), dp(6));
        undoBar.setElevation(dp(8));
        undoBar.setVisibility(View.GONE);
        undoText = tv("", 14, Color.WHITE, false);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(-1, -2);
        ulp.gravity = Gravity.BOTTOM;
        ulp.setMargins(dp(16), 0, dp(16), dp(16));
        frame.addView(undoBar, ulp);
        root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
        // 底栏导航
        navBar = new LinearLayout(this);
        navBar.setBackgroundColor(CARD);
        navBar.setPadding(dp(8), dp(6), dp(8), dp(8));
        navBar.setElevation(dp(8));
        String[][] tabs = {{"home","⌂","首页"},{"tx","☰","账目"},{"accounts","▦","账号"},
            {"phones","☎","话费"},{"backup","⇅","备份"}};
        for (String[] t : tabs) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setTag(t[0]);
            TextView icon = tv(t[1], 19, MUTED, false);
            icon.setGravity(Gravity.CENTER);
            TextView label = tv(t[2], 11, MUTED, false);
            label.setGravity(Gravity.CENTER);
            item.addView(icon); item.addView(label);
            item.setPadding(0, dp(5), 0, dp(5));
            item.setOnClickListener(v -> { tab = t[0]; render(); });
            navBar.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(navBar);
        // 全屏锁屏层盖在内容之上（不用 AlertDialog，避免与指纹框/键盘叠弹抢焦点）
        FrameLayout shell = new FrameLayout(this);
        shell.addView(root, new FrameLayout.LayoutParams(-1, -1));
        lockOverlay = buildLockOverlay();
        shell.addView(lockOverlay, new FrameLayout.LayoutParams(-1, -1));
        long bg0 = prefs().getLong("bg_at", 0);
        boolean lockedAtStart = pinSet() && (!unlocked || (bg0 > 0
            && System.currentTimeMillis() - bg0 > 10 * 60_000));
        if (lockedAtStart) {
            unlocked = false;
            lockVisible = true;
            lockAuthRequired = true;
            lockOverlay.setVisibility(View.VISIBLE);
            root.setVisibility(View.INVISIBLE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        setContentView(shell);
        if (!lockedAtStart) render(); // 锁定时不渲染账目，解锁后才 render
        if (prefs().getBoolean("notify_on", false)) ReminderReceiver.schedule(this);
        if (prefs().getBoolean("auto_backup", false)) ReminderReceiver.scheduleBackup(this);
        // 是否锁定统一在 onResume 判定，onCreate 不弹指纹，避免冷启动弹两次
    }
    // unlocked 跨 Activity 重建保留会话；其余锁状态用实例字段，
    // 避免静态标记在重建后残留 true 导致锁屏再也弹不出来/内容裸露
    static boolean unlocked = false;
    View lockOverlay;
    LinearLayout lockCard, lockDots;
    TextView lockError, lockBioBtn;
    String lockPinBuf = "";
    boolean lockAuthRequired = false;
    boolean lockVisible = false;
    boolean biometricShowing = false;
    boolean bioAutoPrompted = false; // 本次锁定只自动弹一次指纹，之后手动点
    android.os.CancellationSignal bioCancel;
    final android.os.Handler lockHandler =
        new android.os.Handler(android.os.Looper.getMainLooper());
    final Runnable bioAutoRunnable = () -> promptBiometric(true);

    boolean pinSet() { return !prefs().getString("pin_hash", "").isEmpty(); }
    boolean bioEnabled() {
        return prefs().getBoolean("fingerprint_on", false) && biometricAvailable();
    }

    View buildLockOverlay() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        // 全屏不透明蓝灰渐变：账目内容完全遮住，不透光
        sv.setBackground(grad(PRIMARY_D, PRIMARY_L, 0));
        sv.setVisibility(View.GONE);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        outer.setPadding(dp(24), dp(32), dp(24), dp(32));
        lockCard = new LinearLayout(this);
        lockCard.setOrientation(LinearLayout.VERTICAL);
        lockCard.setGravity(Gravity.CENTER_HORIZONTAL);
        lockCard.setBackground(round(CARD, 24, 0));
        lockCard.setElevation(dp(8));
        lockCard.setPadding(dp(24), dp(28), dp(24), dp(20));
        // 应用图标
        ImageView appIcon = new ImageView(this);
        try { appIcon.setImageDrawable(getPackageManager()
            .getApplicationIcon(getPackageName())); } catch (Throwable ignored) {}
        cardAddIcon(appIcon);
        TextView title = tv("记账本", 22, TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(12), 0, 0);
        lockCard.addView(title);
        TextView sub = tv("已锁定 · 验证指纹或输入密码", 13, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, dp(18));
        lockCard.addView(sub);
        // 圆点密码指示（最多 6 位）
        lockDots = new LinearLayout(this);
        lockDots.setOrientation(LinearLayout.HORIZONTAL);
        lockDots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 6; i++) {
            TextView dot = tv("○", 20, FAINT, false);
            dot.setGravity(Gravity.CENTER);
            lockDots.addView(dot, new LinearLayout.LayoutParams(dp(34), dp(34)));
        }
        lockCard.addView(lockDots);
        lockError = tv("", 13, RED, false);
        lockError.setGravity(Gravity.CENTER);
        lockError.setMinHeight(dp(20));
        lockError.setPadding(0, dp(8), 0, dp(6));
        lockCard.addView(lockError);
        // 自绘数字键盘：不用系统键盘，不遮挡、不抢指纹框
        String[][] keys = {{"1","2","3"},{"4","5","6"},{"7","8","9"},
            {"指纹","0","⌫"}};
        for (String[] rowKeys : keys) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (String k : rowKeys) {
                TextView key = tv(k, k.length() > 1 ? 15 : 24,
                    k.equals("指纹") ? PRIMARY : TEXT, k.equals("指纹"));
                key.setGravity(Gravity.CENTER);
                key.setBackground(round(k.equals("指纹") ? CHIP : BG, 18, LINE));
                key.setOnClickListener(v -> onLockKey(k));
                LinearLayout.LayoutParams klp =
                    new LinearLayout.LayoutParams(0, dp(58), 1);
                klp.setMargins(dp(5), dp(5), dp(5), dp(5));
                row.addView(key, klp);
                if (k.equals("指纹")) lockBioBtn = key;
            }
            lockCard.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView hint = tv("输满自动解锁（4-6 位）", 12, FAINT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, 0);
        lockCard.addView(hint);
        outer.addView(lockCard, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(outer, new FrameLayout.LayoutParams(-1, -1));
        sv.setOnTouchListener((v, e) -> true); // 吞触摸，底下内容不可点
        return sv;
    }
    void cardAddIcon(ImageView iv) {
        lockCard.addView(iv, new LinearLayout.LayoutParams(dp(64), dp(64)));
    }
    void refreshLockDots() {
        for (int i = 0; i < lockDots.getChildCount(); i++) {
            TextView dot = (TextView) lockDots.getChildAt(i);
            boolean filled = i < lockPinBuf.length();
            dot.setText(filled ? "●" : "○");
            dot.setTextColor(filled ? PRIMARY : FAINT);
        }
    }
    void onLockKey(String k) {
        if (!lockVisible || !lockAuthRequired || biometricShowing) return;
        if (k.equals("指纹")) { promptBiometric(false); return; }
        if (System.currentTimeMillis() < prefs().getLong("pin_lock_until", 0)) {
            updatePinLockout(); return;
        }
        if (k.equals("⌫")) {
            if (!lockPinBuf.isEmpty())
                lockPinBuf = lockPinBuf.substring(0, lockPinBuf.length() - 1);
            lockError.setText("");
            refreshLockDots();
            return;
        }
        if (lockPinBuf.length() >= 6) return;
        lockPinBuf += k;
        lockError.setText("");
        refreshLockDots();
        // 4-6 位：够 4 位起每输一位自动校验，对了直接进；满 6 位不对才报错
        if (lockPinBuf.length() >= 4
                && pinHash(lockPinBuf).equals(prefs().getString("pin_hash", ""))) {
            unlockSuccess();
        } else if (lockPinBuf.length() == 6) {
            tryPinUnlock();
        }
    }
    void shakeLockCard() {
        android.view.animation.TranslateAnimation shake =
            new android.view.animation.TranslateAnimation(-14, 14, 0, 0);
        shake.setDuration(55);
        shake.setRepeatCount(5);
        shake.setRepeatMode(android.view.animation.Animation.REVERSE);
        lockCard.startAnimation(shake);
    }

    /** auth=true 需验证；auth=false 只是切后台时盖住防窥（最近任务预览） */
    void showLock(boolean auth) {
        if (!pinSet()) return;
        boolean firstShow = !lockVisible;
        lockVisible = true;
        if (auth) lockAuthRequired = true;
        lockBioBtn.setVisibility(bioEnabled() ? View.VISIBLE : View.INVISIBLE);
        lockOverlay.setVisibility(View.VISIBLE);
        root.setVisibility(View.INVISIBLE); // 内容不渲染在锁屏之下，杜绝透光/闪现
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (firstShow && auth) {
            lockPinBuf = "";
            lockError.setText("");
            refreshLockDots();
            bioAutoPrompted = false;
            updatePinLockout();
            if (bioEnabled()) {
                lockHandler.removeCallbacks(bioAutoRunnable);
                lockHandler.postDelayed(bioAutoRunnable, 400);
            }
        }
    }
    void hideLock() {
        lockVisible = false;
        lockAuthRequired = false;
        lockHandler.removeCallbacks(bioAutoRunnable);
        lockPinBuf = "";
        if (lockDots != null) refreshLockDots();
        lockError.setText("");
        lockOverlay.setVisibility(View.GONE);
        root.setVisibility(View.VISIBLE);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    void unlockSuccess() {
        unlocked = true;
        prefs().edit().putLong("bg_at", 0)
            .putInt("pin_fails", 0).putLong("pin_lock_until", 0).apply();
        hideLock();
        render();
        checkRecurring();
    }
    void updatePinLockout() {
        long remain = prefs().getLong("pin_lock_until", 0)
            - System.currentTimeMillis();
        if (remain > 0) {
            lockError.setText("密码输错多次，请 " + (remain / 1000 + 1)
                + " 秒后再试（指纹仍可用）");
            lockHandler.postDelayed(() -> { if (lockVisible) updatePinLockout(); },
                Math.min(remain + 100, 1000));
        }
    }
    void tryPinUnlock() {
        if (!lockVisible || !lockAuthRequired) return;
        if (pinHash(lockPinBuf).equals(prefs().getString("pin_hash", ""))) {
            unlockSuccess(); return;
        }
        int fails = prefs().getInt("pin_fails", 0) + 1;
        android.content.SharedPreferences.Editor ed =
            prefs().edit().putInt("pin_fails", fails);
        if (fails >= 5) {
            ed.putInt("pin_fails", 0)
              .putLong("pin_lock_until", System.currentTimeMillis() + 30_000);
        }
        ed.apply();
        lockPinBuf = "";
        refreshLockDots();
        shakeLockCard();
        lockError.setText(fails >= 5 ? "密码输错多次，请 30 秒后再试"
            : "密码不对，还可试 " + (5 - fails) + " 次");
        updatePinLockout();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!pinSet()) {
            if (lockVisible) hideLock();
            unlocked = true;
            checkRecurring();
            return;
        }
        long bg = prefs().getLong("bg_at", 0);
        boolean needAuth = !unlocked || (bg > 0
            && System.currentTimeMillis() - bg > 10 * 60_000);
        if (needAuth) {
            unlocked = false;
            if (!lockVisible || !bioAutoPrompted && !biometricShowing) {
                // 冷启动预盖的锁屏也要走一遍 showLock 触发自动指纹
                boolean wasVisible = lockVisible;
                lockVisible = false;
                showLock(true);
            }
            // 已在等验证（含指纹框）不重复弹
        } else {
            if (lockVisible) hideLock(); // 只是防窥盖层，10 分钟内直接揭开
            checkRecurring();
        }
    }
    @Override protected void onPause() {
        super.onPause();
        if (!pinSet()) return;
        if (unlocked && !biometricShowing)
            prefs().edit().putLong("bg_at", System.currentTimeMillis()).apply();
        // 切后台立刻盖全屏锁屏页：最近任务预览只看到锁屏，看不到账目
        if (!biometricShowing) showLock(lockAuthRequired);
    }
    @Override protected void onDestroy() {
        lockHandler.removeCallbacksAndMessages(null);
        if (bioCancel != null) { try { bioCancel.cancel(); } catch (Throwable ignored) {} }
        biometricShowing = false;
        super.onDestroy();
    }
    String pinHash(String pin) {
        try {
            java.security.MessageDigest md =
                java.security.MessageDigest.getInstance("SHA-256");
            byte[] h = md.digest(("jizhangben:" + pin).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { return ""; }
    }
    boolean biometricAvailable() {
        if (Build.VERSION.SDK_INT < 28) return false;
        try {
            android.hardware.biometrics.BiometricManager bm =
                (android.hardware.biometrics.BiometricManager)
                    getSystemService(BIOMETRIC_SERVICE);
            if (bm == null) return false;
            int r;
            if (Build.VERSION.SDK_INT >= 30) {
                r = bm.canAuthenticate(android.hardware.biometrics
                    .BiometricManager.Authenticators.BIOMETRIC_WEAK);
            } else {
                // Authenticators/canAuthenticate(int) 是 API 30，28/29 用旧接口，
                // 否则 NoClassDefFoundError（Error，catch Exception 接不住）直接崩
                r = bm.canAuthenticate();
            }
            return r == android.hardware.biometrics
                .BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Throwable e) { return false; }
    }
    void promptBiometric(boolean auto) {
        if (!lockVisible || biometricShowing || unlocked) return;
        if (auto) {
            if (bioAutoPrompted) return;
            bioAutoPrompted = true;
        }
        if (!biometricAvailable()) {
            lockBioBtn.setVisibility(View.GONE);
            lockError.setText("这台手机没录指纹/面容，请输入密码");
            return;
        }
        biometricShowing = true;
        bioCancel = new android.os.CancellationSignal();
        try {
            android.hardware.biometrics.BiometricPrompt.Builder bb =
                new android.hardware.biometrics.BiometricPrompt.Builder(this)
                    .setTitle("指纹解锁记账本")
                    .setSubtitle("验证指纹/面容，或点「用密码」")
                    .setNegativeButton("用密码", getMainExecutor(), (d, w) -> {});
            if (Build.VERSION.SDK_INT >= 30) bb.setAllowedAuthenticators(
                android.hardware.biometrics.BiometricManager
                    .Authenticators.BIOMETRIC_WEAK);
            if (Build.VERSION.SDK_INT >= 29) bb.setConfirmationRequired(false);
            bb.build().authenticate(bioCancel, getMainExecutor(),
                new android.hardware.biometrics.BiometricPrompt
                        .AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(
                            android.hardware.biometrics.BiometricPrompt
                                .AuthenticationResult r) {
                        biometricShowing = false;
                        if (isDestroyed() || isFinishing()) return;
                        unlockSuccess();
                    }
                    @Override public void onAuthenticationFailed() {
                        // 单次没认出来，指纹框还在，页内提示即可不弹 Toast
                        if (!isDestroyed()) lockError.setText("没认出来，再试一次");
                    }
                    @Override public void onAuthenticationError(int code,
                            CharSequence msg) {
                        biometricShowing = false;
                        if (isDestroyed() || isFinishing() || !lockVisible) return;
                        // 5=系统取消 10=用户取消 13=点了「用密码」：安静回退密码
                        if (code == 5 || code == 10 || code == 13) {
                            lockError.setText("");
                        } else if (code == 7 || code == 9) {
                            lockError.setText("指纹尝试太多次已被系统锁定，请输入密码");
                        } else if (code == 11 || code == 12) {
                            lockBioBtn.setVisibility(View.GONE);
                            lockError.setText("没有可用的指纹/面容，请输入密码");
                        } else {
                            lockError.setText("指纹验证没通过，请输入密码");
                        }
                    }
                });
        } catch (Throwable e) {
            biometricShowing = false;
            lockError.setText("指纹不可用，请输入密码");
        }
    }

    int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setIncludeFontPadding(true);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    GradientDrawable round(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(Math.max(1, dp(1) / 2), strokeColor);
        return g;
    }
    GradientDrawable grad(int c1, int c2, int radiusDp) {
        GradientDrawable g = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[]{c1, c2});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 18, LINE));
        c.setElevation(dp(1));
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }
    TextView sectionTitle(String s) {
        TextView t = tv(s, 16, TEXT, true);
        t.setPadding(0, 0, 0, dp(10));
        return t;
    }
    View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2));
        lp.setMargins(0, dp(4), 0, dp(4));
        v.setLayoutParams(lp);
        return v;
    }
    TextView chip(String s, int bg, int fg) {
        TextView t = tv(s, 11, fg, true);
        t.setBackground(round(bg, 20, 0));
        t.setPadding(dp(8), dp(3), dp(8), dp(3));
        return t;
    }
    TextView avatar(String name) {
        String ch = name == null || name.isEmpty() ? "账" : name.substring(0, 1);
        int color = AVATAR_COLORS[Math.abs(name == null ? 0 : name.hashCode()) % AVATAR_COLORS.length];
        TextView t = tv(ch, 16, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL); g.setColor(color);
        t.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.rightMargin = dp(12);
        t.setLayoutParams(lp);
        return t;
    }
    /** 圆角进度条：欠款占额度比例，越高越红 */
    View progress(long value, long max) {
        final float ratio = max > 0 ? Math.min(1f, (float) value / max) : 0f;
        View v = new View(this) {
            @Override protected void onDraw(Canvas cv) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                float r = getHeight() / 2f;
                p.setColor(CHIP);
                cv.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), r, r, p);
                if (ratio > 0) {
                    p.setColor(ratio > 0.8f ? RED : ratio > 0.5f ? AMBER : PRIMARY_L);
                    cv.drawRoundRect(new RectF(0, 0,
                        Math.max(getHeight(), getWidth() * ratio), getHeight()), r, r, p);
                }
            }
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(7));
        lp.topMargin = dp(8);
        v.setLayoutParams(lp);
        return v;
    }
    Button btn(String s, View.OnClickListener l) { return styledBtn(s, true, l); }
    Button ghostBtn(String s, View.OnClickListener l) { return styledBtn(s, false, l); }
    Button styledBtn(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(15);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(true);
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        if (primary) {
            b.setBackground(grad(PRIMARY, PRIMARY_L, 16));
            b.setTextColor(Color.WHITE);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setElevation(dp(2));
        } else {
            b.setBackground(round(CARD, 16, LINE));
            b.setTextColor(PRIMARY);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(56));
        lp.bottomMargin = dp(12); b.setLayoutParams(lp);
        return b;
    }
    Button smallBtn(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(14); b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(true);
        b.setMinHeight(0); b.setMinimumHeight(0);
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setStateListAnimator(null);
        b.setOnClickListener(l);
        if (primary) {
            b.setBackground(round(PRIMARY, 20, 0));
            b.setTextColor(Color.WHITE); b.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            b.setBackground(round(CHIP, 20, 0));
            b.setTextColor(PRIMARY);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.rightMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }
    LinearLayout emptyState(String glyph, String text) {
        LinearLayout e = new LinearLayout(this);
        e.setOrientation(LinearLayout.VERTICAL);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, dp(18), 0, dp(18));
        TextView g = tv(glyph, 34, FAINT, false);
        g.setGravity(Gravity.CENTER);
        TextView t = tv(text, 13, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, 0);
        e.addView(g); e.addView(t);
        return e;
    }
    void styleDialog(AlertDialog d) {
        d.show();
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(round(CARD, 20, 0));
        }
        Button pos = d.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) { pos.setTextColor(PRIMARY); pos.setTypeface(Typeface.DEFAULT_BOLD); }
        Button neg = d.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (neg != null) neg.setTextColor(MUTED);
        Button neu = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neu != null) neu.setTextColor(AMBER);
    }
    String yuan(long cents) { return LedgerCore.yuan(cents); }
    long parseCents(String s) { return LedgerCore.parseCents(s); }
    void showUndo(String msg, Runnable undo) {
        undoText.setText(msg);
        while (undoBar.getChildCount() > 1) undoBar.removeViewAt(1);
        Button b = new Button(this);
        b.setText("撤销"); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(0xFF8FC3F0); b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setOnClickListener(v -> { undoBar.setVisibility(View.GONE); undo.run(); });
        undoBar.addView(b);
        undoBar.setVisibility(View.VISIBLE);
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> undoBar.setVisibility(View.GONE), 7000);
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---------- 数据 ----------
    JSONArray accounts() { return data.optJSONArray("accounts"); }
    JSONArray phones() { return data.optJSONArray("phones"); }
    JSONArray txs() { return data.optJSONArray("transactions"); }
    JSONArray recurring() {
        JSONArray r = data.optJSONArray("recurring_bills");
        if (r == null) {
            r = new JSONArray();
            try { data.put("recurring_bills", r); } catch (Exception e) {}
        }
        return r;
    }
    void load() {
        // 主文件损坏时回退到上次保存的 .bak，避免静默变空账本
        for (File f : new File[]{storeFile, new File(storeFile.getPath() + ".bak")}) {
            try {
                if (!f.exists()) continue;
                String s = new String(readAll(new FileInputStream(f)), StandardCharsets.UTF_8);
                data = new JSONObject(s);
                if (accounts() == null || phones() == null || txs() == null) throw new Exception();
                recurring(); // 旧数据无周期账单字段时补空数组
                if (LedgerCore.migrateTransferFeeRule(data) > 0) save();
                return;
            } catch (Exception e) { /* 试下一个 */ }
        }
        data = new JSONObject();
        try {
            data.put("accounts", new JSONArray());
            data.put("phones", new JSONArray());
            data.put("transactions", new JSONArray());
            data.put("recurring_bills", new JSONArray());
            data.put("transfer_fee_rule", 2);
        } catch (Exception e) {}
    }
    void save() {
        try {
            // 原子写：先写临时文件再改名，中途崩溃不损坏账本；旧文件留 .bak
            File tmp = new File(storeFile.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(data.toString().getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            }
            File bak = new File(storeFile.getPath() + ".bak");
            if (storeFile.exists()) { bak.delete(); storeFile.renameTo(bak); }
            if (!tmp.renameTo(storeFile)) throw new Exception("rename");
        } catch (Exception e) { toast("保存失败"); }
        JizhangWidget.refreshAll(this);
        if (prefs().getBoolean("auto_backup", false)) autoBackupDownloads();
    }
    android.content.SharedPreferences prefs() {
        return getSharedPreferences("meta", MODE_PRIVATE);
    }
    /** 备份文件名时间戳（北京时间），如 2026-12-16_0939 */
    static String backupStamp(long ms) { return LedgerCore.backupStamp(ms); }
    /** 自动备份到下载目录（安卓10+ 免权限；文件名带备份时间，同分钟覆盖，只保留最近10份） */
    void autoBackupDownloads() {
        if (Build.VERSION.SDK_INT < 29) return;
        final String snapshot;
        try { snapshot = exportJson(); } catch (Exception e) { return; }
        new Thread(() -> {
            try {
                String name = "记账本自动备份_" + backupStamp(System.currentTimeMillis()) + ".json";
                android.content.ContentResolver cr = getContentResolver();
                Uri uri = null;
                try (android.database.Cursor cur = cr.query(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        new String[]{android.provider.MediaStore.MediaColumns._ID},
                        android.provider.MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                        new String[]{name}, null)) {
                    if (cur != null && cur.moveToFirst())
                        uri = ContentUris.withAppendedId(
                            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            cur.getLong(0));
                }
                if (uri == null) {
                    ContentValues cv = new ContentValues();
                    cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                    cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE,
                        "application/json");
                    cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_DOWNLOADS);
                    uri = cr.insert(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                }
                if (uri != null) try (OutputStream o = cr.openOutputStream(uri, "wt")) {
                    o.write(snapshot.getBytes(StandardCharsets.UTF_8));
                    prefs().edit().putLong("last_auto_backup",
                        System.currentTimeMillis()).apply();
                    pruneAutoBackups(cr);
                }
            } catch (Exception ignored) {}
        }).start();
    }
    /** 只保留最近 10 份带时间戳的自动备份，旧的删掉免得下载目录堆满 */
    static void pruneAutoBackups(android.content.ContentResolver cr) {
        try (android.database.Cursor cur = cr.query(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{android.provider.MediaStore.MediaColumns._ID},
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?",
                new String[]{"记账本自动备份_%.json"},
                android.provider.MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            int i = 0;
            while (cur != null && cur.moveToNext()) {
                if (++i > 10) {
                    try { cr.delete(ContentUris.withAppendedId(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        cur.getLong(0)), null, null); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        in.close(); return o.toByteArray();
    }
    long nextId(JSONArray a) { return LedgerCore.nextId(a); }
    JSONObject findById(JSONArray a, long id) { return LedgerCore.findById(a, id); }
    String accountName(long id) {
        JSONObject a = findById(accounts(), id);
        return a == null ? "已删账号" : a.optString("name");
    }
    String phoneLabel(long id) {
        JSONObject p = findById(phones(), id);
        if (p == null) return "已删号码";
        String l = p.optString("label");
        return (l.isEmpty() ? "" : l + " ") + p.optString("number");
    }

    /** 免费活动充值：运营商赠送，只加话费余额，不记支出、不扣账号（可选字段，旧备份无此字段） */
    static boolean isFreeTopup(JSONObject t) { return LedgerCore.isFreeTopup(t); }

    /** 账目对余额/欠款/话费的影响，sign=+1 应用，-1 撤销（核心算法见 LedgerCore） */
    void applyTx(JSONObject t, int sign) throws Exception {
        LedgerCore.applyTx(accounts(), phones(), t, sign);
    }
    void addTx(String kind, long accId, Long toId, Long phoneId, long cents,
               String category, String note) {
        addTx(kind, accId, toId, phoneId, cents, category, note, false);
    }
    void addTx(String kind, long accId, Long toId, Long phoneId, long cents,
               String category, String note, boolean freeTopup) {
        addTx(kind, accId, toId, phoneId, cents, category, note, freeTopup,
            System.currentTimeMillis());
    }
    void addTx(String kind, long accId, Long toId, Long phoneId, long cents,
               String category, String note, boolean freeTopup, long occurredMs) {
        addTx(kind, accId, toId, phoneId, cents, category, note, freeTopup, occurredMs, 0);
    }
    /** creditedCents>0=优惠充值到账金额（cents 为实付）；0=到账等于实付不存字段。 */
    void addTx(String kind, long accId, Long toId, Long phoneId, long cents,
               String category, String note, boolean freeTopup, long occurredMs,
               long creditedCents) {
        try {
            JSONObject t = new JSONObject();
            t.put("id", nextId(txs()));
            t.put("kind", kind);
            t.put("account_id", accId);
            t.put("to_account_id", toId == null ? JSONObject.NULL : toId);
            t.put("phone_id", phoneId == null ? JSONObject.NULL : phoneId);
            t.put("amount_cents", cents);
            t.put("amount_yuan", cents / 100.0);
            t.put("category", category);
            t.put("note", note);
            if (freeTopup) t.put("free_topup", true);
            if (creditedCents > 0 && !freeTopup) {
                t.put("credited_cents", creditedCents);
                t.put("credited_yuan", creditedCents / 100.0);
            }
            long now = occurredMs > 0 ? occurredMs : System.currentTimeMillis();
            t.put("occurred_at", isoUtc(now));
            t.put("occurred_at_beijing",
                LedgerCore.beijingSmart(now, System.currentTimeMillis()));
            applyTx(t, 1);
            try { txs().put(t); }
            catch (Exception e) { applyTx(t, -1); throw e; }
            save(); render();
        } catch (Exception e) { toast("记账失败"); }
    }
    /** 账号间转账：转出扣金额，转入到账金额-手续费；本金不计收支，手续费计支出。 */
    void addTransfer(long fromId, long toId, long cents, long feeCents,
                     String note, long occurredMs) {
        try {
            JSONObject t = new JSONObject();
            t.put("id", nextId(txs()));
            t.put("kind", "transfer");
            t.put("account_id", fromId);
            t.put("to_account_id", toId);
            t.put("phone_id", JSONObject.NULL);
            t.put("amount_cents", cents);
            t.put("amount_yuan", cents / 100.0);
            if (feeCents > 0) {
                t.put("fee_cents", feeCents);
                t.put("fee_yuan", feeCents / 100.0);
            }
            t.put("category", "转账");
            t.put("note", note);
            long now = occurredMs > 0 ? occurredMs : System.currentTimeMillis();
            t.put("occurred_at", isoUtc(now));
            t.put("occurred_at_beijing",
                LedgerCore.beijingSmart(now, System.currentTimeMillis()));
            applyTx(t, 1);
            try { txs().put(t); }
            catch (Exception e) { applyTx(t, -1); throw e; }
            save(); render();
        } catch (Exception e) { toast("转账记账失败"); }
    }
    static String isoUtc(long ms) { return LedgerCore.isoUtc(ms); }
    static String beijing(long ms) { return LedgerCore.beijing(ms); }
    static long parseIso(String s) { return LedgerCore.parseIso(s); }

    // ---------- 渲染 ----------
    void render() {
        content.removeAllViews();
        for (int i = 0; i < navBar.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) navBar.getChildAt(i);
            boolean sel = tab.equals(item.getTag());
            item.setBackground(sel ? round(CHIP, 14, 0) : null);
            ((TextView) item.getChildAt(0)).setTextColor(sel ? PRIMARY : FAINT);
            TextView label = (TextView) item.getChildAt(1);
            label.setTextColor(sel ? PRIMARY : MUTED);
            label.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        fab.setVisibility("home".equals(tab) || "tx".equals(tab) ? View.VISIBLE : View.GONE);
        switch (tab) {
            case "home": renderHome(); break;
            case "tx": renderTx(); break;
            case "accounts": renderAccounts(); break;
            case "phones": renderPhones(); break;
            case "backup": renderBackup(); break;
        }
    }
    long totalBalance() { return LedgerCore.totalBalance(accounts()); }
    long totalOwed() { return LedgerCore.totalOwed(accounts()); }
    long[] monthSums() { return LedgerCore.monthSums(txs(), System.currentTimeMillis()); }
    int daysUntil(int dayOfMonth) {
        Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.DAY_OF_MONTH, Math.min(dayOfMonth, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        long diff = (startOfDay(c) - startOfDay(now)) / 86400000L;
        if (diff < 0) {
            c.add(Calendar.MONTH, 1);
            c.set(Calendar.DAY_OF_MONTH, Math.min(dayOfMonth, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
            diff = (startOfDay(c) - startOfDay(now)) / 86400000L;
        }
        return (int) diff;
    }
    /** 话费预计充值文案；月租未设返回空。warn=不足一个月需醒目提醒。 */
    String phoneForecastText(JSONObject ph, boolean[] warnOut) {
        long now = System.currentTimeMillis();
        int day = ph.isNull("billing_day") ? 0 : ph.optInt("billing_day");
        long[] f = LedgerCore.phoneForecast(ph.optLong("balance_cents"),
            ph.optLong("monthly_fee_cents"), day, now);
        if (f == null) { if (warnOut != null) warnOut[0] = false; return ""; }
        boolean warn = f[0] == 0 || (f[2] >= 0 && f[2] <= 31);
        if (warnOut != null) warnOut[0] = warn;
        if (f[1] < 0) return "余额可撑约 " + f[0] + " 个月（未设扣费日）";
        String date = LedgerCore.forecastDateText(f[1], now);
        if (f[0] == 0) return "⚠ 预计 " + date + " 扣费时余额不足，需充值";
        return "预计 " + date + " 需充值（余额可撑约 " + f[0] + " 个月"
            + (f[2] <= 31 ? "，还剩 " + f[2] + " 天" : "") + "）";
    }
    long startOfDay(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.set(Calendar.HOUR_OF_DAY, 0); x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }
    void renderHome() {
        // 主卡：渐变蓝 + 净资产大字
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(grad(PRIMARY_D, PRIMARY_L, 22));
        hero.setElevation(dp(4));
        hero.setPadding(dp(22), dp(20), dp(22), dp(20));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
        hlp.bottomMargin = dp(14);
        hero.setLayoutParams(hlp);
        long totBal = totalBalance(), totOwed = totalOwed();
        long net = totBal - totOwed;
        hero.addView(tv("净资产（余额 − 欠款）", 13, WHITE70, false));
        TextView big = tv(yuan(net), 38, Color.WHITE, true);
        big.setSingleLine(true);
        big.setAutoSizeTextTypeUniformWithConfiguration(20, 38, 1,
            android.util.TypedValue.COMPLEX_UNIT_SP);
        big.setPadding(0, dp(6), 0, dp(2));
        hero.addView(big);
        hero.addView(tv(net >= 0 ? "资产为正，继续保持" : "欠款大于余额，注意还款",
            12, WHITE70, false));
        content.addView(hero);
        // 四格指标 2x2
        long[] ms = monthSums();
        String[][] cells = {
            {"总余额", yuan(totBal), String.valueOf(TEXT)},
            {"总欠款", yuan(totOwed), String.valueOf(totOwed > 0 ? GREEN : TEXT)},
            {"本月支出", yuan(ms[0]), String.valueOf(GREEN)},
            {"本月收入", yuan(ms[1]), String.valueOf(RED)}};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int col = 0; col < 2; col++) {
                String[] cell = cells[r * 2 + col];
                LinearLayout m = new LinearLayout(this);
                m.setOrientation(LinearLayout.VERTICAL);
                m.setBackground(round(CARD, 16, LINE));
                m.setElevation(dp(1));
                m.setPadding(dp(16), dp(14), dp(16), dp(14));
                m.addView(tv(cell[0], 12, MUTED, false));
                TextView v = tv(cell[1], 19, Integer.parseInt(cell[2]), true);
                v.setSingleLine(true);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                v.setPadding(0, dp(5), 0, 0);
                m.addView(v);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.bottomMargin = dp(10);
                if (col == 0) lp.rightMargin = dp(10);
                m.setLayoutParams(lp);
                row.addView(m);
            }
            content.addView(row);
        }
        // 快捷操作
        LinearLayout ops = new LinearLayout(this);
        Button b1 = smallBtn("＋ 记一笔", true, v -> dialogTx(null));
        Button b2 = smallBtn("还款", false, v -> dialogRepay());
        Button b3 = smallBtn("转账", false, v -> dialogTransfer());
        b1.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        b2.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        b3.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ((LinearLayout.LayoutParams) b1.getLayoutParams()).rightMargin = dp(10);
        ((LinearLayout.LayoutParams) b2.getLayoutParams()).rightMargin = dp(10);
        ops.addView(b1); ops.addView(b2); ops.addView(b3);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.bottomMargin = dp(14);
        ops.setLayoutParams(olp);
        content.addView(ops);
        // 到期提醒：还款日临近 / 话费扣费临近且不够扣
        List<String> warns = new ArrayList<>();
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (a.optBoolean("archived") || !"credit".equals(a.optString("kind"))
                    || a.optLong("owed_cents") <= 0 || a.isNull("repayment_day")) continue;
            int d = daysUntil(a.optInt("repayment_day"));
            if (d <= 7) warns.add((d == 0 ? "今天" : d + " 天后") + "是「" + a.optString("name")
                + "」还款日，已欠 " + yuan(a.optLong("owed_cents")));
        }
        for (int i = 0; i < phones().length(); i++) {
            JSONObject ph = phones().optJSONObject(i);
            if (ph.isNull("billing_day") || ph.optLong("monthly_fee_cents") <= 0) continue;
            int d = daysUntil(ph.optInt("billing_day"));
            if (d <= 3 && ph.optLong("balance_cents") < ph.optLong("monthly_fee_cents"))
                warns.add(phoneLabel(ph.optLong("id")) + " " + (d == 0 ? "今天" : d + " 天后")
                    + "扣月租 " + yuan(ph.optLong("monthly_fee_cents")) + "，话费余额不够");
        }
        if (!warns.isEmpty()) {
            LinearLayout wc = card();
            wc.setBackground(round(0xFFFDF3E7, 18, 0xFFF0D9B5));
            wc.addView(tv("⚠ 提醒", 15, 0xFF9A5B12, true));
            for (String w : warns) {
                TextView wt = tv(w, 13, 0xFF7A4A10, false);
                wt.setPadding(0, dp(6), 0, 0);
                wc.addView(wt);
            }
            content.addView(wc);
        }
        content.addView(homeStatsCard(ms));
        // 账号
        LinearLayout ac = card();
        ac.addView(sectionTitle("账号"));
        boolean anyAcc = false;
        for (int i = 0; i < accounts().length(); i++)
            if (!accounts().optJSONObject(i).optBoolean("archived")) anyAcc = true;
        if (!anyAcc) ac.addView(emptyState("▦", "还没有账号\n去「账号」页一键添加常用账号"));
        else addGroupedAccounts(ac, false, "home");
        content.addView(ac);
        // 话费：与话费页一致按运营商分组折叠，首页默认收起、状态单独记
        LinearLayout pc = card();
        pc.addView(sectionTitle("话费"));
        long homeFree = LedgerCore.freeTopupTotal(txs(), -1);
        if (phones().length() > 0) {
            TextView hf = tv("累计免费领话费 " + yuan(homeFree), 13, RED, true);
            hf.setPadding(0, dp(2), 0, dp(6));
            pc.addView(hf);
        }
        if (phones().length() == 0) pc.addView(emptyState("☎", "还没有手机号\n去「话费」页添加"));
        else {
            boolean firstG = true;
            for (Map.Entry<String, List<JSONObject>> e : groupedPhonesSorted().entrySet()) {
                String carrier = e.getKey();
                List<JSONObject> list = e.getValue();
                if (!firstG) pc.addView(divider());
                firstG = false;
                long balSum = 0;
                for (JSONObject ph : list) balSum += ph.optLong("balance_cents");
                boolean open = groupOpen("home_phones", carrier, false);
                pc.addView(groupHeader(carrier, list.size(),
                    "话费 " + yuan(balSum), TEXT, open,
                    v -> toggleGroup("home_phones", carrier, !open)));
                if (!open) continue;
                for (int i = 0; i < list.size(); i++) {
                    JSONObject ph = list.get(i);
                    if (i > 0) pc.addView(divider());
                    boolean warn = ph.optLong("monthly_fee_cents") > 0
                        && ph.optLong("balance_cents") < ph.optLong("monthly_fee_cents");
                    LinearLayout row = new LinearLayout(this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(18), dp(6), 0, dp(6));
                    row.addView(avatar(ph.optString("label").isEmpty()
                        ? ph.optString("number") : ph.optString("label")));
                    LinearLayout mid = new LinearLayout(this);
                    mid.setOrientation(LinearLayout.VERTICAL);
                    TextView pl = tv(phoneLabel(ph.optLong("id")), 15, TEXT, true);
                    pl.setSingleLine(true);
                    pl.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    mid.addView(pl);
                    boolean[] fw = new boolean[1];
                    String fc = phoneForecastText(ph, fw);
                    long phFree = LedgerCore.freeTopupTotal(txs(), ph.optLong("id"));
                    String subText = (fc.isEmpty()
                        ? "月租 " + yuan(ph.optLong("monthly_fee_cents")) : fc)
                        + (phFree > 0 ? "　免费领 " + yuan(phFree) : "");
                    TextView sub = tv(subText,
                        12, fw[0] ? RED : MUTED, fw[0]);
                    sub.setSingleLine(true);
                    sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    sub.setPadding(0, dp(3), 0, 0);
                    mid.addView(sub);
                    row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
                    TextView bal = tv(yuan(ph.optLong("balance_cents")),
                        16, warn ? RED : TEXT, true);
                    bal.setSingleLine(true);
                    bal.setPadding(dp(8), 0, 0, 0);
                    row.addView(bal);
                    row.setOnClickListener(v -> { tab = "phones"; render(); });
                    pc.addView(row);
                }
            }
        }
        content.addView(pc);
    }
    View accountRow(JSONObject a) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(7), 0, dp(7));
        boolean credit = "credit".equals(a.optString("kind"));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(avatar(a.optString("name")));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nameTv = tv(a.optString("name"), 15, TEXT, true);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameRow.addView(nameTv, new LinearLayout.LayoutParams(0, -2, 1));
        TextView tag = chip(credit ? "信用" : "余额",
            credit ? 0xFFF3E4D8 : CHIP, credit ? 0xFFB06A1E : PRIMARY);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, -2);
        tlp.leftMargin = dp(8);
        tag.setLayoutParams(tlp);
        nameRow.addView(tag);
        mid.addView(nameRow);
        if (credit) {
            long limit = a.optLong("credit_limit_cents");
            String sub = (limit > 0 ? "额度 " + yuan(limit) : "")
                + (a.isNull("statement_day") ? "" : "　账单日 " + a.optInt("statement_day") + "号")
                + (a.isNull("repayment_day") ? "" : "　还款日 " + a.optInt("repayment_day") + "号");
            if (!sub.trim().isEmpty()) {
                TextView st = tv(sub.trim(), 12, MUTED, false);
                st.setPadding(0, dp(3), 0, 0);
                mid.addView(st);
            }
        } else if (!a.optString("subtype").isEmpty()) {
            TextView st = tv(a.optString("subtype"), 12, MUTED, false);
            st.setPadding(0, dp(3), 0, 0);
            mid.addView(st);
        }
        line.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        if (credit) right.addView(tv("已欠", 11, MUTED, false));
        TextView amt = tv(yuan(credit ? a.optLong("owed_cents") : a.optLong("balance_cents")),
            16, credit && a.optLong("owed_cents") > 0 ? GREEN : TEXT, true);
        amt.setSingleLine(true);
        amt.setPadding(dp(8), dp(2), 0, 0);
        right.addView(amt);
        line.addView(right);
        r.addView(line);
        if (credit && a.optLong("credit_limit_cents") > 0)
            r.addView(progress(a.optLong("owed_cents"), a.optLong("credit_limit_cents")));
        return r;
    }

    // ---------- 分组折叠（账号按类型 / 手机号按运营商） ----------
    boolean groupOpen(String page, String group, boolean def) {
        android.content.SharedPreferences sp = getSharedPreferences("meta", MODE_PRIVATE);
        String k = "grp_" + page + "_" + group;
        return sp.contains(k) ? sp.getBoolean(k, def) : def;
    }
    void toggleGroup(String page, String group, boolean open) {
        getSharedPreferences("meta", MODE_PRIVATE).edit()
            .putBoolean("grp_" + page + "_" + group, open).apply();
        render();
    }
    View groupHeader(String title, int count, String total, int totalColor,
                     boolean open, View.OnClickListener l) {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(2), dp(12), dp(2), dp(12));
        TextView chev = tv(open ? "▾" : "▸", 15, PRIMARY, true);
        chev.setPadding(0, 0, dp(8), 0);
        h.addView(chev);
        TextView t = tv(title, 15, TEXT, true);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.addView(t);
        TextView cnt = chip(count + " 个", CHIP, PRIMARY);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
        clp.leftMargin = dp(8);
        cnt.setLayoutParams(clp);
        h.addView(cnt);
        h.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView tot = tv(total, 15, totalColor, true);
        tot.setSingleLine(true);
        tot.setPadding(dp(8), 0, 0, 0);
        h.addView(tot);
        h.setOnClickListener(l);
        return h;
    }
    String accountGroup(JSONObject a) {
        if (a.optBoolean("archived")) return "已归档";
        String st = a.optString("subtype").trim();
        if (!st.isEmpty()) return st;
        String name = a.optString("name");
        for (String k : new String[]{"花呗","白条","信用卡","微信","支付宝","储蓄卡","现金","银行卡"})
            if (name.contains(k)) return k;
        return "credit".equals(a.optString("kind")) ? "其他信用" : "其他余额";
    }
    int groupOrder(String g) {
        String[] order = {"微信","支付宝","储蓄卡","银行卡","现金","其他余额",
            "花呗","白条","信用卡","其他信用","已归档"};
        for (int i = 0; i < order.length; i++) if (order[i].equals(g)) return i;
        return 50;
    }
    /** 账号净值：余额类为余额，信用类为负的已欠（欠得越多净值越小，排越后面） */
    long accountNet(JSONObject a) {
        return "credit".equals(a.optString("kind"))
            ? -a.optLong("owed_cents") : a.optLong("balance_cents");
    }
    /** 全部按净值从大到小：余额多的靠前，信用欠得少的靠前（同额按名称） */
    void sortAccountsDesc(List<JSONObject> list) {
        Collections.sort(list, (x, y) -> {
            int d = Long.compare(accountNet(y), accountNet(x));
            return d != 0 ? d : x.optString("name").compareTo(y.optString("name"));
        });
    }
    void sortPhonesDesc(List<JSONObject> list) {
        Collections.sort(list, (x, y) -> {
            int d = Long.compare(y.optLong("balance_cents"), x.optLong("balance_cents"));
            return d != 0 ? d : phoneLabel(x.optLong("id"))
                .compareTo(phoneLabel(y.optLong("id")));
        });
    }
    /** 手机号按运营商分组：组内话费降序，组间合计降序 */
    LinkedHashMap<String, List<JSONObject>> groupedPhonesSorted() {
        LinkedHashMap<String, List<JSONObject>> groups = new LinkedHashMap<>();
        for (int i = 0; i < phones().length(); i++) {
            JSONObject p = phones().optJSONObject(i);
            groups.computeIfAbsent(phoneCarrier(p), k -> new ArrayList<>()).add(p);
        }
        for (List<JSONObject> l : groups.values()) sortPhonesDesc(l);
        List<String> keys = new ArrayList<>(groups.keySet());
        Collections.sort(keys, (x, y) -> {
            long sx = 0, sy = 0;
            for (JSONObject p : groups.get(x)) sx += p.optLong("balance_cents");
            for (JSONObject p : groups.get(y)) sy += p.optLong("balance_cents");
            int d = Long.compare(sy, sx);
            if (d != 0) return d;
            d = carrierOrder(x) - carrierOrder(y);
            return d != 0 ? d : x.compareTo(y);
        });
        LinkedHashMap<String, List<JSONObject>> out = new LinkedHashMap<>();
        for (String k : keys) out.put(k, groups.get(k));
        return out;
    }
    void addGroupedAccounts(LinearLayout card, boolean includeArchived, String page) {
        LinkedHashMap<String, List<JSONObject>> groups = new LinkedHashMap<>();
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (!includeArchived && a.optBoolean("archived")) continue;
            groups.computeIfAbsent(accountGroup(a), k -> new ArrayList<>()).add(a);
        }
        for (List<JSONObject> l : groups.values()) sortAccountsDesc(l);
        List<String> keys = new ArrayList<>(groups.keySet());
        // 组间按组内净值合计从大到小（信用组欠得越少越靠前）；已归档永远最后
        Collections.sort(keys, (x, y) -> {
            boolean ax = "已归档".equals(x), ay = "已归档".equals(y);
            if (ax != ay) return ax ? 1 : -1;
            long sx = 0, sy = 0;
            for (JSONObject a : groups.get(x)) sx += accountNet(a);
            for (JSONObject a : groups.get(y)) sy += accountNet(a);
            int d = Long.compare(sy, sx);
            if (d != 0) return d;
            d = groupOrder(x) - groupOrder(y);
            return d != 0 ? d : x.compareTo(y);
        });
        boolean first = true;
        for (String g : keys) {
            List<JSONObject> list = groups.get(g);
            if (!first) card.addView(divider());
            first = false;
            long bal = 0, owed = 0;
            for (JSONObject a : list) {
                if ("credit".equals(a.optString("kind"))) owed += a.optLong("owed_cents");
                else bal += a.optLong("balance_cents");
            }
            String total = "已归档".equals(g) ? "不计入总资产"
                : owed > 0 && bal != 0 ? "余额 " + yuan(bal) + " · 已欠 " + yuan(owed)
                : owed > 0 ? "已欠 " + yuan(owed) : yuan(bal);
            int tc = owed > 0 && bal == 0 ? GREEN : "已归档".equals(g) ? MUTED : TEXT;
            // 默认：单账号组展开，多账号组折叠（记住用户手动展开/收起）
            boolean open = groupOpen(page, g, list.size() == 1);
            card.addView(groupHeader(g, list.size(), total, tc, open,
                v -> toggleGroup(page, g, !open)));
            if (!open) continue;
            for (int i = 0; i < list.size(); i++) {
                JSONObject a = list.get(i);
                if (i > 0) card.addView(divider());
                View row = accountRow(a);
                row.setPadding(dp(18), dp(7), 0, dp(7));
                if (a.optBoolean("archived")) {
                    row.setAlpha(0.45f);
                    ((LinearLayout) row).addView(chip("已归档 · 不计入总资产", CHIP, MUTED));
                }
                row.setOnClickListener(v -> dialogAccount(a));
                card.addView(row);
            }
        }
    }
    /** 按号段识别运营商（携号转网后可能不准，编辑里可手动改） */
    String detectCarrier(String number) {
        String n = number == null ? "" : number.replaceAll("[^0-9]", "");
        if (n.length() < 3) return "";
        String p3 = n.substring(0, 3);
        if (p3.equals("192")) return "广电";
        if (Arrays.asList("134","135","136","137","138","139","147","148","150","151","152",
                "157","158","159","172","178","182","183","184","187","188","195","197","198")
                .contains(p3)) return "移动";
        if (Arrays.asList("130","131","132","145","146","155","156","166","167","171","175",
                "176","185","186","196").contains(p3)) return "联通";
        if (Arrays.asList("133","149","153","162","173","174","177","180","181","189","190",
                "191","193","199").contains(p3)) return "电信";
        if (p3.equals("170") && n.length() >= 4) {
            char c = n.charAt(3);
            if (c >= '0' && c <= '2') return "电信";
            if (c >= '3' && c <= '6') return "移动";
            return "联通";
        }
        if (p3.equals("165")) return "联通";
        return "";
    }
    String phoneCarrier(JSONObject p) {
        String c = p.optString("carrier").trim();
        for (String k : new String[]{"移动","联通","电信","广电"})
            if (c.contains(k)) return k;
        if (!c.isEmpty()) return c;
        String d = detectCarrier(p.optString("number"));
        return d.isEmpty() ? "其他运营商" : d;
    }
    int carrierOrder(String c) {
        String[] order = {"移动","联通","电信","广电"};
        for (int i = 0; i < order.length; i++) if (order[i].equals(c)) return i;
        return 50;
    }


    // ---------- 统计 / 预算 / 设置（1.7） ----------
    LinearLayout homeStatsCard(long[] ms) {
        LinearLayout c = card();
        c.addView(sectionTitle("近 6 个月收支"));
        // 趋势数据
        Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        long[][] trend = LedgerCore.trend6(txs(), System.currentTimeMillis());
        String[] labels = new String[6];
        for (int i = 0; i < 6; i++) {
            Calendar mc = (Calendar) now.clone();
            mc.add(Calendar.MONTH, i - 5);
            labels[i] = (mc.get(Calendar.MONTH) + 1) + "月";
        }
        long max = 1;
        for (long[] t : trend) max = Math.max(max, Math.max(t[0], t[1]));
        LinearLayout chart = new LinearLayout(this);
        chart.setGravity(Gravity.BOTTOM);
        for (int i = 0; i < 6; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            LinearLayout bars = new LinearLayout(this);
            bars.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            bars.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(92)));
            for (int k = 0; k < 2; k++) {
                View bar = new View(this);
                int h = (int) Math.max(dp(3), dp(88) * trend[i][k] / (double) max);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(11), h);
                blp.leftMargin = dp(2); blp.rightMargin = dp(2);
                bar.setLayoutParams(blp);
                bar.setBackground(round(k == 0 ? GREEN : RED, 4, 0));
                bars.addView(bar);
            }
            col.addView(bars);
            TextView lb = tv(labels[i], 11, MUTED, i == 5);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, dp(5), 0, 0);
            col.addView(lb);
            chart.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        c.addView(chart);
        TextView legend = tv("绿=支出　红=收入　本月支出 " + yuan(ms[0])
            + " · 收入 " + yuan(ms[1]), 12, MUTED, false);
        legend.setPadding(0, dp(8), 0, 0);
        c.addView(legend);
        // 月预算
        long budget = prefs().getLong("budget_cents", 0);
        if (budget > 0) {
            long left = budget - ms[0];
            int pct = (int) Math.round(ms[0] * 100.0 / budget);
            TextView bt = tv("本月预算 " + yuan(budget) + "，已用 " + pct + "%"
                + (left >= 0 ? "，还剩 " + yuan(left) : "，已超 " + yuan(-left)),
                13, left < 0 ? RED : pct >= 80 ? AMBER : TEXT, true);
            bt.setPadding(0, dp(14), 0, 0);
            c.addView(bt);
            c.addView(progress(ms[0], budget));
        }
        // 本月分类占比 Top5
        Map<String, Long> byCat = new HashMap<>();
        for (int j = 0; j < txs().length(); j++) {
            JSONObject t = txs().optJSONObject(j);
            boolean isExp = "expense".equals(t.optString("kind")) && !isFreeTopup(t);
            boolean isFee = "transfer".equals(t.optString("kind"))
                && t.optLong("fee_cents") > 0;
            if (!isExp && !isFee) continue;
            Calendar tc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            tc.setTimeInMillis(parseIso(t.optString("occurred_at")));
            if (tc.get(Calendar.YEAR) != now.get(Calendar.YEAR)
                    || tc.get(Calendar.MONTH) != now.get(Calendar.MONTH)) continue;
            if (isFee) byCat.merge("手续费", t.optLong("fee_cents"), Long::sum);
            else {
                String cat = t.optString("category").isEmpty()
                    ? "未分类" : t.optString("category");
                byCat.merge(cat, t.optLong("amount_cents"), Long::sum);
            }
        }
        if (!byCat.isEmpty() && ms[0] > 0) {
            List<Map.Entry<String, Long>> cats = new ArrayList<>(byCat.entrySet());
            cats.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
            TextView ct = tv("本月支出分类占比", 12, MUTED, true);
            ct.setPadding(0, dp(14), 0, dp(2));
            c.addView(ct);
            for (int i = 0; i < Math.min(5, cats.size()); i++) {
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(4), 0, dp(4));
                TextView name = tv(cats.get(i).getKey(), 13, TEXT, false);
                name.setSingleLine(true);
                name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                r.addView(name, new LinearLayout.LayoutParams(dp(84), -2));
                View bar = progress(cats.get(i).getValue(), ms[0]);
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).width = 0;
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).weight = 1;
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).topMargin = 0;
                r.addView(bar);
                long pct = Math.round(cats.get(i).getValue() * 100.0 / ms[0]);
                r.addView(tv("　" + yuan(cats.get(i).getValue()) + " · " + pct + "%",
                    13, GREEN, true));
                c.addView(r);
            }
        }
        return c;
    }
    LinearLayout settingsCard() {
        LinearLayout c = card();
        c.addView(sectionTitle("提醒与设置"));
        boolean notifyOn = prefs().getBoolean("notify_on", false);
        c.addView(tv("还款/话费提醒：" + (notifyOn
            ? "已开启（每天约 9 点检查，还款前 3 天、话费不够扣前 2 天通知）"
            : "未开启"), 13, MUTED, false));
        Button nb = ghostBtn(notifyOn ? "关闭还款/话费通知" : "开启还款/话费通知", v -> {
            if (notifyOn) {
                prefs().edit().putBoolean("notify_on", false).apply();
                ReminderReceiver.cancel(this);
                toast("已关闭提醒"); render();
            } else {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                        "android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(
                        new String[]{"android.permission.POST_NOTIFICATIONS"}, 10);
                prefs().edit().putBoolean("notify_on", true).apply();
                ReminderReceiver.schedule(this);
                ReminderReceiver.checkAndNotify(this);
                toast("已开启提醒"); render();
            }
        });
        c.addView(nb);
        long budget = prefs().getLong("budget_cents", 0);
        c.addView(tv("月预算：" + (budget > 0 ? yuan(budget) : "未设置")
            + "（首页统计卡显示进度）", 13, MUTED, false));
        c.addView(ghostBtn(budget > 0 ? "修改月预算" : "设置月预算", v -> {
            EditText amt = input("每月预算（元，0=取消）",
                budget > 0 ? LedgerCore.plainYuan(budget) : "", true);
            styleDialog(new AlertDialog.Builder(this).setTitle("月预算").setView(amt)
                .setPositiveButton("保存", (d, w) -> {
                    long cents = parseCents(amt.getText().toString());
                    if (cents == Long.MIN_VALUE || cents < 0) { toast("金额不对"); return; }
                    prefs().edit().putLong("budget_cents", cents).apply();
                    toast(cents > 0 ? "预算已设" : "预算已取消"); render();
                }).setNegativeButton("取消", null).create());
        }));
        boolean hasPin = !prefs().getString("pin_hash", "").isEmpty();
        c.addView(tv("应用锁：" + (hasPin ? "已开启（打开/切后台超 10 分钟要输密码）"
            : "未开启"), 13, MUTED, false));
        c.addView(ghostBtn(hasPin ? "修改/关闭应用锁" : "设置应用锁密码", v -> {
            LinearLayout box = formBox();
            EditText p1 = input("新密码 4-6 位数字（留空=关闭）", "", true);
            p1.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            EditText p2 = input("再输一次确认", "", true);
            p2.setInputType(InputType.TYPE_CLASS_NUMBER
                | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
            box.addView(p1); box.addView(p2);
            styleDialog(new AlertDialog.Builder(this).setTitle("应用锁").setView(box)
                .setPositiveButton("保存", (d, w) -> {
                    String a = p1.getText().toString(), b = p2.getText().toString();
                    if (a.isEmpty() && b.isEmpty()) {
                        prefs().edit().remove("pin_hash")
                            .putBoolean("fingerprint_on", false).apply();
                        toast("应用锁已关闭"); render(); return;
                    }
                    if (!a.matches("\\d{4,6}") || !a.equals(b)) {
                        toast("两次密码不一致或不是 4-6 位数字"); return;
                    }
                    prefs().edit().putString("pin_hash", pinHash(a)).apply();
                    unlocked = true;
                    toast("应用锁已开启，记住密码"); render();
                }).setNegativeButton("取消", null).create());
        }));
        boolean bioOn = prefs().getBoolean("fingerprint_on", false);
        c.addView(tv("指纹解锁：" + (!hasPin ? "先设置应用锁密码才能开"
            : bioOn ? "已开启（锁定时先弹指纹，失败输密码）"
            : biometricAvailable() ? "未开启" : "这台手机没录指纹/面容或系统不支持"),
            13, MUTED, false));
        c.addView(ghostBtn(bioOn ? "关闭指纹解锁" : "开启指纹解锁", v -> {
            if (!hasPin) { toast("先设置应用锁密码"); return; }
            if (!bioOn && !biometricAvailable()) {
                toast("没检测到已录入的指纹/面容"); return;
            }
            prefs().edit().putBoolean("fingerprint_on", !bioOn).apply();
            toast(!bioOn ? "指纹解锁已开启" : "指纹解锁已关闭"); render();
        }));
        boolean autoBk = prefs().getBoolean("auto_backup", false);
        int bkH = prefs().getInt("backup_hour", 23);
        int bkM = prefs().getInt("backup_minute", 0);
        long lastBk = prefs().getLong("last_auto_backup", 0);
        c.addView(tv("自动备份到下载目录：" + (autoBk
            ? "已开启，每天 " + String.format(Locale.US, "%02d:%02d", bkH, bkM)
                + " 自动备份到下载目录，文件名带备份时间（如 记账本自动备份_2026-12-16_2300.json），只保留最近10份；记账时也会顺手备份"
            : "未开启")
            + (lastBk > 0 ? "\n上次自动备份：" + dateText(lastBk) : "\n还没自动备份过")
            + (Build.VERSION.SDK_INT < 29 ? "（需安卓 10+）" : ""), 13, MUTED, false));
        c.addView(ghostBtn(autoBk ? "关闭自动备份" : "开启自动备份", v -> {
            prefs().edit().putBoolean("auto_backup", !autoBk).apply();
            if (!autoBk) {
                ReminderReceiver.scheduleBackup(this);
                autoBackupDownloads();
                toast("已开启，每天 " + String.format(Locale.US, "%02d:%02d",
                    prefs().getInt("backup_hour", 23), prefs().getInt("backup_minute", 0))
                    + " 自动备份");
            } else {
                ReminderReceiver.cancelBackup(this);
                toast("已关闭自动备份");
            }
            render();
        }));
        c.addView(ghostBtn("设置备份时间（当前 "
            + String.format(Locale.US, "%02d:%02d", bkH, bkM) + "）", v -> {
            new TimePickerDialog(this, (view, hour, minute) -> {
                prefs().edit().putInt("backup_hour", hour)
                    .putInt("backup_minute", minute).apply();
                if (prefs().getBoolean("auto_backup", false))
                    ReminderReceiver.scheduleBackup(this);
                toast("备份时间已设为每天 "
                    + String.format(Locale.US, "%02d:%02d", hour, minute)
                    + (prefs().getBoolean("auto_backup", false) ? "" : "（开启自动备份后生效）"));
                render();
            }, bkH, bkM, true).show();
        }));
        c.addView(tv("桌面小组件有 4×2 和 2×2 两个：长按桌面空白处→小组件→记账本净资产 4x2 / 2x2；"
            + "放负一屏优先用 2×2：添加后长按拖到负一屏，或负一屏右上角＋→搜索「安卓小部件」添加。", 12, FAINT, false));
        return c;
    }


    // ---------- 账目 ----------
    boolean txMatches(JSONObject t) {
        String kind = t.optString("kind");
        if (!"all".equals(txKindFilter)) {
            if ("phone".equals(txKindFilter)) {
                if (!"phone_deduction".equals(kind) && t.isNull("phone_id")) return false;
            } else if ("expense".equals(txKindFilter) && isFreeTopup(t)) return false;
            else if (!txKindFilter.equals(kind)) return false;
        }
        if (!txAllMonths) {
            Calendar target = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            target.add(Calendar.MONTH, txMonthOffset);
            Calendar tc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            tc.setTimeInMillis(parseIso(t.optString("occurred_at")));
            if (tc.get(Calendar.YEAR) != target.get(Calendar.YEAR)
                    || tc.get(Calendar.MONTH) != target.get(Calendar.MONTH)) return false;
        }
        if (!txQuery.trim().isEmpty()) {
            String hay = (t.optString("category") + " " + t.optString("note") + " "
                + (isFreeTopup(t) ? "免费活动充值 活动赠送 免费领 " : "")
                + (LedgerCore.hasDiscountTopup(t) ? "充值优惠 优惠 " : "")
                + ("transfer".equals(kind) ? "转账 手续费 " : "")
                + accountName(t.optLong("account_id")) + " "
                + (t.isNull("to_account_id") ? "" : accountName(t.optLong("to_account_id"))) + " "
                + (t.isNull("phone_id") ? "" : phoneLabel(t.optLong("phone_id")))).toLowerCase();
            if (!hay.contains(txQuery.trim().toLowerCase())) return false;
        }
        return true;
    }
    void renderTx() {
        LinearLayout ops = new LinearLayout(this);
        Button b1 = smallBtn("＋ 记一笔", true, v -> dialogTx(null));
        Button b2 = smallBtn("还款", false, v -> dialogRepay());
        Button b3 = smallBtn("转账", false, v -> dialogTransfer());
        b1.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ((LinearLayout.LayoutParams) b1.getLayoutParams()).rightMargin = dp(10);
        b2.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ((LinearLayout.LayoutParams) b2.getLayoutParams()).rightMargin = dp(10);
        b3.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ops.addView(b1); ops.addView(b2); ops.addView(b3);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.bottomMargin = dp(12);
        ops.setLayoutParams(olp);
        content.addView(ops);
        content.addView(recurringCard());
        // 搜索 + 类型筛选 + 月份
        LinearLayout fc = card();
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText q = input("搜分类/备注/账号", txQuery, false);
        ((LinearLayout.LayoutParams) q.getLayoutParams()).width = 0;
        ((LinearLayout.LayoutParams) q.getLayoutParams()).weight = 1;
        ((LinearLayout.LayoutParams) q.getLayoutParams()).topMargin = 0;
        ((LinearLayout.LayoutParams) q.getLayoutParams()).bottomMargin = 0;
        searchRow.addView(q);
        Button sb = smallBtn("搜索", true, v -> { txQuery = q.getText().toString(); render(); });
        sb.setLayoutParams(new LinearLayout.LayoutParams(dp(76), dp(44)));
        ((LinearLayout.LayoutParams) sb.getLayoutParams()).leftMargin = dp(8);
        searchRow.addView(sb);
        if (!txQuery.isEmpty()) {
            Button cb = smallBtn("清除", false, v -> { txQuery = ""; render(); });
            cb.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(44)));
            ((LinearLayout.LayoutParams) cb.getLayoutParams()).leftMargin = dp(8);
            searchRow.addView(cb);
        }
        fc.addView(searchRow);
        String[][] kinds = {{"all","全部"},{"expense","支出"},{"income","收入"},
            {"repayment","还款"},{"transfer","转账"},{"phone","话费"}};
        LinearLayout chipRow = new LinearLayout(this);
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(-1, -2);
        crlp.topMargin = dp(10);
        chipRow.setLayoutParams(crlp);
        for (String[] k : kinds) {
            boolean sel = k[0].equals(txKindFilter);
            TextView ch = chip(k[1], sel ? PRIMARY : CHIP, sel ? Color.WHITE : PRIMARY);
            ch.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8);
            ch.setLayoutParams(lp);
            ch.setOnClickListener(v -> { txKindFilter = k[0]; render(); });
            chipRow.addView(ch);
        }
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chipRow);
        fc.addView(chipScroll);
        LinearLayout monthRow = new LinearLayout(this);
        monthRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(-1, -2);
        mrlp.topMargin = dp(12);
        monthRow.setLayoutParams(mrlp);
        Calendar mc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        mc.add(Calendar.MONTH, txMonthOffset);
        String mLabel = txAllMonths ? "全部月份"
            : mc.get(Calendar.YEAR) + "年" + (mc.get(Calendar.MONTH) + 1) + "月";
        monthRow.addView(tv("‹", 20, PRIMARY, true));
        TextView ml = tv("　" + mLabel + "　", 14, TEXT, true);
        monthRow.addView(ml);
        TextView next = tv("›", 20, txMonthOffset < 0 ? PRIMARY : FAINT, true);
        monthRow.addView(next);
        TextView allM = chip(txAllMonths ? "看本月" : "看全部", CHIP, PRIMARY);
        allM.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams amlp = new LinearLayout.LayoutParams(-2, -2);
        amlp.leftMargin = dp(12);
        allM.setLayoutParams(amlp);
        monthRow.addView(allM);
        monthRow.getChildAt(0).setOnClickListener(v -> {
            txAllMonths = false; txMonthOffset--; render(); });
        next.setOnClickListener(v -> {
            if (txMonthOffset < 0) { txAllMonths = false; txMonthOffset++; render(); } });
        allM.setOnClickListener(v -> {
            txAllMonths = !txAllMonths; if (!txAllMonths) txMonthOffset = 0; render(); });
        fc.addView(monthRow);
        content.addView(fc);
        // 筛选汇总 + 分类统计
        long fExp = 0, fInc = 0; int fCount = 0;
        Map<String, Long> byCat = new HashMap<>();
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            if (!txMatches(t)) continue;
            fCount++;
            if ("expense".equals(t.optString("kind")) && !isFreeTopup(t)) {
                fExp += t.optLong("amount_cents");
                String cat = t.optString("category").isEmpty() ? "未分类" : t.optString("category");
                byCat.put(cat, byCat.getOrDefault(cat, 0L) + t.optLong("amount_cents"));
            }
            if ("income".equals(t.optString("kind"))) fInc += t.optLong("amount_cents");
            if ("transfer".equals(t.optString("kind")) && t.optLong("fee_cents") > 0) {
                fExp += t.optLong("fee_cents");
                byCat.put("手续费", byCat.getOrDefault("手续费", 0L)
                    + t.optLong("fee_cents"));
            }
        }
        LinearLayout sc = card();
        sc.addView(tv("共 " + fCount + " 笔　支出 " + yuan(fExp) + "　收入 " + yuan(fInc),
            14, TEXT, true));
        if (!byCat.isEmpty()) {
            List<Map.Entry<String, Long>> cats = new ArrayList<>(byCat.entrySet());
            cats.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
            TextView ct = tv("支出分类", 12, MUTED, true);
            ct.setPadding(0, dp(12), 0, dp(2));
            sc.addView(ct);
            for (int i = 0; i < Math.min(5, cats.size()); i++) {
                LinearLayout r = new LinearLayout(this);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, dp(4), 0, dp(4));
                r.addView(tv(cats.get(i).getKey(), 13, TEXT, false),
                    new LinearLayout.LayoutParams(dp(84), -2));
                View bar = progress(cats.get(i).getValue(), fExp);
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).width = 0;
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).weight = 1;
                ((LinearLayout.LayoutParams) bar.getLayoutParams()).topMargin = 0;
                r.addView(bar);
                TextView av = tv("　" + yuan(cats.get(i).getValue()), 13, GREEN, true);
                r.addView(av);
                sc.addView(r);
            }
        }
        content.addView(sc);
        LinearLayout c = card();
        c.addView(sectionTitle("账目"));
        c.addView(tv("点一条可编辑或删除，改动自动校正余额/欠款/话费", 12, FAINT, false));
        if (fCount == 0) c.addView(emptyState("☰", txs().length() == 0
            ? "还没有账目\n点右下角 ＋ 记第一笔" : "没有符合筛选的账目"));
        boolean first = true;
        for (JSONObject t : LedgerCore.sortTxsDesc(txs())) {
            if (!txMatches(t)) continue;
            String kind = t.optString("kind");
            String label, amt, glyph; int color, glyphBg;
            switch (kind) {
                case "income":
                    label = "收入 · " + accountName(t.optLong("account_id"));
                    amt = "+" + yuan(t.optLong("amount_cents")); color = RED;
                    glyph = "＋"; glyphBg = 0xFFFBE9E9; break;
                case "repayment":
                    label = "还款 " + accountName(t.optLong("account_id")) + " → "
                        + accountName(t.optLong("to_account_id"));
                    amt = yuan(t.optLong("amount_cents")); color = PRIMARY;
                    glyph = "↩"; glyphBg = CHIP; break;
                case "transfer":
                    label = "转账 " + accountName(t.optLong("account_id")) + " → "
                        + accountName(t.optLong("to_account_id"));
                    amt = yuan(t.optLong("amount_cents")
                        - Math.max(0, t.optLong("fee_cents"))); color = PRIMARY;
                    glyph = "⇄"; glyphBg = CHIP; break;
                case "phone_deduction":
                    label = "话费扣费 · " + phoneLabel(t.optLong("phone_id"));
                    amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN;
                    glyph = "☎"; glyphBg = 0xFFE4F3EC; break;
                default:
                    if (isFreeTopup(t)) {
                        label = "免费活动充值 · " + phoneLabel(t.optLong("phone_id"));
                        amt = "+" + yuan(t.optLong("amount_cents")); color = RED;
                        glyph = "赠"; glyphBg = 0xFFFBE9E9;
                    } else {
                        label = (t.isNull("phone_id") ? "支出 · " + accountName(t.optLong("account_id"))
                            : "充话费 · " + phoneLabel(t.optLong("phone_id")));
                        amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN;
                        glyph = "－"; glyphBg = 0xFFE4F3EC;
                    }
            }
            String sub = LedgerCore.beijingSmart(
                parseIso(t.optString("occurred_at")), System.currentTimeMillis());
            if (sub.isEmpty()) sub = LedgerCore.beijingSmart(parseIso(t.optString("occurred_at")), System.currentTimeMillis());
            if (!t.optString("category").isEmpty()) sub += "　" + t.optString("category");
            if ("transfer".equals(kind) && t.optLong("fee_cents") > 0)
                sub += "　转出 " + yuan(t.optLong("amount_cents"))
                    + "　手续费 " + yuan(t.optLong("fee_cents"))
                    + "　到账 " + yuan(t.optLong("amount_cents")
                        - t.optLong("fee_cents"));
            if (LedgerCore.hasDiscountTopup(t)) {
                long disc = LedgerCore.discountCents(t);
                sub += "　实付 " + yuan(t.optLong("amount_cents"))
                    + "　到账 " + yuan(LedgerCore.creditedCents(t))
                    + (disc > 0 ? "　优惠 " + yuan(disc)
                        : disc < 0 ? "　多付 " + yuan(-disc) : "");
            }
            if (!t.optString("note").isEmpty()) sub += "　" + t.optString("note");
            if (!t.optString("attachment").isEmpty()) sub += "　📷有照片";
            if (!first) c.addView(divider());
            first = false;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            TextView g = tv(glyph, 15, color, true);
            g.setGravity(Gravity.CENTER);
            GradientDrawable og = new GradientDrawable();
            og.setShape(GradientDrawable.OVAL); og.setColor(glyphBg);
            g.setBackground(og);
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(38), dp(38));
            glp.rightMargin = dp(12);
            g.setLayoutParams(glp);
            row.addView(g);
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView lt = tv(label, 15, TEXT, false);
            lt.setSingleLine(true);
            lt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(lt);
            TextView st = tv(sub, 12, MUTED, false);
            st.setSingleLine(true);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            st.setPadding(0, dp(3), 0, 0);
            mid.addView(st);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            TextView amtTv = tv(amt, 16, color, true);
            amtTv.setSingleLine(true);
            amtTv.setPadding(dp(8), 0, 0, 0);
            row.addView(amtTv);
            row.addView(tv(" ›", 16, FAINT, false));
            row.setOnClickListener(v -> dialogTxEdit(t));
            c.addView(row);
        }
        content.addView(c);
    }

    // ---------- 周期账单（房租/订阅，每月自动记或到期确认） ----------
    LinearLayout recurringCard() {
        LinearLayout c = card();
        c.addView(sectionTitle("周期账单"));
        c.addView(tv("房租/订阅等每月固定收支：到期自动记账，或先提醒你确认；每月只记一次，不重复",
            12, FAINT, false));
        if (recurring().length() == 0)
            c.addView(emptyState("↻", "还没有周期账单\n点下面添加，如房租每月 1 号"));
        for (int i = 0; i < recurring().length(); i++) {
            JSONObject r = recurring().optJSONObject(i);
            if (i > 0) c.addView(divider());
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            if (!r.optBoolean("enabled", true)) row.setAlpha(0.45f);
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = tv(r.optString("name")
                + (r.optBoolean("enabled", true) ? "" : "（已停用）"), 15, TEXT, true);
            t1.setSingleLine(true);
            t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(t1);
            String sub = "每月 " + r.optInt("day_of_month", 1) + " 号 · "
                + accountName(r.optLong("account_id")) + " · "
                + (r.optBoolean("auto") ? "自动记账" : "到期确认")
                + (r.optString("last_posted_ym").isEmpty() ? ""
                    : " · 上次 " + r.optString("last_posted_ym"));
            TextView t2 = tv(sub, 12, MUTED, false);
            t2.setSingleLine(true);
            t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t2.setPadding(0, dp(3), 0, 0);
            mid.addView(t2);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            boolean inc = "income".equals(r.optString("kind"));
            TextView amt = tv((inc ? "+" : "-") + yuan(r.optLong("amount_cents")),
                16, inc ? RED : GREEN, true);
            amt.setSingleLine(true);
            amt.setPadding(dp(8), 0, 0, 0);
            row.addView(amt);
            row.addView(tv(" ›", 16, FAINT, false));
            row.setOnClickListener(v -> dialogRecurring(r));
            c.addView(row);
        }
        Button add = ghostBtn("＋ 添加周期账单", v -> dialogRecurring(null));
        ((LinearLayout.LayoutParams) add.getLayoutParams()).topMargin = dp(10);
        ((LinearLayout.LayoutParams) add.getLayoutParams()).bottomMargin = 0;
        c.addView(add);
        return c;
    }
    void dialogRecurring(JSONObject existing) {
        boolean isNew = existing == null;
        List<JSONObject> accs = activeAccounts(null);
        if (accs.isEmpty()) { toast("先去「账号」页添加账号"); return; }
        LinearLayout box = formBox();
        EditText name = input("名称（如 房租/视频会员）",
            isNew ? "" : existing.optString("name"), false);
        Spinner kindSp = spinner(Arrays.asList("支出", "收入"),
            !isNew && "income".equals(existing.optString("kind")) ? 1 : 0);
        Spinner accSp = spinner(names(accs),
            isNew ? 0 : selIndex(accs, existing.optLong("account_id")));
        EditText amt = input("金额（元）", isNew ? ""
            : LedgerCore.plainYuan(existing.optLong("amount_cents")), true);
        EditText day = input("每月几号（1-31）",
            isNew ? "1" : "" + existing.optInt("day_of_month", 1), true);
        EditText cat = input("分类", isNew ? "" : existing.optString("category"), false);
        Spinner modeSp = spinner(Arrays.asList("到期自动记账", "到期先提醒我确认"),
            !isNew && !existing.optBoolean("auto") ? 1 : 0);
        CheckBox enabled = checkBox("启用", isNew || existing.optBoolean("enabled", true));
        box.addView(fieldLabel("名称")); box.addView(name);
        box.addView(fieldLabel("类型")); box.addView(kindSp);
        box.addView(fieldLabel("账号")); box.addView(accSp);
        box.addView(fieldLabel("金额（元）")); box.addView(amt);
        box.addView(fieldLabel("每月几号")); box.addView(day);
        box.addView(fieldLabel("分类")); box.addView(cat);
        box.addView(fieldLabel("到期处理")); box.addView(modeSp);
        box.addView(enabled);
        AlertDialog[] holder = new AlertDialog[1];
        if (!isNew) {
            Button delB = ghostBtn("删除这个周期账单", v ->
                styleDialog(new AlertDialog.Builder(this)
                    .setTitle("删除周期账单？")
                    .setMessage("只删周期规则，已记的账目保留")
                    .setPositiveButton("删除", (d, w) -> {
                        int idx = indexOf(recurring(), existing);
                        if (idx >= 0) recurring().remove(idx);
                        if (holder[0] != null) holder[0].dismiss();
                        save(); render(); toast("已删除周期账单");
                    }).setNegativeButton("取消", null).create()));
            delB.setTextColor(RED);
            box.addView(delB);
        }
        ScrollView sv = new ScrollView(this); sv.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle(isNew ? "添加周期账单" : "编辑周期账单").setView(sv)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (name.getText().toString().trim().isEmpty()) { toast("名称不能为空"); return; }
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对，未保存"); return; }
                int dom;
                try { dom = Integer.parseInt(day.getText().toString().trim()); }
                catch (Exception e) { dom = 0; }
                if (dom < 1 || dom > 31) { toast("每月几号要填 1-31"); return; }
                try {
                    JSONObject r = isNew ? new JSONObject() : existing;
                    if (isNew) {
                        r.put("id", nextId(recurring()));
                        r.put("last_posted_ym", "");
                    }
                    r.put("name", name.getText().toString().trim());
                    r.put("kind", kindSp.getSelectedItemPosition() == 1 ? "income" : "expense");
                    r.put("account_id", accs.get(accSp.getSelectedItemPosition()).optLong("id"));
                    r.put("amount_cents", cents);
                    r.put("amount_yuan", cents / 100.0);
                    r.put("day_of_month", dom);
                    r.put("category", cat.getText().toString());
                    r.put("auto", modeSp.getSelectedItemPosition() == 0);
                    r.put("enabled", enabled.isChecked());
                    if (isNew) recurring().put(r);
                    save(); render(); toast("周期账单已保存");
                    recurringChecked = false; checkRecurring();
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null).create();
        holder[0] = dlg;
        styleDialog(dlg);
    }
    String currentYm() { return LedgerCore.currentYm(System.currentTimeMillis()); }
    boolean recurringDue(JSONObject r) {
        return LedgerCore.recurringDue(r, System.currentTimeMillis());
    }
    void postRecurring(JSONObject r) {
        try {
            JSONObject t = new JSONObject();
            t.put("id", nextId(txs()));
            t.put("kind", r.optString("kind", "expense"));
            t.put("account_id", r.optLong("account_id"));
            t.put("to_account_id", JSONObject.NULL);
            t.put("phone_id", JSONObject.NULL);
            t.put("amount_cents", r.optLong("amount_cents"));
            t.put("amount_yuan", r.optLong("amount_cents") / 100.0);
            t.put("category", r.optString("category").isEmpty()
                ? "周期账单" : r.optString("category"));
            t.put("note", "周期账单·" + r.optString("name"));
            t.put("recurring_id", r.optLong("id"));
            t.put("recurring_ym", currentYm());
            long now = System.currentTimeMillis();
            t.put("occurred_at", isoUtc(now));
            t.put("occurred_at_beijing", beijing(now));
            applyTx(t, 1);
            try { txs().put(t); }
            catch (Exception e) { applyTx(t, -1); throw e; }
            r.put("last_posted_ym", currentYm());
        } catch (Exception e) {}
    }
    /** 到期处理：自动的直接记账，确认的弹窗问；每月只记一次（last_posted_ym 防重复） */
    void checkRecurring() {
        if (recurringChecked) return;
        recurringChecked = true;
        List<JSONObject> dueAuto = new ArrayList<>(), dueConfirm = new ArrayList<>();
        for (int i = 0; i < recurring().length(); i++) {
            JSONObject r = recurring().optJSONObject(i);
            if (!recurringDue(r)) continue;
            // 双保险：本月已有该周期账单的账目就不再记
            boolean already = LedgerCore.recurringPosted(txs(), r.optLong("id"), currentYm());
            if (already) {
                try { r.put("last_posted_ym", currentYm()); } catch (Exception e) {}
                continue;
            }
            (r.optBoolean("auto") ? dueAuto : dueConfirm).add(r);
        }
        if (!dueAuto.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (JSONObject r : dueAuto) {
                postRecurring(r);
                if (names.length() > 0) names.append("、");
                names.append(r.optString("name"));
            }
            save(); render();
            toast("周期账单已自动记账：" + names);
        }
        confirmRecurringQueue(dueConfirm, 0);
    }
    void confirmRecurringQueue(List<JSONObject> queue, int idx) {
        if (idx >= queue.size()) return;
        JSONObject r = queue.get(idx);
        boolean inc = "income".equals(r.optString("kind"));
        styleDialog(new AlertDialog.Builder(this)
            .setTitle("周期账单到期")
            .setMessage("「" + r.optString("name") + "」" + (inc ? "收入 " : "支出 ")
                + yuan(r.optLong("amount_cents")) + "，账号 "
                + accountName(r.optLong("account_id")) + "。现在记账吗？")
            .setPositiveButton("记账", (d, w) -> {
                postRecurring(r); save(); render();
                confirmRecurringQueue(queue, idx + 1);
            })
            .setNegativeButton("本月跳过", (d, w) -> {
                try { r.put("last_posted_ym", currentYm()); } catch (Exception e) {}
                save(); render();
                confirmRecurringQueue(queue, idx + 1);
            })
            .setNeutralButton("稍后再说", (d, w) ->
                confirmRecurringQueue(queue, idx + 1))
            .create());
    }

    // ---------- 账号 ----------
    void renderAccounts() {
        content.addView(btn("一键补齐常用账号", v -> addCommon()));
        content.addView(ghostBtn("＋ 添加账号", v -> dialogAccount(null)));
        LinearLayout c = card();
        c.addView(sectionTitle("我的账号"));
        c.addView(tv("同类账号已折叠分组，点组标题展开/收起；点账号可编辑、归档或删除", 12, FAINT, false));
        if (accounts().length() == 0)
            c.addView(emptyState("▦", "还没有账号\n一键补齐微信/支付宝/储蓄卡/花呗/白条/信用卡"));
        else addGroupedAccounts(c, true, "accounts");
        content.addView(c);
    }
    void addCommon() {
        String[][] common = {
            {"微信余额","balance","微信"},{"支付宝余额","balance","支付宝"},
            {"储蓄卡","balance","储蓄卡"},{"现金","balance","现金"},
            {"花呗","credit","花呗"},{"京东白条","credit","白条"},{"信用卡","credit","信用卡"}};
        int added = 0;
        for (String[] cm : common) {
            boolean exists = false;
            for (int i = 0; i < accounts().length(); i++)
                if (cm[0].equals(accounts().optJSONObject(i).optString("name"))) exists = true;
            if (!exists) { accounts().put(newAccount(cm[0], cm[1], cm[2])); added++; }
        }
        save(); render(); toast(added > 0 ? "已添加 " + added + " 个账号，点账号改金额" : "常用账号都已存在");
    }
    JSONObject newAccount(String name, String kind, String subtype) {
        JSONObject a = new JSONObject();
        try {
            a.put("id", nextId(accounts()));
            a.put("name", name); a.put("kind", kind);
            a.put("kind_label", "credit".equals(kind) ? "信用账号" : "余额账号");
            a.put("subtype", subtype); a.put("note", "");
            a.put("archived", false); a.put("sort_order", 0);
            a.put("balance_cents", 0); a.put("balance_yuan", 0);
            a.put("owed_cents", 0); a.put("owed_yuan", 0);
            a.put("credit_limit_cents", 0); a.put("credit_limit_yuan", 0);
            a.put("statement_day", JSONObject.NULL);
            a.put("repayment_day", JSONObject.NULL);
        } catch (Exception e) {}
        return a;
    }

    // ---------- 话费 ----------
    void renderPhones() {
        content.addView(btn("＋ 添加手机号", v -> dialogPhone(null)));
        if (phones().length() > 0) {
            LinearLayout tc = card();
            tc.addView(tv("全部手机号累计免费领话费", 12, MUTED, false));
            TextView tvv = tv(yuan(LedgerCore.freeTopupTotal(txs(), -1)), 22, RED, true);
            tvv.setPadding(0, dp(4), 0, 0);
            tc.addView(tvv);
            content.addView(tc);
        }
        if (phones().length() == 0) {
            LinearLayout c = card();
            c.addView(emptyState("☎", "还没有手机号\n添加后可记话费余额、月租和每月扣费"));
            content.addView(c);
        }
        for (Map.Entry<String, List<JSONObject>> e : groupedPhonesSorted().entrySet()) {
            String carrier = e.getKey();
            List<JSONObject> list = e.getValue();
            long balSum = 0;
            for (JSONObject p : list) balSum += p.optLong("balance_cents");
            boolean open = groupOpen("phones", carrier, list.size() == 1);
            LinearLayout hc = card();
            hc.setPadding(dp(18), dp(2), dp(18), dp(2));
            hc.addView(groupHeader(carrier, list.size(),
                "话费 " + yuan(balSum), TEXT, open,
                v -> toggleGroup("phones", carrier, !open)));
            content.addView(hc);
            if (!open) continue;
            for (JSONObject p : list) content.addView(phoneCard(p));
        }
    }
    LinearLayout phoneCard(JSONObject p) {
            LinearLayout c = card();
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(avatar(p.optString("label").isEmpty()
                ? p.optString("number") : p.optString("label")));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(tv(phoneLabel(p.optLong("id")), 16, TEXT, true));
            String meta = phoneCarrier(p) + "　"
                + "月租 " + yuan(p.optLong("monthly_fee_cents"))
                + (p.isNull("billing_day") ? "" : "　每月 " + p.optInt("billing_day") + " 号扣费");
            TextView mt = tv(meta, 12, MUTED, false);
            mt.setPadding(0, dp(3), 0, 0);
            mid.addView(mt);
            head.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            boolean warn = p.optLong("monthly_fee_cents") > 0
                && p.optLong("balance_cents") < p.optLong("monthly_fee_cents");
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            right.addView(tv("话费余额", 11, MUTED, false));
            TextView bal = tv(yuan(p.optLong("balance_cents")), 18, warn ? RED : TEXT, true);
            bal.setPadding(0, dp(2), 0, 0);
            right.addView(bal);
            head.addView(right);
            c.addView(head);
            boolean[] fw = new boolean[1];
            String fc = phoneForecastText(p, fw);
            if (!fc.isEmpty()) {
                TextView w = tv(fc, 12, fw[0] ? RED : MUTED, fw[0]);
                w.setBackground(round(fw[0] ? 0xFFFBE9E9 : BG, 10, 0));
                w.setPadding(dp(10), dp(7), dp(10), dp(7));
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
                wlp.topMargin = dp(12);
                w.setLayoutParams(wlp);
                c.addView(w);
            }
            long topSum = 0, freeSum = 0, dedSum = 0, paidSum = 0;
            List<String> histLines = new ArrayList<>();
            for (JSONObject t : LedgerCore.sortTxsDesc(txs())) {
                if (t.isNull("phone_id") || t.optLong("phone_id") != p.optLong("id")) continue;
                if ("expense".equals(t.optString("kind"))) {
                    topSum += LedgerCore.creditedCents(t);
                    if (isFreeTopup(t)) {
                        freeSum += LedgerCore.creditedCents(t);
                        histLines.add("免费活动充值 " + yuan(LedgerCore.creditedCents(t))
                            + "（活动赠送）　" + LedgerCore.beijingSmart(parseIso(t.optString("occurred_at")), System.currentTimeMillis()));
                    } else {
                        paidSum += t.optLong("amount_cents");
                        String discTxt = "";
                        if (LedgerCore.hasDiscountTopup(t)) {
                            long disc = LedgerCore.discountCents(t);
                            discTxt = "，实付 " + yuan(t.optLong("amount_cents"))
                                + (disc > 0 ? "，优惠 " + yuan(disc)
                                    : disc < 0 ? "，多付 " + yuan(-disc) : "");
                        }
                        histLines.add("充值到账 " + yuan(LedgerCore.creditedCents(t))
                            + "（" + accountName(t.optLong("account_id")) + discTxt + "）　"
                            + LedgerCore.beijingSmart(parseIso(t.optString("occurred_at")), System.currentTimeMillis()));
                    }
                } else if ("phone_deduction".equals(t.optString("kind"))) {
                    dedSum += t.optLong("amount_cents");
                    histLines.add("扣费 " + yuan(t.optLong("amount_cents"))
                        + "　" + LedgerCore.beijingSmart(parseIso(t.optString("occurred_at")), System.currentTimeMillis()));
                }
            }
            TextView freeTv = tv("累计免费领话费 " + yuan(freeSum), 14, RED, true);
            freeTv.setPadding(0, dp(12), 0, 0);
            c.addView(freeTv);
            TextView sum = tv("累计充值到账 " + yuan(topSum)
                + "　·　累计实付 " + yuan(paidSum)
                + "　·　累计扣费 " + yuan(dedSum),
                12, MUTED, false);
            sum.setPadding(0, dp(4), 0, 0);
            c.addView(sum);
            if (!histLines.isEmpty()) {
                // 充值/扣费记录默认折叠只显最近3条，展开状态按手机号记住
                boolean histOpen = groupOpen("phone_hist",
                    String.valueOf(p.optLong("id")), false);
                int show = histOpen ? histLines.size()
                    : Math.min(3, histLines.size());
                TextView h = tv(String.join("\n", histLines.subList(0, show)),
                    13, TEXT, false);
                h.setLineSpacing(dp(4), 1f);
                h.setBackground(round(BG, 12, 0));
                h.setPadding(dp(12), dp(10), dp(12), dp(10));
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
                hlp.topMargin = dp(10);
                h.setLayoutParams(hlp);
                c.addView(h);
                if (histLines.size() > 3) {
                    Button hb = smallBtn(histOpen
                            ? "收起 ▴"
                            : "展开全部（共" + histLines.size() + "条） ▾",
                        false, v -> toggleGroup("phone_hist",
                            String.valueOf(p.optLong("id")), !histOpen));
                    LinearLayout.LayoutParams hblp =
                        new LinearLayout.LayoutParams(-1, dp(44));
                    hblp.topMargin = dp(8);
                    hb.setLayoutParams(hblp);
                    c.addView(hb);
                }
            }
            LinearLayout row = new LinearLayout(this);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(14);
            row.setLayoutParams(rlp);
            row.addView(smallBtn("充值", true, v -> dialogTopup(p)));
            row.addView(smallBtn("记本月扣费", false, v -> dialogDeduct(p)));
            Button b3 = smallBtn("编辑/删除", false, v -> dialogPhone(p));
            ((LinearLayout.LayoutParams) b3.getLayoutParams()).rightMargin = 0;
            row.addView(b3);
            c.addView(row);
            return c;
    }

    // ---------- 备份 ----------
    void renderBackup() {
        LinearLayout c = card();
        c.addView(sectionTitle("备份与迁移"));
        TextView desc = tv("JSON 备份与 Muse 空间「记账本」格式完全相同（format_version=1），"
            + "空间导出的文件可直接导入本 App，本 App 导出的也能导回空间，换软件不丢账。"
            + "周期账单规则在备份里；账目照片文件存手机本地、不进 JSON，换机后照片不在、账目不受影响。",
            13, MUTED, false);
        desc.setLineSpacing(dp(4), 1f);
        c.addView(desc);
        long lastExp = getSharedPreferences("meta", MODE_PRIVATE).getLong("last_export", 0);
        String expMsg = lastExp == 0
            ? (txs().length() > 0 ? "⚠ 还从没导出过备份，建议现在导出一份存好" : "还没有导出过备份")
            : "上次导出：" + dateText(lastExp)
                + (System.currentTimeMillis() - lastExp > 30L * 86400000
                    ? "（超过 30 天，建议重新导出）" : "");
        TextView expTv = tv(expMsg, 12, lastExp == 0 && txs().length() > 0 ? RED : MUTED, false);
        expTv.setPadding(0, dp(10), 0, 0);
        c.addView(expTv);
        LinearLayout stats = new LinearLayout(this);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.topMargin = dp(14);
        stats.setLayoutParams(slp);
        String[][] cells = {{"账号", accounts().length() + " 个"},
            {"手机号", phones().length() + " 个"}, {"账目", txs().length() + " 笔"}};
        for (int i = 0; i < cells.length; i++) {
            LinearLayout m = new LinearLayout(this);
            m.setOrientation(LinearLayout.VERTICAL);
            m.setGravity(Gravity.CENTER);
            m.setBackground(round(BG, 12, 0));
            m.setPadding(dp(10), dp(14), dp(10), dp(14));
            TextView num = tv(cells[i][1], 18, TEXT, true);
            num.setGravity(Gravity.CENTER);
            num.setSingleLine(true);
            m.addView(num, new LinearLayout.LayoutParams(-1, -2));
            TextView lb = tv(cells[i][0], 11, MUTED, false);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, dp(4), 0, 0);
            m.addView(lb, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(84), 1);
            if (i < cells.length - 1) lp.rightMargin = dp(10);
            m.setLayoutParams(lp);
            stats.addView(m);
        }
        c.addView(stats);
        content.addView(c);
        content.addView(btn("导出 JSON 全量备份", v -> pickCreate("记账本备份_" + backupStamp(System.currentTimeMillis()) + ".json", "application/json", REQ_EXPORT_JSON)));
        content.addView(ghostBtn("导出 CSV 账目（Excel 可开）", v -> pickCreate("记账本账目_" + backupStamp(System.currentTimeMillis()) + ".csv", "text/csv", REQ_EXPORT_CSV)));
        content.addView(ghostBtn("导入 JSON 备份（覆盖现有数据）", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, REQ_IMPORT);
        }));
        content.addView(settingsCard());
    }
    void pickCreate(String name, String type, int req) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType(type); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(i, req);
    }
    String exportJson() throws Exception {
        return LedgerCore.buildExport(data, System.currentTimeMillis()).toString(2);
    }
    String exportCsv() {
        StringBuilder s = new StringBuilder("﻿时间(北京),类型,账号,对方账号,手机号,分类,金额(元),手续费(元),到账话费(元),优惠(元),备注\n");
        String[] kinds = {"expense","income","repayment","phone_deduction","transfer"};
        String[] labels = {"支出","收入","还款","话费扣费","转账"};
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            String label = t.optString("kind");
            for (int k = 0; k < kinds.length; k++) if (kinds[k].equals(label)) label = labels[k];
            if (isFreeTopup(t)) label = "免费活动充值";
            s.append(csv(LedgerCore.beijingSmart(parseIso(t.optString("occurred_at")), System.currentTimeMillis()))).append(',')
             .append(label).append(',')
             .append(isFreeTopup(t) ? "" : csv(accountName(t.optLong("account_id")))).append(',')
             .append(t.isNull("to_account_id") ? "" : csv(accountName(t.optLong("to_account_id")))).append(',')
             .append(t.isNull("phone_id") ? "" : csv(phoneLabel(t.optLong("phone_id")))).append(',')
             .append(csv(t.optString("category"))).append(',')
             .append(LedgerCore.plainYuan(t.optLong("amount_cents"))).append(',')
             .append("transfer".equals(t.optString("kind"))
                 ? LedgerCore.plainYuan(Math.max(0, t.optLong("fee_cents"))) : "")
             .append(',')
             .append(!t.isNull("phone_id") && "expense".equals(t.optString("kind"))
                 ? LedgerCore.plainYuan(LedgerCore.creditedCents(t)) : "")
             .append(',')
             .append(LedgerCore.hasDiscountTopup(t)
                 ? LedgerCore.plainYuan(LedgerCore.discountCents(t)) : "")
             .append(',')
             .append(csv(t.optString("note"))).append('\n');
        }
        return s.toString();
    }
    String csv(String v) { return LedgerCore.csvCell(v); }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        Uri uri = d.getData();
        try {
            if (req == REQ_PHOTO) {
                String fn = savePhotoCopy(uri);
                if (fn == null) { toast("照片保存失败"); return; }
                if (photoTargetTx != null) {
                    photoTargetTx.put("attachment", fn);
                    save(); render();
                } else pendingPhoto = fn;
                refreshPhotoPreview(fn);
                toast("照片已添加");
            } else if (req == REQ_EXPORT_JSON || req == REQ_EXPORT_CSV) {
                String text = req == REQ_EXPORT_JSON ? exportJson() : exportCsv();
                try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                    o.write(text.getBytes(StandardCharsets.UTF_8));
                }
                if (req == REQ_EXPORT_JSON)
                    getSharedPreferences("meta", MODE_PRIVATE).edit()
                        .putLong("last_export", System.currentTimeMillis()).apply();
                toast("导出成功");
            } else if (req == REQ_IMPORT) {
                String text = new String(readAll(getContentResolver().openInputStream(uri)),
                    StandardCharsets.UTF_8);
                JSONObject o = new JSONObject(text);
                JSONObject cleaned = LedgerCore.sanitizeBackup(o);
                if (cleaned == null) {
                    toast("不是记账本备份文件，未导入"); return;
                }
                styleDialog(new AlertDialog.Builder(this).setTitle("导入备份？")
                    .setMessage("将覆盖现有数据：账号 " + o.optJSONArray("accounts").length()
                        + " 个，手机号 " + o.optJSONArray("phones").length()
                        + " 个，账目 " + o.optJSONArray("transactions").length() + " 笔"
                        + (o.optJSONArray("recurring_bills") == null ? ""
                            : "，周期账单 " + o.optJSONArray("recurring_bills").length() + " 个")
                        + "\n账目照片文件不在备份里，导入后照片不显示，账目不受影响")
                    .setPositiveButton("覆盖导入", (dlg, w) -> {
                        try {
                            data = cleaned; recurringChecked = false;
                            save(); render(); toast("导入成功");
                        } catch (Exception e) { toast("导入失败"); }
                    }).setNegativeButton("取消", null).create());
            }
        } catch (Exception e) { toast("操作失败：" + e.getMessage()); }
    }

    // ---------- 编辑/删除 ----------
    void insertAt(JSONArray a, int idx, JSONObject o) {
        List<JSONObject> items = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) items.add(a.optJSONObject(i));
        items.add(Math.max(0, Math.min(idx, items.size())), o);
        while (a.length() > 0) a.remove(0);
        for (JSONObject it : items) a.put(it);
    }
    int indexOf(JSONArray a, JSONObject o) {
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) == o) return i;
        return -1;
    }
    void confirmDeleteAccount(JSONObject a, AlertDialog parent) {
        int related = 0;
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            if (t.optLong("account_id") == a.optLong("id")
                    || (!t.isNull("to_account_id") && t.optLong("to_account_id") == a.optLong("id")))
                related++;
        }
        String msg = "删除后该账号的余额/欠款不再计入总资产。"
            + (related > 0 ? "\n关联的 " + related + " 笔账目会保留，账号显示为「已删账号」，之后删那些账目也不会再影响其他账号。"
                           : "\n没有关联账目。")
            + "\n只想暂时隐藏可以选「归档」。";
        styleDialog(new AlertDialog.Builder(this).setTitle("删除账号「" + a.optString("name") + "」？")
            .setMessage(msg)
            .setPositiveButton("删除", (d, w) -> {
                int idx = indexOf(accounts(), a);
                if (idx >= 0) accounts().remove(idx);
                if (parent != null) parent.dismiss();
                save(); render();
                showUndo("已删除账号「" + a.optString("name") + "」", () -> {
                    insertAt(accounts(), idx, a);
                    save(); render();
                });
            }).setNegativeButton("取消", null).create());
    }
    void confirmDeletePhone(JSONObject p, AlertDialog parent) {
        int related = 0;
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            if (!t.isNull("phone_id") && t.optLong("phone_id") == p.optLong("id")) related++;
        }
        styleDialog(new AlertDialog.Builder(this)
            .setTitle("删除手机号 " + phoneLabel(p.optLong("id")) + "？")
            .setMessage(related > 0
                ? "关联的 " + related + " 条充值/扣费记录会保留，显示为「已删号码」。"
                : "没有关联的充值/扣费记录。")
            .setPositiveButton("删除", (d, w) -> {
                int idx = indexOf(phones(), p);
                if (idx >= 0) phones().remove(idx);
                if (parent != null) parent.dismiss();
                save(); render();
                showUndo("已删除手机号", () -> {
                    insertAt(phones(), idx, p);
                    save(); render();
                });
            }).setNegativeButton("取消", null).create());
    }
    List<JSONObject> allAccounts(String kindFilter) {
        List<JSONObject> r = new ArrayList<>();
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (kindFilter != null && !kindFilter.equals(a.optString("kind"))) continue;
            r.add(a);
        }
        Collections.sort(r, (x, y) -> {
            boolean ax = x.optBoolean("archived"), ay = y.optBoolean("archived");
            if (ax != ay) return ax ? 1 : -1;
            int d = Long.compare(accountNet(y), accountNet(x));
            return d != 0 ? d : x.optString("name").compareTo(y.optString("name"));
        });
        return r;
    }
    List<String> namesWithArchived(List<JSONObject> list) {
        List<String> r = new ArrayList<>();
        for (JSONObject a : list)
            r.add(a.optString("name") + (a.optBoolean("archived") ? "（已归档）" : ""));
        return r;
    }
    int selIndex(List<JSONObject> list, long id) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).optLong("id") == id) return i;
        return 0;
    }
    String dateText(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return f.format(new Date(ms));
    }
    long parseDateText(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
            f.setLenient(false);
            f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            return f.parse(s.trim()).getTime();
        } catch (Exception e) { return -1; }
    }
    void dialogTxEdit(JSONObject t) {
        String kind = t.optString("kind");
        boolean isTopup = "expense".equals(kind) && !t.isNull("phone_id");
        LinearLayout box = formBox();
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        Spinner kindSp = null, accSp = null, toSp = null, phoneSp = null;
        CheckBox freeCb = null, discCb = null;
        List<JSONObject> accs = allAccounts(null);
        List<JSONObject> fromAccs = allAccounts("balance");
        List<JSONObject> toAccs = allAccounts("credit");
        List<JSONObject> phs = new ArrayList<>();
        for (int i = 0; i < phones().length(); i++) phs.add(phones().optJSONObject(i));
        sortPhonesDesc(phs);
        List<String> phNames = new ArrayList<>();
        for (JSONObject p : phs) phNames.add(phoneLabel(p.optLong("id")));
        String title;
        EditText feeInput = null;
        if ("transfer".equals(kind)) {
            title = "编辑转账";
            accSp = spinner(namesWithArchived(accs), selIndex(accs, t.optLong("account_id")));
            toSp = spinner(namesWithArchived(accs),
                selIndex(accs, t.isNull("to_account_id") ? -1 : t.optLong("to_account_id")));
            box.addView(fieldLabel("转出账号（扣转账金额）")); box.addView(accSp);
            box.addView(fieldLabel("转入账号（到账金额-手续费）")); box.addView(toSp);
        } else if ("repayment".equals(kind)) {
            title = "编辑还款";
            accSp = spinner(namesWithArchived(fromAccs), selIndex(fromAccs, t.optLong("account_id")));
            toSp = spinner(namesWithArchived(toAccs),
                selIndex(toAccs, t.isNull("to_account_id") ? -1 : t.optLong("to_account_id")));
            box.addView(fieldLabel("从余额账号")); box.addView(accSp);
            box.addView(fieldLabel("还到信用账号")); box.addView(toSp);
        } else if ("phone_deduction".equals(kind)) {
            title = "编辑话费扣费";
            phoneSp = spinner(phNames, selIndex(phs, t.optLong("phone_id")));
            box.addView(fieldLabel("手机号")); box.addView(phoneSp);
        } else if (isTopup) {
            title = isFreeTopup(t) ? "编辑免费活动充值" : "编辑充话费";
            freeCb = checkBox("免费活动充值（运营商赠送，不花钱）", isFreeTopup(t));
            discCb = checkBox("充值有优惠（实付和到账不一样）",
                LedgerCore.hasDiscountTopup(t));
            accSp = spinner(namesWithArchived(accs), selIndex(accs, t.optLong("account_id")));
            phoneSp = spinner(phNames, selIndex(phs, t.optLong("phone_id")));
            box.addView(freeCb);
            box.addView(discCb);
            box.addView(fieldLabel("付款账号")); box.addView(accSp);
            box.addView(fieldLabel("充到手机号")); box.addView(phoneSp);
            final Spinner fAccSp = accSp;
            final CheckBox fDiscCb = discCb;
            freeCb.setOnCheckedChangeListener((b, on) -> {
                fAccSp.setEnabled(!on);
                fAccSp.setAlpha(on ? 0.4f : 1f);
                fDiscCb.setEnabled(!on);
                if (on) fDiscCb.setChecked(false);
            });
            if (isFreeTopup(t)) {
                accSp.setEnabled(false); accSp.setAlpha(0.4f);
                discCb.setEnabled(false);
            }
        } else {
            title = "编辑账目";
            kindSp = spinner(Arrays.asList("支出", "收入"), "income".equals(kind) ? 1 : 0);
            accSp = spinner(namesWithArchived(accs), selIndex(accs, t.optLong("account_id")));
            box.addView(fieldLabel("类型")); box.addView(kindSp);
            box.addView(fieldLabel("账号")); box.addView(accSp);
        }
        EditText amt = input("金额（元）",
            LedgerCore.plainYuan(t.optLong("amount_cents")), true);
        EditText cat = input("分类", t.optString("category"), false);
        EditText note = input("备注", t.optString("note"), false);
        box.addView(fieldLabel(isTopup ? "金额（元，优惠时填实付）" : "金额（元）"));
        box.addView(amt);
        EditText creditedInput = null;
        if (isTopup) {
            creditedInput = input("到账金额（元）",
                LedgerCore.plainYuan(LedgerCore.creditedCents(t)), true);
            TextView cl = fieldLabel("到账金额（元，话费实际到账，如充10到账12填12、充10只需9填10）");
            box.addView(cl); box.addView(creditedInput);
            final EditText fCred = creditedInput;
            final TextView fCl = cl;
            boolean discOn = discCb != null && discCb.isChecked();
            fCred.setVisibility(discOn ? View.VISIBLE : View.GONE);
            fCl.setVisibility(discOn ? View.VISIBLE : View.GONE);
            if (discCb != null) discCb.setOnCheckedChangeListener((b, on) -> {
                fCred.setVisibility(on ? View.VISIBLE : View.GONE);
                fCl.setVisibility(on ? View.VISIBLE : View.GONE);
            });
        }
                if ("transfer".equals(kind)) {
            feeInput = input("手续费（元）",
                LedgerCore.plainYuan(Math.max(0, t.optLong("fee_cents"))), true);
            TextView fl = fieldLabel("手续费（元，从金额里扣，手动填）");
            box.addView(fl); box.addView(feeInput);
        }
        box.addView(fieldLabel("分类")); box.addView(cat);
        box.addView(fieldLabel("备注")); box.addView(note);
        long[] when = addTimeField(box, parseIso(t.optString("occurred_at")));
        final EditText fFee = feeInput;
        final Spinner fKind = kindSp, fAcc = accSp, fTo = toSp, fPhone = phoneSp;
        final CheckBox fFree = freeCb, fDisc = discCb;
        final EditText fCredited = creditedInput;
        addPhotoSection(box, t);
        AlertDialog[] holder = new AlertDialog[1];
        Button del = ghostBtn("删除这笔账", v -> styleDialog(new AlertDialog.Builder(this)
            .setTitle("删除这笔账？").setMessage("余额/欠款/话费影响会撤销，删除后可撤销恢复")
            .setPositiveButton("删除", (d, w) -> {
                try {
                    int idx = indexOf(txs(), t);
                    applyTx(t, -1);
                    if (idx >= 0) txs().remove(idx);
                    if (holder[0] != null) holder[0].dismiss();
                    save(); render();
                    showUndo("已删除一笔账", () -> {
                        insertAt(txs(), idx, t);
                        try { applyTx(t, 1); } catch (Exception e) {}
                        save(); render();
                    });
                } catch (Exception e) { toast("删除失败"); }
            }).setNegativeButton("取消", null).create()));
        del.setTextColor(RED);
        box.addView(del);
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对，未保存"); return; }
                long ms = when[0];
                if (ms <= 0) { toast("时间不对，未保存"); return; }
                if (isTopup && fFree != null && !fFree.isChecked() && accs.isEmpty()) {
                    toast("没有付款账号，未保存"); return;
                }
                long creditedCents = 0;
                if (isTopup && fDisc != null && fDisc.isChecked()
                        && (fFree == null || !fFree.isChecked())) {
                    creditedCents = parseCents(fCredited.getText().toString());
                    if (creditedCents == Long.MIN_VALUE || creditedCents <= 0) {
                        toast("到账金额不对，未保存"); return;
                    }
                }
                final long fCreditedCents = creditedCents;
                long feeCents = 0;
                if ("transfer".equals(kind)) {
                    String feeText = fFee.getText().toString().trim();
                    feeCents = feeText.isEmpty() ? 0 : parseCents(feeText);
                    if (feeCents == Long.MIN_VALUE || feeCents < 0) {
                        toast("手续费不对，未保存"); return;
                    }
                    if (feeCents >= cents) {
                        toast("手续费必须小于转账金额，未保存"); return;
                    }
                    if (accs.size() < 2) { toast("账号已被删除，未保存"); return; }
                    if (accs.get(fAcc.getSelectedItemPosition()).optLong("id")
                            == accs.get(fTo.getSelectedItemPosition()).optLong("id")) {
                        toast("转出和转入不能是同一个账号，未保存"); return;
                    }
                }
                // 先校验下拉列表非空，再撤销旧影响，避免撤销后取不到新账号把账改坏
                if (("repayment".equals(kind) && (fromAccs.isEmpty() || toAccs.isEmpty()))
                        || ("phone_deduction".equals(kind) && phs.isEmpty())
                        || (isTopup && phs.isEmpty())
                        || (!"repayment".equals(kind) && !"phone_deduction".equals(kind)
                            && !isTopup && accs.isEmpty())) {
                    toast("账号/号码已被删除，未保存"); return;
                }
                try {
                    applyTx(t, -1); // 先撤销旧影响
                    if (fKind != null) t.put("kind",
                        fKind.getSelectedItemPosition() == 0 ? "expense" : "income");
                    if ("transfer".equals(kind)) {
                        t.put("account_id", accs.get(fAcc.getSelectedItemPosition()).optLong("id"));
                        t.put("to_account_id", accs.get(fTo.getSelectedItemPosition()).optLong("id"));
                        if (feeCents > 0) {
                            t.put("fee_cents", feeCents);
                            t.put("fee_yuan", feeCents / 100.0);
                        } else { t.remove("fee_cents"); t.remove("fee_yuan"); }
                    } else if ("repayment".equals(kind)) {
                        t.put("account_id", fromAccs.get(fAcc.getSelectedItemPosition()).optLong("id"));
                        t.put("to_account_id", toAccs.get(fTo.getSelectedItemPosition()).optLong("id"));
                    } else if ("phone_deduction".equals(kind)) {
                        t.put("phone_id", phs.get(fPhone.getSelectedItemPosition()).optLong("id"));
                    } else if (isTopup) {
                        boolean free = fFree != null && fFree.isChecked();
                        if (free) t.put("free_topup", true); else t.remove("free_topup");
                        if (!free && fCreditedCents > 0) {
                            t.put("credited_cents", fCreditedCents);
                            t.put("credited_yuan", fCreditedCents / 100.0);
                        } else { t.remove("credited_cents"); t.remove("credited_yuan"); }
                        t.put("account_id", free ? 0
                            : accs.get(fAcc.getSelectedItemPosition()).optLong("id"));
                        t.put("phone_id", phs.get(fPhone.getSelectedItemPosition()).optLong("id"));
                    } else {
                        t.put("account_id", accs.get(fAcc.getSelectedItemPosition()).optLong("id"));
                    }
                    t.put("amount_cents", cents);
                    t.put("amount_yuan", cents / 100.0);
                    t.put("category", cat.getText().toString());
                    if (isTopup && isFreeTopup(t)
                            && (t.optString("category").isEmpty()
                                || "话费充值".equals(t.optString("category"))))
                        t.put("category", "免费活动充值");
                    t.put("note", note.getText().toString());
                    t.put("occurred_at", isoUtc(ms));
                    t.put("occurred_at_beijing", LedgerCore.beijingSmart(ms, System.currentTimeMillis()));
                    applyTx(t, 1); // 再应用新影响
                    save(); render(); toast("已保存，余额已校正");
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null).create();
        holder[0] = dlg;
        styleDialog(dlg);
    }

    // ---------- 账目照片附件（存应用私有目录，不进 JSON 备份） ----------
    File attachmentsDir() {
        File dir = new File(getFilesDir(), "attachments");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }
    /** 选图后复制进私有目录并压缩到最长边 1600px，返回文件名 */
    String savePhotoCopy(Uri uri) {
        try {
            byte[] raw = readAll(getContentResolver().openInputStream(uri));
            Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            String fn = "tx_" + System.currentTimeMillis() + ".jpg";
            File out = new File(attachmentsDir(), fn);
            try (FileOutputStream o = new FileOutputStream(out)) {
                if (bmp == null) { o.write(raw); }
                else {
                    int max = Math.max(bmp.getWidth(), bmp.getHeight());
                    if (max > 1600) {
                        float k = 1600f / max;
                        bmp = Bitmap.createScaledBitmap(bmp,
                            Math.round(bmp.getWidth() * k),
                            Math.round(bmp.getHeight() * k), true);
                    }
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, o);
                }
            }
            return fn;
        } catch (Exception e) { return null; }
    }
    Bitmap loadPhoto(String fn) {
        if (fn == null || fn.isEmpty()) return null;
        File f = new File(attachmentsDir(), fn);
        if (!f.exists()) return null;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = 2;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opt);
    }
    void pickPhoto(JSONObject targetTx) {
        photoTargetTx = targetTx;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_PHOTO);
    }
    void refreshPhotoPreview(String fn) {
        if (photoPreview == null) return;
        Bitmap bmp = loadPhoto(fn);
        if (bmp != null) {
            photoPreview.setImageBitmap(bmp);
            photoPreview.setVisibility(View.VISIBLE);
            if (photoHint != null) photoHint.setText("📷 已附照片，点图看大图");
        } else if (photoHint != null) {
            photoHint.setText(fn == null || fn.isEmpty()
                ? "还没有照片" : "照片文件不在这台手机（备份不含照片）");
        }
    }
    /** 照片区块：预览图 + 添加/更换/删除按钮，targetTx 为空表示新记账 */
    void addPhotoSection(LinearLayout box, JSONObject targetTx) {
        String fn = targetTx == null ? pendingPhoto : targetTx.optString("attachment");
        box.addView(fieldLabel("照片附件（小票/发票，存手机本地）"));
        photoHint = tv("", 12, MUTED, false);
        box.addView(photoHint);
        photoPreview = new ImageView(this);
        photoPreview.setAdjustViewBounds(true);
        photoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoPreview.setBackground(round(BG, 12, LINE));
        LinearLayout.LayoutParams iplp = new LinearLayout.LayoutParams(-1, dp(180));
        iplp.topMargin = dp(6); iplp.bottomMargin = dp(6);
        photoPreview.setLayoutParams(iplp);
        photoPreview.setVisibility(View.GONE);
        photoPreview.setOnClickListener(v -> {
            String cur = targetTx == null ? pendingPhoto : targetTx.optString("attachment");
            Bitmap bmp = loadPhoto(cur);
            if (bmp == null) return;
            ImageView big = new ImageView(this);
            big.setImageBitmap(bmp);
            big.setAdjustViewBounds(true);
            styleDialog(new AlertDialog.Builder(this).setTitle("账目照片")
                .setView(big).setPositiveButton("关闭", null).create());
        });
        box.addView(photoPreview);
        LinearLayout row = new LinearLayout(this);
        Button pick = smallBtn(fn == null || fn.isEmpty() ? "添加照片" : "更换照片",
            false, v -> pickPhoto(targetTx));
        row.addView(pick);
        Button del = smallBtn("删除照片", false, v -> {
            try {
                if (targetTx != null) {
                    String old = targetTx.optString("attachment");
                    targetTx.remove("attachment");
                    if (!old.isEmpty()) new File(attachmentsDir(), old).delete();
                    save(); render();
                } else {
                    if (pendingPhoto != null)
                        new File(attachmentsDir(), pendingPhoto).delete();
                    pendingPhoto = null;
                }
            } catch (Exception e) {}
            if (photoPreview != null) photoPreview.setVisibility(View.GONE);
            refreshPhotoPreview(null);
            toast("照片已删除");
        });
        del.setTextColor(RED);
        ((LinearLayout.LayoutParams) del.getLayoutParams()).rightMargin = 0;
        row.addView(del);
        box.addView(row);
        refreshPhotoPreview(fn);
    }

    // ---------- 对话框 ----------
    EditText input(String hint, String val, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(val);
        e.setTextSize(15); e.setTextColor(TEXT);
        e.setHintTextColor(FAINT);
        e.setBackground(round(BG, 12, LINE));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6); lp.bottomMargin = dp(6);
        e.setLayoutParams(lp);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER
            | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }
    Spinner spinner(List<String> items, int sel) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setBackground(round(BG, 12, LINE));
        s.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.topMargin = dp(6); lp.bottomMargin = dp(6);
        s.setLayoutParams(lp);
        if (sel >= 0 && sel < items.size()) s.setSelection(sel);
        return s;
    }
    LinearLayout formBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));
        return box;
    }
    TextView fieldLabel(String s) {
        TextView t = tv(s, 12, MUTED, true);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }
    List<JSONObject> activeAccounts(String kindFilter) {
        List<JSONObject> r = new ArrayList<>();
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (a.optBoolean("archived")) continue;
            if (kindFilter != null && !kindFilter.equals(a.optString("kind"))) continue;
            r.add(a);
        }
        sortAccountsDesc(r);
        return r;
    }
    List<String> names(List<JSONObject> list) {
        List<String> r = new ArrayList<>();
        for (JSONObject a : list) r.add(a.optString("name"));
        return r;
    }
    /** 时间选择行：按钮显示所选日期时分，点开先选日期再选时间；返回 holder[0]=所选 ms。 */
    long[] addTimeField(LinearLayout box, long initialMs) {
        long[] sel = {initialMs > 0 ? initialMs : System.currentTimeMillis()};
        box.addView(fieldLabel("时间（北京时间，可改成过去任意时间）"));
        Button b = ghostBtn("", null);
        Runnable refresh = () -> b.setText("🕐 " + LedgerCore.dateTimeText(sel[0])
            + "　点此修改");
        refresh.run();
        b.setOnClickListener(v -> {
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            c.setTimeInMillis(sel[0]);
            new DatePickerDialog(this, (dv, y, mo, d) -> {
                new TimePickerDialog(this, (tv2, h, mi) -> {
                    Calendar nc = Calendar.getInstance(
                        TimeZone.getTimeZone("Asia/Shanghai"));
                    nc.set(y, mo, d, h, mi, 0);
                    nc.set(Calendar.MILLISECOND, 0);
                    sel[0] = nc.getTimeInMillis();
                    refresh.run();
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH),
                c.get(Calendar.DAY_OF_MONTH)).show();
        });
        box.addView(b);
        return sel;
    }
    void dialogTx(Long phoneId) {
        List<JSONObject> accs = activeAccounts(null);
        if (accs.isEmpty()) { toast("先去「账号」页添加账号"); return; }
        LinearLayout box = formBox();
        Spinner kindSp = spinner(Arrays.asList("支出", "收入"), 0);
        Spinner accSp = spinner(names(accs), 0);
        EditText amt = input("金额（元）", "", true);
        EditText cat = input("分类（如 餐饮/交通）", "", false);
        EditText note = input("备注", "", false);
        box.addView(fieldLabel("类型")); box.addView(kindSp);
        box.addView(fieldLabel("账号（余额扣减 / 信用加欠款）")); box.addView(accSp);
        box.addView(amt); box.addView(cat); box.addView(note);
        long[] when = addTimeField(box, System.currentTimeMillis());
        pendingPhoto = null;
        addPhotoSection(box, null);
        ScrollView txSv = new ScrollView(this); txSv.addView(box);
        styleDialog(new AlertDialog.Builder(this).setTitle("记一笔").setView(txSv)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx(kindSp.getSelectedItemPosition() == 0 ? "expense" : "income",
                    accs.get(accSp.getSelectedItemPosition()).optLong("id"), null, phoneId,
                    cents, cat.getText().toString(), note.getText().toString(),
                    false, when[0]);
                if (pendingPhoto != null && txs().length() > 0) {
                    try {
                        txs().optJSONObject(txs().length() - 1)
                            .put("attachment", pendingPhoto);
                        save(); render();
                    } catch (Exception e) {}
                    pendingPhoto = null;
                }
            }).setNegativeButton("取消", null).create());
    }
    void dialogRepay() {
        List<JSONObject> from = activeAccounts("balance");
        List<JSONObject> to = activeAccounts("credit");
        if (from.isEmpty() || to.isEmpty()) { toast("需要余额账号和信用账号各至少一个"); return; }
        LinearLayout box = formBox();
        Spinner fromSp = spinner(names(from), 0);
        Spinner toSp = spinner(names(to), 0);
        EditText amt = input("还款金额（元）", "", true);
        box.addView(fieldLabel("从余额账号")); box.addView(fromSp);
        box.addView(fieldLabel("还到信用账号")); box.addView(toSp);
        box.addView(amt);
        long[] when = addTimeField(box, System.currentTimeMillis());
        styleDialog(new AlertDialog.Builder(this).setTitle("还款").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("repayment", from.get(fromSp.getSelectedItemPosition()).optLong("id"),
                    to.get(toSp.getSelectedItemPosition()).optLong("id"), null, cents, "", "",
                    false, when[0]);
            }).setNegativeButton("取消", null).create());
    }
    static boolean isHuabei(JSONObject a) {
        return a != null && (a.optString("name").contains("花呗")
            || a.optString("subtype").contains("花呗"));
    }
    void dialogTransfer() {
        List<JSONObject> accs = activeAccounts(null);
        if (accs.size() < 2) { toast("至少需要两个账号才能转账"); return; }
        LinearLayout box = formBox();
        Spinner fromSp = spinner(names(accs), 0);
        Spinner toSp = spinner(names(accs), 1);
        EditText amt = input("转账金额（元）", "", true);
        TextView feeLabel = fieldLabel("手续费（元，从金额里扣，没有填 0）");
        EditText fee = input("手续费（元）", "", true);
        EditText note = input("备注", "", false);
        box.addView(fieldLabel("转出账号（扣转账金额）")); box.addView(fromSp);
        box.addView(fieldLabel("转入账号（到账金额-手续费）")); box.addView(toSp);
        box.addView(fieldLabel("转账金额（元）")); box.addView(amt);
        box.addView(feeLabel); box.addView(fee);
        box.addView(fieldLabel("备注")); box.addView(note);
        Runnable refreshFee = () -> {
            JSONObject from = accs.get(fromSp.getSelectedItemPosition());
            if (isHuabei(from)) {
                feeLabel.setText("⚠ 手续费（元，花呗转出从金额里扣，手动填）");
                feeLabel.setTextColor(AMBER);
                fee.setHint("花呗手续费（元）");
            } else {
                feeLabel.setText("手续费（元，从金额里扣，没有填 0）");
                feeLabel.setTextColor(MUTED);
                fee.setHint("手续费（元）");
            }
        };
        fromSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
                refreshFee.run();
            }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        refreshFee.run();
        long[] when = addTimeField(box, System.currentTimeMillis());
        ScrollView sv = new ScrollView(this); sv.addView(box);
        styleDialog(new AlertDialog.Builder(this).setTitle("转账").setView(sv)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                String feeText = fee.getText().toString().trim();
                long feeCents = feeText.isEmpty() ? 0 : parseCents(feeText);
                if (feeCents == Long.MIN_VALUE || feeCents < 0) {
                    toast("手续费不对"); return;
                }
                if (feeCents >= cents) {
                    toast("手续费必须小于转账金额"); return;
                }
                long fromId = accs.get(fromSp.getSelectedItemPosition()).optLong("id");
                long toId = accs.get(toSp.getSelectedItemPosition()).optLong("id");
                if (fromId == toId) { toast("转出和转入不能是同一个账号"); return; }
                addTransfer(fromId, toId, cents, feeCents,
                    note.getText().toString(), when[0]);
            }).setNegativeButton("取消", null).create());
    }
    void dialogAccount(JSONObject existing) {
        boolean isNew = existing == null;
        LinearLayout box = formBox();
        EditText name = input("账号名（如 花呗大号）", isNew ? "" : existing.optString("name"), false);
        Spinner kindSp = spinner(Arrays.asList("余额账号", "信用账号"),
            !isNew && "credit".equals(existing.optString("kind")) ? 1 : 0);
        EditText subtype = input("类型说明（微信/花呗/信用卡…）",
            isNew ? "" : existing.optString("subtype"), false);
        EditText amount = input("当前余额/已欠（元）", isNew ? "0" : LedgerCore.plainYuan(
            "credit".equals(existing.optString("kind"))
                ? existing.optLong("owed_cents") : existing.optLong("balance_cents")), true);
        EditText limit = input("总额度（元，信用账号）", isNew ? "0"
            : LedgerCore.plainYuan(existing.optLong("credit_limit_cents")), true);
        EditText stmt = input("账单日（1-31，可空）",
            isNew || existing.isNull("statement_day") ? "" : "" + existing.optInt("statement_day"), true);
        EditText repay = input("还款日（1-31，可空）",
            isNew || existing.isNull("repayment_day") ? "" : "" + existing.optInt("repayment_day"), true);
        box.addView(fieldLabel("账号名")); box.addView(name);
        box.addView(fieldLabel("账号类型")); box.addView(kindSp);
        box.addView(fieldLabel("类型说明")); box.addView(subtype);
        box.addView(fieldLabel("当前余额 / 已欠（元）")); box.addView(amount);
        box.addView(fieldLabel("总额度（元，信用账号）")); box.addView(limit);
        box.addView(fieldLabel("账单日（1-31，可空）")); box.addView(stmt);
        box.addView(fieldLabel("还款日（1-31，可空）")); box.addView(repay);
        AlertDialog[] holder = new AlertDialog[1];
        if (!isNew) {
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.addView(smallBtn(existing.optBoolean("archived") ? "恢复账号" : "归档账号",
                false, v -> {
                    try { existing.put("archived", !existing.optBoolean("archived"));
                        save(); render(); if (holder[0] != null) holder[0].dismiss(); }
                    catch (Exception e) {}
                }));
            Button delB = smallBtn("删除账号", false,
                v -> confirmDeleteAccount(existing, holder[0]));
            delB.setTextColor(RED);
            ((LinearLayout.LayoutParams) delB.getLayoutParams()).rightMargin = 0;
            btnRow.addView(delB);
            box.addView(btnRow);
        }
        ScrollView asv = new ScrollView(this); asv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(isNew ? "添加账号" : "编辑账号").setView(asv)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    if (name.getText().toString().trim().isEmpty()) { toast("账号名不能为空"); return; }
                    String kind = kindSp.getSelectedItemPosition() == 1 ? "credit" : "balance";
                    // 全部校验通过后才改数据，校验失败不污染内存中的旧账号
                    long cents = parseCents(amount.getText().toString());
                    if (cents == Long.MIN_VALUE) { toast("金额不对，未保存"); return; }
                    if ("credit".equals(kind) && cents < 0) { toast("已欠不能为负"); return; }
                    long lim = parseCents(limit.getText().toString());
                    if (lim == Long.MIN_VALUE || lim < 0) { toast("额度不对，未保存"); return; }
                    JSONObject a = isNew ? newAccount(name.getText().toString(), kind,
                        subtype.getText().toString()) : existing;
                    a.put("name", name.getText().toString());
                    a.put("kind", kind);
                    a.put("kind_label", "credit".equals(kind) ? "信用账号" : "余额账号");
                    a.put("subtype", subtype.getText().toString());
                    if ("credit".equals(kind)) a.put("owed_cents", cents);
                    else a.put("balance_cents", cents);
                    a.put("credit_limit_cents", lim);
                    a.put("statement_day", parseDay(stmt.getText().toString()));
                    a.put("repayment_day", parseDay(repay.getText().toString()));
                    if (isNew) accounts().put(a);
                    save(); render();
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null);
        AlertDialog adlg = b.create();
        holder[0] = adlg;
        styleDialog(adlg);
    }
    Object parseDay(String s) {
        try {
            int v = Integer.parseInt(s.trim());
            return (v >= 1 && v <= 31) ? v : JSONObject.NULL;
        } catch (Exception e) { return JSONObject.NULL; }
    }
    void dialogPhone(JSONObject existing) {
        boolean isNew = existing == null;
        LinearLayout box = formBox();
        EditText number = input("手机号", isNew ? "" : existing.optString("number"), false);
        EditText label = input("备注名（如 我的/妈）", isNew ? "" : existing.optString("label"), false);
        List<String> carrierOpts = Arrays.asList("自动识别（按号段）","移动","联通","电信","广电","其他");
        int carrierSel = 0;
        if (!isNew) {
            String cur = existing.optString("carrier").trim();
            for (int i = 1; i < carrierOpts.size(); i++)
                if (carrierOpts.get(i).equals(cur)) carrierSel = i;
            if (!cur.isEmpty() && carrierSel == 0) carrierSel = carrierOpts.size() - 1;
        }
        Spinner carrier = spinner(carrierOpts, carrierSel);
        EditText bal = input("当前话费余额（元）", isNew ? "0"
            : LedgerCore.plainYuan(existing.optLong("balance_cents")), true);
        EditText fee = input("自定义月租（元）", isNew ? "0"
            : LedgerCore.plainYuan(existing.optLong("monthly_fee_cents")), true);
        EditText day = input("每月扣费日（1-31，可空）",
            isNew || existing.isNull("billing_day") ? "" : "" + existing.optInt("billing_day"), true);
        box.addView(fieldLabel("手机号")); box.addView(number);
        box.addView(fieldLabel("备注名")); box.addView(label);
        box.addView(fieldLabel("运营商")); box.addView(carrier);
        box.addView(fieldLabel("当前话费余额（元）")); box.addView(bal);
        box.addView(fieldLabel("自定义月租（元）")); box.addView(fee);
        box.addView(fieldLabel("每月扣费日（1-31，可空）")); box.addView(day);
        AlertDialog[] holder = new AlertDialog[1];
        if (!isNew) {
            Button delB = ghostBtn("删除这个手机号", v -> confirmDeletePhone(existing, holder[0]));
            delB.setTextColor(RED);
            box.addView(delB);
        }
        ScrollView psv = new ScrollView(this); psv.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(isNew ? "添加手机号" : "编辑手机号").setView(psv)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    if (number.getText().toString().trim().isEmpty()) { toast("手机号不能为空"); return; }
                    long bc = parseCents(bal.getText().toString());
                    if (bc == Long.MIN_VALUE) { toast("话费余额不对，未保存"); return; }
                    long fc = parseCents(fee.getText().toString());
                    if (fc == Long.MIN_VALUE || fc < 0) { toast("月租不对，未保存"); return; }
                    JSONObject p = isNew ? new JSONObject() : existing;
                    if (isNew) { p.put("id", nextId(phones())); p.put("note", ""); }
                    p.put("number", number.getText().toString());
                    p.put("label", label.getText().toString());
                    String carrierSelText = carrierOpts.get(carrier.getSelectedItemPosition());
                    p.put("carrier", carrierSelText.startsWith("自动识别")
                        ? detectCarrier(number.getText().toString()) : carrierSelText);
                    p.put("balance_cents", bc);
                    p.put("monthly_fee_cents", fc);
                    p.put("billing_day", parseDay(day.getText().toString()));
                    if (isNew) phones().put(p);
                    save(); render();
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null);
        AlertDialog pdlg = b.create();
        holder[0] = pdlg;
        styleDialog(pdlg);
    }
    CheckBox checkBox(String text, boolean checked) {
        CheckBox c = new CheckBox(this);
        c.setText(text); c.setTextSize(14); c.setTextColor(TEXT);
        c.setChecked(checked);
        c.setPadding(dp(4), dp(8), dp(4), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6); lp.bottomMargin = dp(6);
        c.setLayoutParams(lp);
        return c;
    }
    void dialogTopup(JSONObject p) {
        List<JSONObject> accs = activeAccounts(null);
        LinearLayout box = formBox();
        CheckBox free = checkBox("免费活动充值（运营商赠送，不花钱）", false);
        CheckBox disc = checkBox("充值有优惠（实付和到账不一样）", false);
        Spinner accSp = spinner(names(accs), 0);
        EditText amt = input("实付金额（元，账号实际扣的）", "", true);
        EditText credited = input("到账金额（元，话费实际到账）", "", true);
        TextView creditedLabel = fieldLabel(
            "到账金额（元，如充10到账12：实付10到账12；充10只需9：实付9到账10）");
        credited.setVisibility(View.GONE);
        creditedLabel.setVisibility(View.GONE);
        box.addView(free);
        box.addView(disc);
        box.addView(fieldLabel("付款账号")); box.addView(accSp);
        box.addView(fieldLabel("金额（元，优惠时填实付）")); box.addView(amt);
        box.addView(creditedLabel); box.addView(credited);
        long[] when = addTimeField(box, System.currentTimeMillis());
        free.setOnCheckedChangeListener((b, on) -> {
            accSp.setEnabled(!on);
            accSp.setAlpha(on ? 0.4f : 1f);
            disc.setEnabled(!on);
            if (on) disc.setChecked(false);
        });
        disc.setOnCheckedChangeListener((b, on) -> {
            credited.setVisibility(on ? View.VISIBLE : View.GONE);
            creditedLabel.setVisibility(on ? View.VISIBLE : View.GONE);
        });
        styleDialog(new AlertDialog.Builder(this).setTitle("充话费 " + phoneLabel(p.optLong("id"))).setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                long creditedCents = 0;
                if (disc.isChecked() && !free.isChecked()) {
                    creditedCents = parseCents(credited.getText().toString());
                    if (creditedCents == Long.MIN_VALUE || creditedCents <= 0) {
                        toast("到账金额不对"); return;
                    }
                }
                if (free.isChecked()) {
                    addTx("expense", 0, null, p.optLong("id"), cents, "免费活动充值", "", true, when[0]);
                } else if (accs.isEmpty()) {
                    toast("先添加账号，或勾选免费活动充值");
                } else {
                    addTx("expense", accs.get(accSp.getSelectedItemPosition()).optLong("id"),
                        null, p.optLong("id"), cents, "话费充值", "", false, when[0],
                        creditedCents);
                }
            }).setNegativeButton("取消", null).create());
    }
    void dialogDeduct(JSONObject p) {
        EditText amt = input("本月实际扣费（元）",
            LedgerCore.plainYuan(p.optLong("monthly_fee_cents")), true);
        LinearLayout box = formBox();
        box.addView(amt);
        long[] when = addTimeField(box, System.currentTimeMillis());
        styleDialog(new AlertDialog.Builder(this).setTitle("记话费扣费 " + phoneLabel(p.optLong("id")))
            .setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("phone_deduction", 0, null, p.optLong("id"), cents, "话费月租", "", false, when[0]);
            }).setNegativeButton("取消", null).create());
    }
}
