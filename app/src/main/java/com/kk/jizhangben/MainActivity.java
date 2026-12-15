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
    File storeFile;
    static final int REQ_EXPORT_JSON = 1, REQ_EXPORT_CSV = 2, REQ_IMPORT = 3;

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
        FrameLayout frame = new FrameLayout(this);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(96));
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
        setContentView(root);
        render();
    }

    int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setIncludeFontPadding(false);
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
        b.setOnClickListener(l);
        if (primary) {
            b.setBackground(grad(PRIMARY, PRIMARY_L, 14));
            b.setTextColor(Color.WHITE);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setElevation(dp(2));
        } else {
            b.setBackground(round(CARD, 14, LINE));
            b.setTextColor(PRIMARY);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(50));
        lp.bottomMargin = dp(10); b.setLayoutParams(lp);
        return b;
    }
    Button smallBtn(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(13); b.setAllCaps(false);
        b.setOnClickListener(l);
        if (primary) {
            b.setBackground(round(PRIMARY, 20, 0));
            b.setTextColor(Color.WHITE); b.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            b.setBackground(round(CHIP, 20, 0));
            b.setTextColor(PRIMARY);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1);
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
    String yuan(long cents) {
        return String.format(Locale.CHINA, "¥%,.2f", cents / 100.0);
    }
    long parseCents(String s) {
        try { return Math.round(Double.parseDouble(s.trim()) * 100); }
        catch (Exception e) { return Long.MIN_VALUE; }
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---------- 数据 ----------
    JSONArray accounts() { return data.optJSONArray("accounts"); }
    JSONArray phones() { return data.optJSONArray("phones"); }
    JSONArray txs() { return data.optJSONArray("transactions"); }
    void load() {
        try {
            if (storeFile.exists()) {
                String s = new String(readAll(new FileInputStream(storeFile)), StandardCharsets.UTF_8);
                data = new JSONObject(s);
                if (accounts() == null || phones() == null || txs() == null) throw new Exception();
                return;
            }
        } catch (Exception e) { /* fallthrough */ }
        data = new JSONObject();
        try {
            data.put("accounts", new JSONArray());
            data.put("phones", new JSONArray());
            data.put("transactions", new JSONArray());
        } catch (Exception e) {}
    }
    void save() {
        try (FileOutputStream o = new FileOutputStream(storeFile)) {
            o.write(data.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { toast("保存失败"); }
    }
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        in.close(); return o.toByteArray();
    }
    long nextId(JSONArray a) {
        long m = 0;
        for (int i = 0; i < a.length(); i++) m = Math.max(m, a.optJSONObject(i).optLong("id"));
        return m + 1;
    }
    JSONObject findById(JSONArray a, long id) {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o.optLong("id") == id) return o;
        }
        return null;
    }
    String accountName(long id) {
        JSONObject a = findById(accounts(), id);
        return a == null ? "已删账号" : a.optString("name");
    }
    String phoneLabel(long id) {
        JSONObject p = findById(phones(), id);
        if (p == null) return "";
        String l = p.optString("label");
        return (l.isEmpty() ? "" : l + " ") + p.optString("number");
    }

    /** 账目对余额/欠款/话费的影响，sign=+1 应用，-1 撤销 */
    void applyTx(JSONObject t, int sign) throws Exception {
        long amt = t.optLong("amount_cents") * sign;
        String kind = t.optString("kind");
        JSONObject acc = findById(accounts(), t.optLong("account_id"));
        JSONObject to = t.isNull("to_account_id") ? null : findById(accounts(), t.optLong("to_account_id"));
        JSONObject ph = t.isNull("phone_id") ? null : findById(phones(), t.optLong("phone_id"));
        switch (kind) {
            case "expense":
                if (acc != null) {
                    if ("credit".equals(acc.optString("kind")))
                        acc.put("owed_cents", acc.optLong("owed_cents") + amt);
                    else acc.put("balance_cents", acc.optLong("balance_cents") - amt);
                }
                if (ph != null) ph.put("balance_cents", ph.optLong("balance_cents") + amt);
                break;
            case "income":
                if (acc != null) {
                    if ("credit".equals(acc.optString("kind")))
                        acc.put("owed_cents", acc.optLong("owed_cents") - amt);
                    else acc.put("balance_cents", acc.optLong("balance_cents") + amt);
                }
                break;
            case "repayment":
                if (acc != null) acc.put("balance_cents", acc.optLong("balance_cents") - amt);
                if (to != null) to.put("owed_cents", to.optLong("owed_cents") - amt);
                break;
            case "phone_deduction":
                if (ph != null) ph.put("balance_cents", ph.optLong("balance_cents") - amt);
                break;
        }
    }
    void addTx(String kind, long accId, Long toId, Long phoneId, long cents,
               String category, String note) {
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
            long now = System.currentTimeMillis();
            t.put("occurred_at", isoUtc(now));
            t.put("occurred_at_beijing", beijing(now));
            txs().put(t);
            applyTx(t, 1);
            save(); render();
        } catch (Exception e) { toast("记账失败"); }
    }
    static String isoUtc(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }
    static String beijing(long ms) {
        SimpleDateFormat f = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        return f.format(new Date(ms));
    }
    static long parseIso(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s).getTime();
        } catch (Exception e) {
            try {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                return f.parse(s).getTime();
            } catch (Exception e2) { return 0; }
        }
    }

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
    long totalBalance() {
        long s = 0;
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (!a.optBoolean("archived") && "balance".equals(a.optString("kind")))
                s += a.optLong("balance_cents");
        }
        return s;
    }
    long totalOwed() {
        long s = 0;
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (!a.optBoolean("archived") && "credit".equals(a.optString("kind")))
                s += a.optLong("owed_cents");
        }
        return s;
    }
    long[] monthSums() { // [支出, 收入] 本月（北京时间）
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        int y = c.get(Calendar.YEAR), m = c.get(Calendar.MONTH);
        long exp = 0, inc = 0;
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            Calendar tc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
            tc.setTimeInMillis(parseIso(t.optString("occurred_at")));
            if (tc.get(Calendar.YEAR) != y || tc.get(Calendar.MONTH) != m) continue;
            if ("expense".equals(t.optString("kind"))) exp += t.optLong("amount_cents");
            if ("income".equals(t.optString("kind"))) inc += t.optLong("amount_cents");
        }
        return new long[]{exp, inc};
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
        long net = totalBalance() - totalOwed();
        hero.addView(tv("净资产（余额 − 欠款）", 13, WHITE70, false));
        TextView big = tv(yuan(net), 38, Color.WHITE, true);
        big.setPadding(0, dp(6), 0, dp(2));
        hero.addView(big);
        hero.addView(tv(net >= 0 ? "资产为正，继续保持" : "欠款大于余额，注意还款",
            12, WHITE70, false));
        content.addView(hero);
        // 四格指标 2x2
        long[] ms = monthSums();
        String[][] cells = {
            {"总余额", yuan(totalBalance()), String.valueOf(TEXT)},
            {"总欠款", yuan(totalOwed()), String.valueOf(totalOwed() > 0 ? GREEN : TEXT)},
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
        b2.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        b1.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ((LinearLayout.LayoutParams) b1.getLayoutParams()).rightMargin = dp(10);
        ops.addView(b1); ops.addView(b2);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.bottomMargin = dp(14);
        ops.setLayoutParams(olp);
        content.addView(ops);
        // 账号
        LinearLayout ac = card();
        ac.addView(sectionTitle("账号"));
        boolean anyAcc = false;
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (a.optBoolean("archived")) continue;
            if (anyAcc) ac.addView(divider());
            ac.addView(accountRow(a));
            anyAcc = true;
        }
        if (!anyAcc) ac.addView(emptyState("▦", "还没有账号\n去「账号」页一键添加常用账号"));
        content.addView(ac);
        // 话费
        LinearLayout pc = card();
        pc.addView(sectionTitle("话费"));
        if (phones().length() == 0) pc.addView(emptyState("☎", "还没有手机号\n去「话费」页添加"));
        for (int i = 0; i < phones().length(); i++) {
            JSONObject p = phones().optJSONObject(i);
            if (i > 0) pc.addView(divider());
            boolean warn = p.optLong("monthly_fee_cents") > 0
                && p.optLong("balance_cents") < p.optLong("monthly_fee_cents");
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            row.addView(avatar(p.optString("label").isEmpty()
                ? p.optString("number") : p.optString("label")));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(tv(phoneLabel(p.optLong("id")), 15, TEXT, true));
            TextView sub = tv(warn ? "⚠ 不够扣月租" : "月租 " + yuan(p.optLong("monthly_fee_cents")),
                12, warn ? RED : MUTED, false);
            sub.setPadding(0, dp(3), 0, 0);
            mid.addView(sub);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(tv(yuan(p.optLong("balance_cents")), 16, warn ? RED : TEXT, true));
            pc.addView(row);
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
        nameRow.addView(tv(a.optString("name"), 15, TEXT, true));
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
        amt.setPadding(0, dp(2), 0, 0);
        right.addView(amt);
        line.addView(right);
        r.addView(line);
        if (credit && a.optLong("credit_limit_cents") > 0)
            r.addView(progress(a.optLong("owed_cents"), a.optLong("credit_limit_cents")));
        return r;
    }

    // ---------- 账目 ----------
    void renderTx() {
        LinearLayout ops = new LinearLayout(this);
        Button b1 = smallBtn("＋ 记一笔", true, v -> dialogTx(null));
        Button b2 = smallBtn("还款", false, v -> dialogRepay());
        b1.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ((LinearLayout.LayoutParams) b1.getLayoutParams()).rightMargin = dp(10);
        b2.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1));
        ops.addView(b1); ops.addView(b2);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, -2);
        olp.bottomMargin = dp(14);
        ops.setLayoutParams(olp);
        content.addView(ops);
        LinearLayout c = card();
        c.addView(sectionTitle("全部账目"));
        c.addView(tv("点一条可删除并撤销对余额/欠款/话费的影响", 12, FAINT, false));
        if (txs().length() == 0) c.addView(emptyState("☰", "还没有账目\n点右下角 ＋ 记第一笔"));
        for (int i = txs().length() - 1; i >= 0; i--) {
            JSONObject t = txs().optJSONObject(i);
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
                case "phone_deduction":
                    label = "话费扣费 · " + phoneLabel(t.optLong("phone_id"));
                    amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN;
                    glyph = "☎"; glyphBg = 0xFFE4F3EC; break;
                default:
                    label = (t.isNull("phone_id") ? "支出 · " + accountName(t.optLong("account_id"))
                        : "充话费 · " + phoneLabel(t.optLong("phone_id")));
                    amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN;
                    glyph = "－"; glyphBg = 0xFFE4F3EC;
            }
            String sub = t.optString("occurred_at_beijing");
            if (!t.optString("category").isEmpty()) sub += "　" + t.optString("category");
            if (!t.optString("note").isEmpty()) sub += "　" + t.optString("note");
            if (i < txs().length() - 1) c.addView(divider());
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
            mid.addView(tv(label, 15, TEXT, false));
            TextView st = tv(sub, 12, MUTED, false);
            st.setPadding(0, dp(3), 0, 0);
            mid.addView(st);
            row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(tv(amt, 16, color, true));
            final int idx = i;
            row.setOnClickListener(v -> styleDialog(new AlertDialog.Builder(this)
                .setTitle("删除这笔账？").setMessage("余额/欠款/话费影响会撤销")
                .setPositiveButton("删除", (d, w) -> {
                    try { applyTx(txs().optJSONObject(idx), -1); txs().remove(idx); save(); render(); }
                    catch (Exception e) { toast("删除失败"); }
                }).setNegativeButton("取消", null).create()));
            c.addView(row);
        }
        content.addView(c);
    }

    // ---------- 账号 ----------
    void renderAccounts() {
        content.addView(btn("一键补齐常用账号", v -> addCommon()));
        content.addView(ghostBtn("＋ 添加账号", v -> dialogAccount(null)));
        LinearLayout c = card();
        c.addView(sectionTitle("我的账号"));
        c.addView(tv("点一个账号可修改金额/额度、归档", 12, FAINT, false));
        if (accounts().length() == 0)
            c.addView(emptyState("▦", "还没有账号\n一键补齐微信/支付宝/储蓄卡/花呗/白条/信用卡"));
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (i > 0) c.addView(divider());
            View row = accountRow(a);
            if (a.optBoolean("archived")) {
                row.setAlpha(0.45f);
                ((LinearLayout) row).addView(chip("已归档 · 不计入总资产", CHIP, MUTED));
            }
            row.setOnClickListener(v -> dialogAccount(a));
            c.addView(row);
        }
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
        if (phones().length() == 0) {
            LinearLayout c = card();
            c.addView(emptyState("☎", "还没有手机号\n添加后可记话费余额、月租和每月扣费"));
            content.addView(c);
        }
        for (int i = 0; i < phones().length(); i++) {
            JSONObject p = phones().optJSONObject(i);
            LinearLayout c = card();
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(avatar(p.optString("label").isEmpty()
                ? p.optString("number") : p.optString("label")));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.addView(tv(phoneLabel(p.optLong("id")), 16, TEXT, true));
            String meta = (p.optString("carrier").isEmpty() ? "" : p.optString("carrier") + "　")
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
            if (warn) {
                TextView w = tv("⚠ 余额不够扣下月月租，记得充值", 12, RED, true);
                w.setBackground(round(0xFFFBE9E9, 10, 0));
                w.setPadding(dp(10), dp(7), dp(10), dp(7));
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-1, -2);
                wlp.topMargin = dp(12);
                w.setLayoutParams(wlp);
                c.addView(w);
            }
            long topSum = 0, dedSum = 0;
            StringBuilder hist = new StringBuilder();
            for (int j = txs().length() - 1; j >= 0; j--) {
                JSONObject t = txs().optJSONObject(j);
                if (t.isNull("phone_id") || t.optLong("phone_id") != p.optLong("id")) continue;
                if ("expense".equals(t.optString("kind"))) {
                    topSum += t.optLong("amount_cents");
                    hist.append("充值 ").append(yuan(t.optLong("amount_cents")))
                        .append("（").append(accountName(t.optLong("account_id"))).append("）　")
                        .append(t.optString("occurred_at_beijing")).append("\n");
                } else if ("phone_deduction".equals(t.optString("kind"))) {
                    dedSum += t.optLong("amount_cents");
                    hist.append("扣费 ").append(yuan(t.optLong("amount_cents")))
                        .append("　").append(t.optString("occurred_at_beijing")).append("\n");
                }
            }
            TextView sum = tv("累计充值 " + yuan(topSum) + "　·　累计扣费 " + yuan(dedSum),
                12, MUTED, false);
            sum.setPadding(0, dp(12), 0, 0);
            c.addView(sum);
            if (hist.length() > 0) {
                TextView h = tv(hist.toString().trim(), 13, TEXT, false);
                h.setLineSpacing(dp(4), 1f);
                h.setBackground(round(BG, 12, 0));
                h.setPadding(dp(12), dp(10), dp(12), dp(10));
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, -2);
                hlp.topMargin = dp(10);
                h.setLayoutParams(hlp);
                c.addView(h);
            }
            LinearLayout row = new LinearLayout(this);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.topMargin = dp(14);
            row.setLayoutParams(rlp);
            row.addView(smallBtn("充值", true, v -> dialogTopup(p)));
            row.addView(smallBtn("记本月扣费", false, v -> dialogDeduct(p)));
            Button b3 = smallBtn("修改", false, v -> dialogPhone(p));
            ((LinearLayout.LayoutParams) b3.getLayoutParams()).rightMargin = 0;
            row.addView(b3);
            c.addView(row);
            content.addView(c);
        }
    }

    // ---------- 备份 ----------
    void renderBackup() {
        LinearLayout c = card();
        c.addView(sectionTitle("备份与迁移"));
        TextView desc = tv("JSON 备份与 Muse 空间「记账本」格式完全相同（format_version=1），"
            + "空间导出的文件可直接导入本 App，本 App 导出的也能导回空间，换软件不丢账。",
            13, MUTED, false);
        desc.setLineSpacing(dp(4), 1f);
        c.addView(desc);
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
            m.setPadding(0, dp(12), 0, dp(12));
            m.addView(tv(cells[i][1], 17, TEXT, true));
            TextView lb = tv(cells[i][0], 11, MUTED, false);
            lb.setPadding(0, dp(3), 0, 0);
            m.addView(lb);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < cells.length - 1) lp.rightMargin = dp(10);
            m.setLayoutParams(lp);
            stats.addView(m);
        }
        c.addView(stats);
        content.addView(c);
        content.addView(btn("导出 JSON 全量备份", v -> pickCreate("记账本备份.json", "application/json", REQ_EXPORT_JSON)));
        content.addView(ghostBtn("导出 CSV 账目（Excel 可开）", v -> pickCreate("记账本账目.csv", "text/csv", REQ_EXPORT_CSV)));
        content.addView(ghostBtn("导入 JSON 备份（覆盖现有数据）", v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, REQ_IMPORT);
        }));
    }
    void pickCreate(String name, String type, int req) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType(type); i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(i, req);
    }
    String exportJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("format", "ji-zhang-ben-backup");
        o.put("format_version", 1);
        o.put("app_name", "记账本");
        o.put("currency", "CNY");
        long now = System.currentTimeMillis();
        o.put("exported_at", isoUtc(now));
        SimpleDateFormat f = new SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
        o.put("exported_at_beijing", f.format(new Date(now)));
        // 深拷贝并补 *_yuan
        JSONArray accs = new JSONArray(accounts().toString());
        for (int i = 0; i < accs.length(); i++) {
            JSONObject a = accs.optJSONObject(i);
            a.put("balance_yuan", a.optLong("balance_cents") / 100.0);
            a.put("owed_yuan", a.optLong("owed_cents") / 100.0);
            a.put("credit_limit_yuan", a.optLong("credit_limit_cents") / 100.0);
        }
        JSONArray phs = new JSONArray(phones().toString());
        for (int i = 0; i < phs.length(); i++) {
            JSONObject p = phs.optJSONObject(i);
            p.put("balance_yuan", p.optLong("balance_cents") / 100.0);
            p.put("monthly_fee_yuan", p.optLong("monthly_fee_cents") / 100.0);
        }
        o.put("accounts", accs);
        o.put("phones", phs);
        o.put("transactions", new JSONArray(txs().toString()));
        o.put("notes", new JSONArray(Arrays.asList(
            "金额字段 *_cents 单位是分（整数），*_yuan 单位是元；以 cents 为准。",
            "accounts.kind：balance=余额账号；credit=信用账号（owed_cents 已欠，credit_limit_cents 额度，statement_day 账单日，repayment_day 还款日）。",
            "transactions.kind：expense 支出 / income 收入 / repayment 还款 / phone_deduction 话费扣费。",
            "账号和手机号的余额/欠款是导出时的当前值，导入时直接采用。")));
        return o.toString(2);
    }
    String exportCsv() {
        StringBuilder s = new StringBuilder("﻿时间(北京),类型,账号,对方账号,手机号,分类,金额(元),备注\n");
        String[] kinds = {"expense","income","repayment","phone_deduction"};
        String[] labels = {"支出","收入","还款","话费扣费"};
        for (int i = 0; i < txs().length(); i++) {
            JSONObject t = txs().optJSONObject(i);
            String label = t.optString("kind");
            for (int k = 0; k < kinds.length; k++) if (kinds[k].equals(label)) label = labels[k];
            s.append(csv(t.optString("occurred_at_beijing"))).append(',')
             .append(label).append(',')
             .append(csv(accountName(t.optLong("account_id")))).append(',')
             .append(t.isNull("to_account_id") ? "" : csv(accountName(t.optLong("to_account_id")))).append(',')
             .append(t.isNull("phone_id") ? "" : csv(phoneLabel(t.optLong("phone_id")))).append(',')
             .append(csv(t.optString("category"))).append(',')
             .append(String.format(Locale.US, "%.2f", t.optLong("amount_cents") / 100.0)).append(',')
             .append(csv(t.optString("note"))).append('\n');
        }
        return s.toString();
    }
    String csv(String v) {
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        Uri uri = d.getData();
        try {
            if (req == REQ_EXPORT_JSON || req == REQ_EXPORT_CSV) {
                String text = req == REQ_EXPORT_JSON ? exportJson() : exportCsv();
                try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                    o.write(text.getBytes(StandardCharsets.UTF_8));
                }
                toast("导出成功");
            } else if (req == REQ_IMPORT) {
                String text = new String(readAll(getContentResolver().openInputStream(uri)),
                    StandardCharsets.UTF_8);
                JSONObject o = new JSONObject(text);
                if (!"ji-zhang-ben-backup".equals(o.optString("format"))
                        || o.optJSONArray("accounts") == null
                        || o.optJSONArray("phones") == null
                        || o.optJSONArray("transactions") == null) {
                    toast("不是记账本备份文件，未导入"); return;
                }
                styleDialog(new AlertDialog.Builder(this).setTitle("导入备份？")
                    .setMessage("将覆盖现有数据：账号 " + o.optJSONArray("accounts").length()
                        + " 个，手机号 " + o.optJSONArray("phones").length()
                        + " 个，账目 " + o.optJSONArray("transactions").length() + " 笔")
                    .setPositiveButton("覆盖导入", (dlg, w) -> {
                        try {
                            JSONObject nd = new JSONObject();
                            nd.put("accounts", o.optJSONArray("accounts"));
                            nd.put("phones", o.optJSONArray("phones"));
                            nd.put("transactions", o.optJSONArray("transactions"));
                            data = nd; save(); render(); toast("导入成功");
                        } catch (Exception e) { toast("导入失败"); }
                    }).setNegativeButton("取消", null).create());
            }
        } catch (Exception e) { toast("操作失败：" + e.getMessage()); }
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
        return r;
    }
    List<String> names(List<JSONObject> list) {
        List<String> r = new ArrayList<>();
        for (JSONObject a : list) r.add(a.optString("name"));
        return r;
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
        styleDialog(new AlertDialog.Builder(this).setTitle("记一笔").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx(kindSp.getSelectedItemPosition() == 0 ? "expense" : "income",
                    accs.get(accSp.getSelectedItemPosition()).optLong("id"), null, phoneId,
                    cents, cat.getText().toString(), note.getText().toString());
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
        styleDialog(new AlertDialog.Builder(this).setTitle("还款").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("repayment", from.get(fromSp.getSelectedItemPosition()).optLong("id"),
                    to.get(toSp.getSelectedItemPosition()).optLong("id"), null, cents, "", "");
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
        EditText amount = input("当前余额/已欠（元）", isNew ? "0" : String.format(Locale.US, "%.2f",
            ("credit".equals(existing.optString("kind"))
                ? existing.optLong("owed_cents") : existing.optLong("balance_cents")) / 100.0), true);
        EditText limit = input("总额度（元，信用账号）", isNew ? "0"
            : String.format(Locale.US, "%.2f", existing.optLong("credit_limit_cents") / 100.0), true);
        EditText stmt = input("账单日（1-31，可空）",
            isNew || existing.isNull("statement_day") ? "" : "" + existing.optInt("statement_day"), true);
        EditText repay = input("还款日（1-31，可空）",
            isNew || existing.isNull("repayment_day") ? "" : "" + existing.optInt("repayment_day"), true);
        box.addView(name); box.addView(kindSp); box.addView(subtype);
        box.addView(amount); box.addView(limit); box.addView(stmt); box.addView(repay);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(isNew ? "添加账号" : "修改账号").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    String kind = kindSp.getSelectedItemPosition() == 1 ? "credit" : "balance";
                    JSONObject a = isNew ? newAccount(name.getText().toString(), kind,
                        subtype.getText().toString()) : existing;
                    a.put("name", name.getText().toString());
                    a.put("kind", kind);
                    a.put("kind_label", "credit".equals(kind) ? "信用账号" : "余额账号");
                    a.put("subtype", subtype.getText().toString());
                    long cents = parseCents(amount.getText().toString());
                    if (cents == Long.MIN_VALUE) cents = 0;
                    if ("credit".equals(kind)) a.put("owed_cents", cents);
                    else a.put("balance_cents", cents);
                    long lim = parseCents(limit.getText().toString());
                    a.put("credit_limit_cents", lim == Long.MIN_VALUE ? 0 : lim);
                    a.put("statement_day", parseDay(stmt.getText().toString()));
                    a.put("repayment_day", parseDay(repay.getText().toString()));
                    if (isNew) accounts().put(a);
                    save(); render();
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null);
        if (!isNew) {
            b.setNeutralButton(existing.optBoolean("archived") ? "恢复" : "归档", (d, w) -> {
                try { existing.put("archived", !existing.optBoolean("archived")); save(); render(); }
                catch (Exception e) {}
            });
        }
        styleDialog(b.create());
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
        EditText carrier = input("运营商（移动/联通/电信）", isNew ? "" : existing.optString("carrier"), false);
        EditText bal = input("当前话费余额（元）", isNew ? "0"
            : String.format(Locale.US, "%.2f", existing.optLong("balance_cents") / 100.0), true);
        EditText fee = input("自定义月租（元）", isNew ? "0"
            : String.format(Locale.US, "%.2f", existing.optLong("monthly_fee_cents") / 100.0), true);
        EditText day = input("每月扣费日（1-31，可空）",
            isNew || existing.isNull("billing_day") ? "" : "" + existing.optInt("billing_day"), true);
        box.addView(number); box.addView(label); box.addView(carrier);
        box.addView(bal); box.addView(fee); box.addView(day);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(isNew ? "添加手机号" : "修改手机号").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    JSONObject p = isNew ? new JSONObject() : existing;
                    if (isNew) { p.put("id", nextId(phones())); p.put("note", ""); }
                    p.put("number", number.getText().toString());
                    p.put("label", label.getText().toString());
                    p.put("carrier", carrier.getText().toString());
                    long bc = parseCents(bal.getText().toString());
                    p.put("balance_cents", bc == Long.MIN_VALUE ? 0 : bc);
                    long fc = parseCents(fee.getText().toString());
                    p.put("monthly_fee_cents", fc == Long.MIN_VALUE ? 0 : fc);
                    p.put("billing_day", parseDay(day.getText().toString()));
                    if (isNew) phones().put(p);
                    save(); render();
                } catch (Exception e) { toast("保存失败"); }
            }).setNegativeButton("取消", null);
        if (!isNew) b.setNeutralButton("删除号码", (d, w) -> {
            for (int i = 0; i < phones().length(); i++)
                if (phones().optJSONObject(i) == existing) { phones().remove(i); break; }
            save(); render();
        });
        styleDialog(b.create());
    }
    void dialogTopup(JSONObject p) {
        List<JSONObject> accs = activeAccounts(null);
        if (accs.isEmpty()) { toast("先添加账号"); return; }
        LinearLayout box = formBox();
        Spinner accSp = spinner(names(accs), 0);
        EditText amt = input("充值金额（元）", "", true);
        box.addView(fieldLabel("付款账号")); box.addView(accSp); box.addView(amt);
        styleDialog(new AlertDialog.Builder(this).setTitle("充话费 " + phoneLabel(p.optLong("id"))).setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("expense", accs.get(accSp.getSelectedItemPosition()).optLong("id"),
                    null, p.optLong("id"), cents, "话费充值", "");
            }).setNegativeButton("取消", null).create());
    }
    void dialogDeduct(JSONObject p) {
        EditText amt = input("本月实际扣费（元）",
            String.format(Locale.US, "%.2f", p.optLong("monthly_fee_cents") / 100.0), true);
        styleDialog(new AlertDialog.Builder(this).setTitle("记话费扣费 " + phoneLabel(p.optLong("id")))
            .setView(amt)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("phone_deduction", 0, null, p.optLong("id"), cents, "话费月租", "");
            }).setNegativeButton("取消", null).create());
    }
}
