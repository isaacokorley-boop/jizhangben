package com.kk.jizhangben;

import org.json.*;
import java.math.BigInteger;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * 记账核心算法（纯逻辑，不依赖 Android UI，可在 JVM 上单元测试）。
 * 金额一律用 long 分（cents）整数运算，不用浮点，避免精度误差。
 */
final class LedgerCore {
    private LedgerCore() {}

    static final TimeZone BJ = TimeZone.getTimeZone("Asia/Shanghai");
    static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    // ---------- 金额解析/格式化（整数运算，无浮点） ----------
    /** 解析元字符串为分；非法返回 Long.MIN_VALUE。接受 "12"、"12.3"、"-12.34"，最多两位小数。 */
    static long parseCents(String s) {
        String v = s == null ? "" : s.trim().replace(",", "").replace("¥", "");
        if (!v.matches("-?\\d+(\\.\\d{1,2})?")) return Long.MIN_VALUE;
        try {
            boolean neg = v.startsWith("-");
            String body = neg ? v.substring(1) : v;
            int dot = body.indexOf('.');
            String intPart = dot < 0 ? body : body.substring(0, dot);
            String frac = dot < 0 ? "00" : (body.substring(dot + 1) + "00").substring(0, 2);
            BigInteger cents = new BigInteger(intPart)
                .multiply(BigInteger.valueOf(100)).add(new BigInteger(frac));
            if (cents.compareTo(BigInteger.valueOf(Long.MAX_VALUE / 2)) > 0)
                return Long.MIN_VALUE; // 超大金额拒绝，防 long 溢出
            long r = cents.longValue();
            return neg ? -r : r;
        } catch (Exception e) { return Long.MIN_VALUE; }
    }

    /** 分 -> "¥1,234.56"（负数 "¥-1,234.56"），整数运算大额不丢分。 */
    static String yuan(long cents) {
        long abs = Math.abs(cents);
        String intPart = String.format(Locale.US, "%,d", abs / 100);
        return "¥" + (cents < 0 ? "-" : "") + intPart
            + String.format(Locale.US, ".%02d", abs % 100);
    }

    /** 分 -> "1234.56"（编辑框回填用，无千分位）。 */
    static String plainYuan(long cents) {
        long abs = Math.abs(cents);
        return (cents < 0 ? "-" : "") + (abs / 100)
            + String.format(Locale.US, ".%02d", abs % 100);
    }

    // ---------- 日期（SimpleDateFormat 非线程安全，用 ThreadLocal） ----------
    private static final ThreadLocal<SimpleDateFormat> ISO_UTC =
        ThreadLocal.withInitial(() -> fmt("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", UTC));
    private static final ThreadLocal<SimpleDateFormat> ISO_UTC_S =
        ThreadLocal.withInitial(() -> fmt("yyyy-MM-dd'T'HH:mm:ss'Z'", UTC));
    private static final ThreadLocal<SimpleDateFormat> BJ_TEXT =
        ThreadLocal.withInitial(() -> fmt("M月d日 HH:mm", BJ));
    private static final ThreadLocal<SimpleDateFormat> STAMP =
        ThreadLocal.withInitial(() -> fmt("yyyy-MM-dd_HHmm", BJ));

    private static SimpleDateFormat fmt(String p, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
        f.setTimeZone(tz);
        f.setLenient(false);
        return f;
    }
    static String isoUtc(long ms) { return ISO_UTC.get().format(new Date(ms)); }
    static String beijing(long ms) { return BJ_TEXT.get().format(new Date(ms)); }
    /** 列表显示时间：同年「12月24日 10:00」，跨年带年份「2025年12月24日 10:00」（补记旧账不混淆）。 */
    static String beijingSmart(long ms, long nowMs) {
        if (ms <= 0) return "";
        Calendar c = Calendar.getInstance(BJ); c.setTimeInMillis(ms);
        Calendar n = Calendar.getInstance(BJ); n.setTimeInMillis(nowMs);
        String base = beijing(ms);
        return c.get(Calendar.YEAR) == n.get(Calendar.YEAR)
            ? base : c.get(Calendar.YEAR) + "年" + base;
    }
    /** 选择器回填/解析用「yyyy-MM-dd HH:mm」（北京时间）；非法返回 -1。 */
    static String dateTimeText(long ms) {
        return fmt("yyyy-MM-dd HH:mm", BJ).format(new Date(ms));
    }
    static long parseDateTimeText(String s) {
        if (s == null) return -1;
        try { return fmt("yyyy-MM-dd HH:mm", BJ).parse(s.trim()).getTime(); }
        catch (Exception e) { return -1; }
    }
    /** 账目按发生时间倒序（新在前），同时间按 id 倒序；补记旧账排到对应位置。 */
    static List<JSONObject> sortTxsDesc(JSONArray txs) {
        List<JSONObject> r = new ArrayList<>();
        if (txs != null) for (int i = 0; i < txs.length(); i++) {
            JSONObject t = txs.optJSONObject(i);
            if (t != null) r.add(t);
        }
        r.sort((x, y) -> {
            int d = Long.compare(parseIso(y.optString("occurred_at")),
                parseIso(x.optString("occurred_at")));
            return d != 0 ? d : Long.compare(y.optLong("id"), x.optLong("id"));
        });
        return r;
    }
    static String backupStamp(long ms) { return STAMP.get().format(new Date(ms)); }
    static long parseIso(String s) {
        if (s == null || s.isEmpty()) return 0;
        try { return ISO_UTC.get().parse(s).getTime(); }
        catch (Exception e) {
            try { return ISO_UTC_S.get().parse(s).getTime(); }
            catch (Exception e2) { return 0; }
        }
    }
    static String currentYm(long nowMs) {
        Calendar c = Calendar.getInstance(BJ);
        c.setTimeInMillis(nowMs);
        return String.format(Locale.US, "%04d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
    }

    /**
     * 话费预计充值推算：按余额、月租、每月扣费日算余额能撑几次扣费、
     * 预计哪天扣费时余额不足需充值。返回 {可撑月数, 需充值日期ms(无扣费日为-1), 距需充值天数(无扣费日为-1)}；
     * 月租<=0 返回 null（无法推算）。扣费日按北京时间、月末钳位（如31号在2月按28/29号）；
     * 今天正好是扣费日按今天还要扣一次算。余额为负按0次。
     */
    static long[] phoneForecast(long balanceCents, long feeCents, int billingDay, long nowMs) {
        if (feeCents <= 0) return null;
        long covered = balanceCents <= 0 ? 0 : balanceCents / feeCents;
        if (billingDay < 1 || billingDay > 31) return new long[]{covered, -1, -1};
        Calendar now = Calendar.getInstance(BJ);
        now.setTimeInMillis(nowMs);
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.set(Calendar.DAY_OF_MONTH,
            Math.min(billingDay, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        if (c.getTimeInMillis() < startOfDayMs(now)) {
            c.add(Calendar.MONTH, 1);
            c.set(Calendar.DAY_OF_MONTH,
                Math.min(billingDay, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        }
        // 前 covered 次扣费够扣，第 covered+1 次（再加 covered 个月）余额不足
        c.add(Calendar.MONTH, (int) Math.min(covered, 12000));
        c.set(Calendar.DAY_OF_MONTH,
            Math.min(billingDay, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        long needMs = c.getTimeInMillis();
        long days = (needMs - startOfDayMs(now)) / 86400000L;
        return new long[]{covered, needMs, days};
    }
    private static long startOfDayMs(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.set(Calendar.HOUR_OF_DAY, 0); x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }
    /** 预计充值日期文案：同年「3月5日」，跨年带年份「2027年1月5日」。 */
    static String forecastDateText(long needMs, long nowMs) {
        Calendar n = Calendar.getInstance(BJ); n.setTimeInMillis(nowMs);
        Calendar c = Calendar.getInstance(BJ); c.setTimeInMillis(needMs);
        String md = (c.get(Calendar.MONTH) + 1) + "月" + c.get(Calendar.DAY_OF_MONTH) + "日";
        return c.get(Calendar.YEAR) == n.get(Calendar.YEAR)
            ? md : c.get(Calendar.YEAR) + "年" + md;
    }

    // ---------- 基础查找（容忍脏数据：非对象元素跳过） ----------
    static JSONObject findById(JSONArray a, long id) {
        if (a == null) return null;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("id") == id) return o;
        }
        return null;
    }
    static long nextId(JSONArray a) {
        long m = 0;
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) m = Math.max(m, o.optLong("id"));
        }
        return m + 1;
    }
    static boolean isFreeTopup(JSONObject t) {
        return t != null && t.optBoolean("free_topup");
    }
    /** 充话费到账金额（分）：有 credited_cents 用它（优惠充值），否则等于实付 amount_cents。 */
    static long creditedCents(JSONObject t) {
        if (t == null) return 0;
        return !t.isNull("credited_cents")
            ? t.optLong("credited_cents") : t.optLong("amount_cents");
    }
    /** 是否优惠充值（填了到账金额且与实付不同，或显式存了 credited_cents）。 */
    static boolean hasDiscountTopup(JSONObject t) {
        return t != null && !t.isNull("credited_cents")
            && !isFreeTopup(t) && !t.isNull("phone_id");
    }
    /** 优惠差额=到账-实付（分）；正=优惠省了/多到账，负=多付。 */
    static long discountCents(JSONObject t) {
        return hasDiscountTopup(t) ? creditedCents(t) - t.optLong("amount_cents") : 0;
    }
    /** 累计免费领话费（分）：phoneId<0 统计全部手机号，否则只统计该号码的赠记录。 */
    static long freeTopupTotal(JSONArray txs, long phoneId) {
        long sum = 0;
        if (txs != null) for (int i = 0; i < txs.length(); i++) {
            JSONObject t = txs.optJSONObject(i);
            if (t == null || !isFreeTopup(t)) continue;
            if (phoneId >= 0 && (t.isNull("phone_id")
                    || t.optLong("phone_id") != phoneId)) continue;
            sum += creditedCents(t);
        }
        return sum;
    }

    /**
     * 账目对余额/欠款/话费的影响，sign=+1 应用，-1 撤销（严格互逆）。
     * expense: 余额账号扣余额 / 信用账号加欠款（扣实付 amount_cents）；带 phone_id 时
     *          话费余额加到账 credited_cents（优惠充值：充10到账12实付10到账12、
     *          充10只需9实付9到账10；无 credited_cents 时到账=实付）；
     *          free_topup 只加话费，不动账号。支出只记实付。
     * income:  余额账号加余额 / 信用账号减欠款。
     * repayment: 余额账号扣余额，信用账号减欠款（净资产不变）。
     * transfer: 账号间转账。手续费从转账金额里扣：转出扣金额（余额类减余额、信用类加欠款，
     *          如花呗转 500 欠款加 500），转入到账（金额-手续费 fee_cents）（余额类加余额、
     *          信用类减欠款，超额欠款为负=溢缴款，与超额还款一致，不拦截以保证编辑/删除
     *          严格互逆）。净资产只减少手续费。手续费须小于金额（界面拦截、导入清洗）。
     * phone_deduction: 只扣话费余额（充值时已记支出，不重复记）。
     * 账号/号码已删除时对应一侧跳过，不影响其他账号。
     */
    static void applyTx(JSONArray accounts, JSONArray phones, JSONObject t, int sign)
            throws Exception {
        long amt = t.optLong("amount_cents") * sign;
        String kind = t.optString("kind");
        JSONObject acc = findById(accounts, t.optLong("account_id"));
        JSONObject to = t.isNull("to_account_id") ? null
            : findById(accounts, t.optLong("to_account_id"));
        JSONObject ph = t.isNull("phone_id") ? null
            : findById(phones, t.optLong("phone_id"));
        switch (kind) {
            case "expense":
                if (!isFreeTopup(t) && acc != null) {
                    if ("credit".equals(acc.optString("kind")))
                        acc.put("owed_cents", acc.optLong("owed_cents") + amt);
                    else acc.put("balance_cents", acc.optLong("balance_cents") - amt);
                }
                if (ph != null) ph.put("balance_cents",
                    ph.optLong("balance_cents") + creditedCents(t) * sign);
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
            case "transfer": {
                long arrived = amt - t.optLong("fee_cents") * sign; // 到账=金额-手续费
                if (acc != null) {
                    if ("credit".equals(acc.optString("kind")))
                        acc.put("owed_cents", acc.optLong("owed_cents") + amt);
                    else acc.put("balance_cents", acc.optLong("balance_cents") - amt);
                }
                if (to != null) {
                    if ("credit".equals(to.optString("kind")))
                        to.put("owed_cents", to.optLong("owed_cents") - arrived);
                    else to.put("balance_cents", to.optLong("balance_cents") + arrived);
                }
                break;
            }
            case "phone_deduction":
                if (ph != null) ph.put("balance_cents", ph.optLong("balance_cents") - amt);
                break;
        }
    }

    // ---------- 汇总（归档账号不计入；净资产 = 总余额 − 总欠款） ----------
    static long totalBalance(JSONArray accounts) {
        long s = 0;
        if (accounts != null) for (int i = 0; i < accounts.length(); i++) {
            JSONObject a = accounts.optJSONObject(i);
            if (a != null && !a.optBoolean("archived")
                    && "balance".equals(a.optString("kind")))
                s += a.optLong("balance_cents");
        }
        return s;
    }
    static long totalOwed(JSONArray accounts) {
        long s = 0;
        if (accounts != null) for (int i = 0; i < accounts.length(); i++) {
            JSONObject a = accounts.optJSONObject(i);
            if (a != null && !a.optBoolean("archived")
                    && "credit".equals(a.optString("kind")))
                s += a.optLong("owed_cents");
        }
        return s;
    }
    static long netAssets(JSONArray accounts) {
        return totalBalance(accounts) - totalOwed(accounts);
    }

    /** 本月 [支出, 收入]（北京时间）；免费充值不算支出，还款/话费扣费不算收支；
     *  转账本金不算收支，只有手续费计入支出。 */
    static long[] monthSums(JSONArray txs, long nowMs) {
        Calendar now = Calendar.getInstance(BJ);
        now.setTimeInMillis(nowMs);
        return monthSums(txs, now.get(Calendar.YEAR), now.get(Calendar.MONTH));
    }
    static long[] monthSums(JSONArray txs, int year, int month0) {
        long exp = 0, inc = 0;
        if (txs != null) for (int i = 0; i < txs.length(); i++) {
            JSONObject t = txs.optJSONObject(i);
            if (t == null) continue;
            long ms = parseIso(t.optString("occurred_at"));
            if (ms <= 0) continue;
            Calendar tc = Calendar.getInstance(BJ);
            tc.setTimeInMillis(ms);
            if (tc.get(Calendar.YEAR) != year || tc.get(Calendar.MONTH) != month0) continue;
            if ("expense".equals(t.optString("kind")) && !isFreeTopup(t))
                exp += t.optLong("amount_cents");
            else if ("income".equals(t.optString("kind")))
                inc += t.optLong("amount_cents");
            else if ("transfer".equals(t.optString("kind")))
                exp += Math.max(0, t.optLong("fee_cents"));
        }
        return new long[]{exp, inc};
    }

    /** 近 6 个月收支趋势 [6][支出,收入]，单趟扫描（旧实现扫 6 趟）。 */
    static long[][] trend6(JSONArray txs, long nowMs) {
        long[][] trend = new long[6][2];
        Calendar now = Calendar.getInstance(BJ);
        now.setTimeInMillis(nowMs);
        int base = now.get(Calendar.YEAR) * 12 + now.get(Calendar.MONTH) - 5;
        if (txs != null) for (int i = 0; i < txs.length(); i++) {
            JSONObject t = txs.optJSONObject(i);
            if (t == null) continue;
            long ms = parseIso(t.optString("occurred_at"));
            if (ms <= 0) continue;
            Calendar tc = Calendar.getInstance(BJ);
            tc.setTimeInMillis(ms);
            int idx = tc.get(Calendar.YEAR) * 12 + tc.get(Calendar.MONTH) - base;
            if (idx < 0 || idx >= 6) continue;
            if ("expense".equals(t.optString("kind")) && !isFreeTopup(t))
                trend[idx][0] += t.optLong("amount_cents");
            else if ("income".equals(t.optString("kind")))
                trend[idx][1] += t.optLong("amount_cents");
            else if ("transfer".equals(t.optString("kind")))
                trend[idx][0] += Math.max(0, t.optLong("fee_cents"));
        }
        return trend;
    }

    // ---------- 周期账单 ----------
    static boolean recurringDue(JSONObject r, long nowMs) {
        if (r == null || !r.optBoolean("enabled", true)) return false;
        if (currentYm(nowMs).equals(r.optString("last_posted_ym"))) return false;
        Calendar now = Calendar.getInstance(BJ);
        now.setTimeInMillis(nowMs);
        int dueDay = Math.min(Math.max(1, r.optInt("day_of_month", 1)),
            now.getActualMaximum(Calendar.DAY_OF_MONTH));
        return now.get(Calendar.DAY_OF_MONTH) >= dueDay;
    }
    /** 本月是否已生成过该周期账单的账目（防重复双保险）。 */
    static boolean recurringPosted(JSONArray txs, long recurringId, String ym) {
        if (txs != null) for (int i = 0; i < txs.length(); i++) {
            JSONObject t = txs.optJSONObject(i);
            if (t != null && t.optLong("recurring_id", -1) == recurringId
                    && ym.equals(t.optString("recurring_ym"))) return true;
        }
        return false;
    }

    /**
     * 3.3 旧口径迁移（一次性）：旧规则转出扣金额+手续费、转入加全额；
     * 新规则转出扣金额、转入到账金额-手续费。差额：转出侧退回手续费
     * （余额加/欠款减），转入侧扣手续费（余额减/欠款加），净资产不变。
     * data.transfer_fee_rule>=2 时已迁移，返回调整的转账笔数。
     */
    static int migrateTransferFeeRule(JSONObject data) {
        try {
            if (data == null || data.optInt("transfer_fee_rule") >= 2) return 0;
            JSONArray accs = data.optJSONArray("accounts");
            JSONArray txs = data.optJSONArray("transactions");
            int n = 0;
            if (accs != null && txs != null) for (int i = 0; i < txs.length(); i++) {
                JSONObject t = txs.optJSONObject(i);
                if (t == null || !"transfer".equals(t.optString("kind"))) continue;
                long fee = t.optLong("fee_cents");
                if (fee <= 0) continue;
                JSONObject from = findById(accs, t.optLong("account_id"));
                JSONObject to = t.isNull("to_account_id") ? null
                    : findById(accs, t.optLong("to_account_id"));
                if (from != null) {
                    if ("credit".equals(from.optString("kind")))
                        from.put("owed_cents", from.optLong("owed_cents") - fee);
                    else from.put("balance_cents", from.optLong("balance_cents") + fee);
                }
                if (to != null) {
                    if ("credit".equals(to.optString("kind")))
                        to.put("owed_cents", to.optLong("owed_cents") + fee);
                    else to.put("balance_cents", to.optLong("balance_cents") - fee);
                }
                n++;
            }
            data.put("transfer_fee_rule", 2);
            return n;
        } catch (Exception e) { return 0; }
    }

    // ---------- 备份导出/导入 ----------
    static JSONObject buildExport(JSONObject data, long nowMs) throws Exception {
        JSONObject o = new JSONObject();
        o.put("format", "ji-zhang-ben-backup");
        o.put("format_version", 1);
        o.put("transfer_fee_rule", Math.max(2, data.optInt("transfer_fee_rule")));
        o.put("app_name", "记账本");
        o.put("currency", "CNY");
        o.put("exported_at", isoUtc(nowMs));
        SimpleDateFormat f = new SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA);
        f.setTimeZone(BJ);
        o.put("exported_at_beijing", f.format(new Date(nowMs)));
        JSONArray accs = new JSONArray(data.optJSONArray("accounts").toString());
        for (int i = 0; i < accs.length(); i++) {
            JSONObject a = accs.optJSONObject(i);
            if (a == null) continue;
            a.put("balance_yuan", a.optLong("balance_cents") / 100.0);
            a.put("owed_yuan", a.optLong("owed_cents") / 100.0);
            a.put("credit_limit_yuan", a.optLong("credit_limit_cents") / 100.0);
        }
        JSONArray phs = new JSONArray(data.optJSONArray("phones").toString());
        for (int i = 0; i < phs.length(); i++) {
            JSONObject p = phs.optJSONObject(i);
            if (p == null) continue;
            p.put("balance_yuan", p.optLong("balance_cents") / 100.0);
            p.put("monthly_fee_yuan", p.optLong("monthly_fee_cents") / 100.0);
        }
        o.put("accounts", accs);
        o.put("phones", phs);
        o.put("transactions", new JSONArray(data.optJSONArray("transactions").toString()));
        JSONArray rec = data.optJSONArray("recurring_bills");
        o.put("recurring_bills", rec == null ? new JSONArray() : new JSONArray(rec.toString()));
        o.put("notes", new JSONArray(Arrays.asList(
            "金额字段 *_cents 单位是分（整数），*_yuan 单位是元；以 cents 为准。",
            "accounts.kind：balance=余额账号；credit=信用账号（owed_cents 已欠，credit_limit_cents 额度，statement_day 账单日，repayment_day 还款日）。",
            "transactions.kind：expense 支出 / income 收入 / repayment 还款 / phone_deduction 话费扣费 / transfer 账号间转账。",
            "transactions.transfer：account_id=转出账号、to_account_id=转入账号、amount_cents=转账金额；fee_cents（可选）=手续费，从转账金额里扣：转出账号扣转账金额（余额类减余额、信用类加欠款，如花呗转500欠款加500），转入账号到账金额减手续费（信用类减欠款，超额欠款为负表示溢缴款）；手续费须小于金额。transfer_fee_rule=2 表示已按此口径记账，旧备份无此字段导入时自动校正余额。转账本金不计收支，手续费计入支出；旧备份无此 kind/字段不受影响。",
            "transactions.free_topup（可选，true=免费活动充值）：运营商赠送的话费，只加话费余额、不记支出、account_id=0；旧备份无此字段按普通充值处理。累计免费领话费=该手机号全部 free_topup 记录金额合计。",
            "transactions.credited_cents（可选，充话费到账金额，单位分）：充值有优惠时 amount_cents=实付（账号实际扣、记支出），credited_cents=话费实际到账（如充10到账12：实付1000、到账1200；充10只需9：实付900、到账1000），优惠差额=到账-实付（负数=多付）；credited_yuan 为元。旧备份无此字段按到账=实付处理。",
            "phones.carrier（可选）：运营商（移动/联通/电信/广电/其他）；旧备份无此字段时按手机号段自动识别。",
            "recurring_bills（可选）：周期账单规则（name/kind/account_id/amount_cents/day_of_month/category/auto=到期自动记账/enabled/last_posted_ym=上次已记月份防重复）；旧备份无此字段按无周期账单处理。",
            "transactions.occurred_at：账目发生时间（ISO UTC），记账时可自选日期时分、默认当前时间；occurred_at_beijing 为北京时间显示文本。旧备份同字段直接兼容。",
            "transactions.attachment（可选）：账目照片文件名，照片文件存在 App 私有目录、不进 JSON 备份；换机导入后照片不在，账目本身不受影响。",
            "账号和手机号的余额/欠款是导出时的当前值，导入时直接采用。")));
        return o;
    }

    /**
     * 校验并清洗导入备份，返回可直接采用的 data；不是记账本备份返回 null。
     * 清洗：丢弃非对象元素；重复/缺失 id 重新分配（账目引用指向首个同 id 账号）；
     * 负账目金额取绝对值；负额度/负月租归零；未知账号 kind 归为 balance。
     */
    static JSONObject sanitizeBackup(JSONObject o) {
        try {
            if (o == null || !"ji-zhang-ben-backup".equals(o.optString("format"))
                    || o.optJSONArray("accounts") == null
                    || o.optJSONArray("phones") == null
                    || o.optJSONArray("transactions") == null) return null;
            JSONObject nd = new JSONObject();
            JSONArray accs = cleanArray(o.optJSONArray("accounts"));
            for (int i = 0; i < accs.length(); i++) {
                JSONObject a = accs.optJSONObject(i);
                if (!"credit".equals(a.optString("kind"))) a.put("kind", "balance");
                if (a.optLong("credit_limit_cents") < 0) a.put("credit_limit_cents", 0);
            }
            JSONArray phs = cleanArray(o.optJSONArray("phones"));
            for (int i = 0; i < phs.length(); i++) {
                JSONObject p = phs.optJSONObject(i);
                if (p.optLong("monthly_fee_cents") < 0) p.put("monthly_fee_cents", 0);
            }
            JSONArray txs = cleanArray(o.optJSONArray("transactions"));
            for (int i = 0; i < txs.length(); i++) {
                JSONObject t = txs.optJSONObject(i);
                long amt = t.optLong("amount_cents");
                long occMs = parseIso(t.optString("occurred_at"));
                if (occMs > 0) t.put("occurred_at_beijing",
                    beijingSmart(occMs, System.currentTimeMillis()));
                if (amt < 0) {
                    t.put("amount_cents", -amt);
                    t.put("amount_yuan", -amt / 100.0);
                }
                if (t.optLong("fee_cents") < 0) t.put("fee_cents", 0);
                if (!t.isNull("credited_cents")) {
                    long cr = t.optLong("credited_cents");
                    if (cr <= 0) { t.remove("credited_cents"); t.remove("credited_yuan"); }
                    else t.put("credited_yuan", cr / 100.0);
                }
                long amtAbs = Math.abs(t.optLong("amount_cents"));
                if ("transfer".equals(t.optString("kind")) && amtAbs > 0
                        && t.optLong("fee_cents") >= amtAbs) {
                    t.put("fee_cents", amtAbs - 1); // 手续费须小于金额，到账至少1分
                    t.put("fee_yuan", (amtAbs - 1) / 100.0);
                }
            }
            JSONArray rec = o.optJSONArray("recurring_bills");
            nd.put("accounts", accs);
            nd.put("phones", phs);
            nd.put("transactions", txs);
            nd.put("recurring_bills", rec == null ? new JSONArray() : cleanArray(rec));
            if (o.optInt("transfer_fee_rule") >= 2) nd.put("transfer_fee_rule", 2);
            else migrateTransferFeeRule(nd); // 旧口径备份导入时校正余额并打标记
            return nd;
        } catch (Exception e) { return null; }
    }

    /** 深拷贝数组，只保留对象元素，id 缺失/重复的重新分配唯一 id。 */
    private static JSONArray cleanArray(JSONArray src) throws Exception {
        JSONArray out = new JSONArray();
        Set<Long> seen = new HashSet<>();
        long maxId = 0;
        for (int i = 0; i < src.length(); i++) {
            JSONObject o = src.optJSONObject(i);
            if (o != null) maxId = Math.max(maxId, o.optLong("id"));
        }
        for (int i = 0; i < src.length(); i++) {
            JSONObject o = src.optJSONObject(i);
            if (o == null) continue;
            JSONObject c = new JSONObject(o.toString());
            long id = c.optLong("id");
            if (id <= 0 || seen.contains(id)) {
                id = ++maxId;
                c.put("id", id);
            }
            seen.add(id);
            out.put(c);
        }
        return out;
    }

    static String csvCell(String v) {
        return "\"" + (v == null ? "" : v).replace("\"", "\"\"") + "\"";
    }
}
