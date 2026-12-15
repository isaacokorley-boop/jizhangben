package com.kk.jizhangben;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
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
    // 蓝灰配色
    static final int BG = 0xFFF2F5F9, CARD = 0xFFFFFFFF, PRIMARY = 0xFF2F5D8A,
        TEXT = 0xFF1C2733, MUTED = 0xFF6B7A8D, RED = 0xFFD93A3A, GREEN = 0xFF1E9E5A,
        LINE = 0xFFDCE4EE;
    JSONObject data; // {accounts:[], phones:[], transactions:[]}
    LinearLayout root, content;
    String tab = "home";
    File storeFile;
    static final int REQ_EXPORT_JSON = 1, REQ_EXPORT_CSV = 2, REQ_IMPORT = 3;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        storeFile = new File(getFilesDir(), "jizhangben.json");
        load();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        // 顶栏
        LinearLayout top = new LinearLayout(this);
        top.setBackgroundColor(PRIMARY);
        top.setPadding(dp(16), dp(14), dp(16), dp(10));
        TextView title = tv("记账本", 20, Color.WHITE, true);
        top.addView(title);
        root.addView(top);
        // 内容
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(12));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        // 底栏
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(CARD);
        String[][] tabs = {{"home","首页"},{"tx","账目"},{"accounts","账号"},{"phones","话费"},{"backup","备份"}};
        for (String[] t : tabs) {
            Button btn = new Button(this);
            btn.setText(t[1]); btn.setTag(t[0]);
            btn.setBackgroundColor(Color.TRANSPARENT);
            btn.setOnClickListener(v -> { tab = t[0]; render(); });
            bar.addView(btn, new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        root.addView(bar);
        setContentView(root);
        render();
    }

    int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density); }
    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(CARD);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }
    Button btn(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s); b.setOnClickListener(l);
        b.setBackgroundColor(PRIMARY); b.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.bottomMargin = dp(8); b.setLayoutParams(lp);
        return b;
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
        LinearLayout c = card();
        c.addView(tv("净资产（余额 − 欠款）", 13, MUTED, false));
        c.addView(tv(yuan(totalBalance() - totalOwed()), 34, TEXT, true));
        long[] ms = monthSums();
        LinearLayout row = new LinearLayout(this);
        String[][] cells = {
            {"总余额", yuan(totalBalance())}, {"总欠款", yuan(totalOwed())},
            {"本月支出", yuan(ms[0])}, {"本月收入", yuan(ms[1])}};
        for (String[] cell : cells) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(tv(cell[0], 12, MUTED, false));
            col.addView(tv(cell[1], 15, TEXT, true));
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        }
        c.addView(row);
        content.addView(c);
        content.addView(btn("＋ 记一笔", v -> dialogTx(null)));
        content.addView(btn("还款", v -> dialogRepay()));
        LinearLayout ac = card();
        ac.addView(tv("账号", 16, TEXT, true));
        if (accounts().length() == 0) ac.addView(tv("还没有账号，去「账号」页一键添加", 14, MUTED, false));
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            if (a.optBoolean("archived")) continue;
            ac.addView(accountRow(a));
        }
        content.addView(ac);
        LinearLayout pc = card();
        pc.addView(tv("话费", 16, TEXT, true));
        if (phones().length() == 0) pc.addView(tv("还没有手机号，去「话费」页添加", 14, MUTED, false));
        for (int i = 0; i < phones().length(); i++) {
            JSONObject p = phones().optJSONObject(i);
            String warn = p.optLong("monthly_fee_cents") > 0
                && p.optLong("balance_cents") < p.optLong("monthly_fee_cents") ? "  ⚠不够扣月租" : "";
            pc.addView(tv(phoneLabel(p.optLong("id")) + "　" + yuan(p.optLong("balance_cents")) + warn,
                15, warn.isEmpty() ? TEXT : RED, false));
        }
        content.addView(pc);
    }
    View accountRow(JSONObject a) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, dp(6), 0, dp(6));
        boolean credit = "credit".equals(a.optString("kind"));
        String right = credit ? "欠 " + yuan(a.optLong("owed_cents")) : yuan(a.optLong("balance_cents"));
        LinearLayout line = new LinearLayout(this);
        TextView name = tv(a.optString("name") + (credit ? "（信用）" : ""), 15, TEXT, false);
        line.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(tv(right, 15, credit && a.optLong("owed_cents") > 0 ? GREEN : TEXT, true));
        r.addView(line);
        if (credit) {
            long limit = a.optLong("credit_limit_cents");
            String sub = (limit > 0 ? "额度 " + yuan(limit) + "　" : "")
                + (a.isNull("statement_day") ? "" : "账单日 " + a.optInt("statement_day") + "号　")
                + (a.isNull("repayment_day") ? "" : "还款日 " + a.optInt("repayment_day") + "号");
            if (!sub.isEmpty()) r.addView(tv(sub, 12, MUTED, false));
            if (limit > 0) {
                ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                pb.setMax(100);
                pb.setProgress((int) Math.min(100, a.optLong("owed_cents") * 100 / limit));
                r.addView(pb);
            }
        }
        return r;
    }

    // ---------- 账目 ----------
    void renderTx() {
        content.addView(btn("＋ 记一笔", v -> dialogTx(null)));
        content.addView(btn("还款", v -> dialogRepay()));
        LinearLayout c = card();
        c.addView(tv("全部账目（点一条可删除并撤销影响）", 16, TEXT, true));
        if (txs().length() == 0) c.addView(tv("还没有账目", 14, MUTED, false));
        for (int i = txs().length() - 1; i >= 0; i--) {
            JSONObject t = txs().optJSONObject(i);
            String kind = t.optString("kind");
            String label, amt; int color;
            switch (kind) {
                case "income": label = "收入"; amt = "+" + yuan(t.optLong("amount_cents")); color = RED; break;
                case "repayment":
                    label = "还款 " + accountName(t.optLong("account_id")) + "→"
                        + accountName(t.optLong("to_account_id"));
                    amt = yuan(t.optLong("amount_cents")); color = TEXT; break;
                case "phone_deduction":
                    label = "话费扣费 " + phoneLabel(t.optLong("phone_id"));
                    amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN; break;
                default:
                    label = "支出 " + accountName(t.optLong("account_id"))
                        + (t.isNull("phone_id") ? "" : " 充话费 " + phoneLabel(t.optLong("phone_id")));
                    amt = "-" + yuan(t.optLong("amount_cents")); color = GREEN;
            }
            String sub = t.optString("occurred_at_beijing");
            if (!t.optString("category").isEmpty()) sub += "　" + t.optString("category");
            if (!t.optString("note").isEmpty()) sub += "　" + t.optString("note");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            LinearLayout line = new LinearLayout(this);
            line.addView(tv(label, 15, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(tv(amt, 15, color, true));
            row.addView(line);
            row.addView(tv(sub, 12, MUTED, false));
            final int idx = i;
            row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("删除这笔账？").setMessage("余额/欠款/话费影响会撤销")
                .setPositiveButton("删除", (d, w) -> {
                    try { applyTx(txs().optJSONObject(idx), -1); txs().remove(idx); save(); render(); }
                    catch (Exception e) { toast("删除失败"); }
                }).setNegativeButton("取消", null).show());
            c.addView(row);
        }
        content.addView(c);
    }

    // ---------- 账号 ----------
    void renderAccounts() {
        content.addView(btn("一键补齐常用账号", v -> { addCommon(); }));
        content.addView(btn("＋ 添加账号", v -> dialogAccount(null)));
        LinearLayout c = card();
        c.addView(tv("账号（点一个修改/归档/删除）", 16, TEXT, true));
        for (int i = 0; i < accounts().length(); i++) {
            JSONObject a = accounts().optJSONObject(i);
            View row = accountRow(a);
            if (a.optBoolean("archived")) {
                ((LinearLayout) row).addView(tv("已归档（不计入总资产）", 12, MUTED, false));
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
        for (int i = 0; i < phones().length(); i++) {
            JSONObject p = phones().optJSONObject(i);
            LinearLayout c = card();
            c.addView(tv(phoneLabel(p.optLong("id"))
                + (p.optString("carrier").isEmpty() ? "" : "（" + p.optString("carrier") + "）"),
                16, TEXT, true));
            String warn = p.optLong("monthly_fee_cents") > 0
                && p.optLong("balance_cents") < p.optLong("monthly_fee_cents") ? "  ⚠不够扣月租" : "";
            c.addView(tv("话费余额 " + yuan(p.optLong("balance_cents")) + warn, 15,
                warn.isEmpty() ? TEXT : RED, true));
            c.addView(tv("月租 " + yuan(p.optLong("monthly_fee_cents"))
                + (p.isNull("billing_day") ? "" : "　每月 " + p.optInt("billing_day") + " 号扣费"),
                13, MUTED, false));
            // 历史：充值与每月扣费
            long topSum = 0, dedSum = 0;
            StringBuilder hist = new StringBuilder();
            for (int j = txs().length() - 1; j >= 0; j--) {
                JSONObject t = txs().optJSONObject(j);
                if (t.isNull("phone_id") || t.optLong("phone_id") != p.optLong("id")) continue;
                if ("expense".equals(t.optString("kind"))) {
                    topSum += t.optLong("amount_cents");
                    hist.append("充值 ").append(yuan(t.optLong("amount_cents")))
                        .append("（").append(accountName(t.optLong("account_id"))).append("）")
                        .append(t.optString("occurred_at_beijing")).append("\n");
                } else if ("phone_deduction".equals(t.optString("kind"))) {
                    dedSum += t.optLong("amount_cents");
                    hist.append("扣费 ").append(yuan(t.optLong("amount_cents")))
                        .append("　").append(t.optString("occurred_at_beijing")).append("\n");
                }
            }
            c.addView(tv("累计充值 " + yuan(topSum) + "　累计扣费 " + yuan(dedSum), 13, MUTED, false));
            if (hist.length() > 0) c.addView(tv(hist.toString().trim(), 13, TEXT, false));
            LinearLayout row = new LinearLayout(this);
            Button b1 = new Button(this); b1.setText("充值");
            b1.setOnClickListener(v -> dialogTopup(p));
            Button b2 = new Button(this); b2.setText("记本月扣费");
            b2.setOnClickListener(v -> dialogDeduct(p));
            Button b3 = new Button(this); b3.setText("修改");
            b3.setOnClickListener(v -> dialogPhone(p));
            row.addView(b1, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(b2, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(b3, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(row);
            content.addView(c);
        }
    }

    // ---------- 备份 ----------
    void renderBackup() {
        LinearLayout c = card();
        c.addView(tv("备份与迁移", 16, TEXT, true));
        c.addView(tv("JSON 备份与 Muse 空间「记账本」格式完全相同（format_version=1），"
            + "空间导出的文件可直接导入本 App，本 App 导出的也能导回空间。", 13, MUTED, false));
        c.addView(tv("现有数据：账号 " + accounts().length() + " 个，手机号 " + phones().length()
            + " 个，账目 " + txs().length() + " 笔", 14, TEXT, false));
        content.addView(c);
        content.addView(btn("导出 JSON 全量备份", v -> pickCreate("记账本备份.json", "application/json", REQ_EXPORT_JSON)));
        content.addView(btn("导出 CSV 账目", v -> pickCreate("记账本账目.csv", "text/csv", REQ_EXPORT_CSV)));
        content.addView(btn("导入 JSON 备份（覆盖现有数据）", v -> {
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
                new AlertDialog.Builder(this).setTitle("导入备份？")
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
                    }).setNegativeButton("取消", null).show();
            }
        } catch (Exception e) { toast("操作失败：" + e.getMessage()); }
    }

    // ---------- 对话框 ----------
    EditText input(String hint, String val, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setText(val);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER
            | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return e;
    }
    Spinner spinner(List<String> items, int sel) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        if (sel >= 0 && sel < items.size()) s.setSelection(sel);
        return s;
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
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        Spinner kindSp = spinner(Arrays.asList("支出", "收入"), 0);
        Spinner accSp = spinner(names(accs), 0);
        EditText amt = input("金额（元）", "", true);
        EditText cat = input("分类（如 餐饮/交通）", "", false);
        EditText note = input("备注", "", false);
        box.addView(tv("类型", 13, MUTED, false)); box.addView(kindSp);
        box.addView(tv("账号（余额扣减 / 信用加欠款）", 13, MUTED, false)); box.addView(accSp);
        box.addView(amt); box.addView(cat); box.addView(note);
        new AlertDialog.Builder(this).setTitle("记一笔").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx(kindSp.getSelectedItemPosition() == 0 ? "expense" : "income",
                    accs.get(accSp.getSelectedItemPosition()).optLong("id"), null, phoneId,
                    cents, cat.getText().toString(), note.getText().toString());
            }).setNegativeButton("取消", null).show();
    }
    void dialogRepay() {
        List<JSONObject> from = activeAccounts("balance");
        List<JSONObject> to = activeAccounts("credit");
        if (from.isEmpty() || to.isEmpty()) { toast("需要余额账号和信用账号各至少一个"); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        Spinner fromSp = spinner(names(from), 0);
        Spinner toSp = spinner(names(to), 0);
        EditText amt = input("还款金额（元）", "", true);
        box.addView(tv("从余额账号", 13, MUTED, false)); box.addView(fromSp);
        box.addView(tv("还到信用账号", 13, MUTED, false)); box.addView(toSp);
        box.addView(amt);
        new AlertDialog.Builder(this).setTitle("还款").setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("repayment", from.get(fromSp.getSelectedItemPosition()).optLong("id"),
                    to.get(toSp.getSelectedItemPosition()).optLong("id"), null, cents, "", "");
            }).setNegativeButton("取消", null).show();
    }
    void dialogAccount(JSONObject existing) {
        boolean isNew = existing == null;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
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
        b.show();
    }
    Object parseDay(String s) {
        try {
            int v = Integer.parseInt(s.trim());
            return (v >= 1 && v <= 31) ? v : JSONObject.NULL;
        } catch (Exception e) { return JSONObject.NULL; }
    }
    void dialogPhone(JSONObject existing) {
        boolean isNew = existing == null;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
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
        b.show();
    }
    void dialogTopup(JSONObject p) {
        List<JSONObject> accs = activeAccounts(null);
        if (accs.isEmpty()) { toast("先添加账号"); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        Spinner accSp = spinner(names(accs), 0);
        EditText amt = input("充值金额（元）", "", true);
        box.addView(tv("付款账号", 13, MUTED, false)); box.addView(accSp); box.addView(amt);
        new AlertDialog.Builder(this).setTitle("充话费 " + phoneLabel(p.optLong("id"))).setView(box)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("expense", accs.get(accSp.getSelectedItemPosition()).optLong("id"),
                    null, p.optLong("id"), cents, "话费充值", "");
            }).setNegativeButton("取消", null).show();
    }
    void dialogDeduct(JSONObject p) {
        EditText amt = input("本月实际扣费（元）",
            String.format(Locale.US, "%.2f", p.optLong("monthly_fee_cents") / 100.0), true);
        new AlertDialog.Builder(this).setTitle("记话费扣费 " + phoneLabel(p.optLong("id")))
            .setView(amt)
            .setPositiveButton("保存", (d, w) -> {
                long cents = parseCents(amt.getText().toString());
                if (cents == Long.MIN_VALUE || cents <= 0) { toast("金额不对"); return; }
                addTx("phone_deduction", 0, null, p.optLong("id"), cents, "话费月租", "");
            }).setNegativeButton("取消", null).show();
    }
}
