package com.kk.jizhangben;

import org.json.*;
import java.util.*;

/**
 * 记账核心算法单元测试（JVM 直接跑，无需安卓设备）：
 *   javac -encoding UTF-8 -d /tmp/jzb-test tests/org/json/*.java \
 *     app/src/main/java/com/kk/jizhangben/LedgerCore.java \
 *     tests/com/kk/jizhangben/LedgerCoreTest.java
 *   java -cp /tmp/jzb-test com.kk.jizhangben.LedgerCoreTest
 * 全部通过退出码 0，任一失败打印并退出码 1。
 */
public class LedgerCoreTest {
    static int passed = 0, failed = 0;
    static void eq(String name, long expect, long actual) {
        if (expect == actual) passed++;
        else { failed++; System.out.println("FAIL " + name + " 期望=" + expect + " 实际=" + actual); }
    }
    static void eqs(String name, String expect, String actual) {
        if (expect.equals(actual)) passed++;
        else { failed++; System.out.println("FAIL " + name + " 期望=" + expect + " 实际=" + actual); }
    }
    static void ok(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }

    static JSONObject acc(long id, String kind, long bal, long owed) throws Exception {
        JSONObject a = new JSONObject();
        a.put("id", id); a.put("name", "acc" + id); a.put("kind", kind);
        a.put("balance_cents", bal); a.put("owed_cents", owed);
        a.put("credit_limit_cents", 100000); a.put("archived", false);
        return a;
    }
    static JSONObject phone(long id, long bal, long fee) throws Exception {
        JSONObject p = new JSONObject();
        p.put("id", id); p.put("number", "1380000000" + id);
        p.put("balance_cents", bal); p.put("monthly_fee_cents", fee);
        return p;
    }
    static JSONObject tx(String kind, long accId, Long toId, Long phoneId, long cents)
            throws Exception {
        JSONObject t = new JSONObject();
        t.put("id", 1); t.put("kind", kind); t.put("account_id", accId);
        t.put("to_account_id", toId == null ? JSONObject.NULL : toId);
        t.put("phone_id", phoneId == null ? JSONObject.NULL : phoneId);
        t.put("amount_cents", cents);
        t.put("occurred_at", LedgerCore.isoUtc(
            LedgerCore.parseIso("2026-12-16T02:00:00.000Z"))); // 北京时间 12-16 10:00
        return t;
    }

    public static void main(String[] args) throws Exception {
        // ===== 金额解析精度（旧 Double 实现大额丢分）=====
        eq("parse 0", 0, LedgerCore.parseCents("0"));
        eq("parse 0.01", 1, LedgerCore.parseCents("0.01"));
        eq("parse 12.3", 1230, LedgerCore.parseCents("12.3"));
        eq("parse -12.34", -1234, LedgerCore.parseCents("-12.34"));
        eq("parse 千分位", 123456, LedgerCore.parseCents("1,234.56"));
        eq("parse ¥", 500, LedgerCore.parseCents("¥5"));
        eq("parse 大额精确", 99999999999999L, LedgerCore.parseCents("999999999999.99"));
        eq("parse 浮点陷阱2.675式", 267, LedgerCore.parseCents("2.67"));
        eq("parse 三位小数拒绝", Long.MIN_VALUE, LedgerCore.parseCents("1.005"));
        eq("parse 空拒绝", Long.MIN_VALUE, LedgerCore.parseCents(""));
        eq("parse 字母拒绝", Long.MIN_VALUE, LedgerCore.parseCents("abc"));
        eq("parse .5拒绝", Long.MIN_VALUE, LedgerCore.parseCents(".5"));
        eq("parse 超大拒绝防溢出", Long.MIN_VALUE,
            LedgerCore.parseCents("99999999999999999999"));
        eqs("yuan 0", "¥0.00", LedgerCore.yuan(0));
        eqs("yuan 负", "¥-5,003.83", LedgerCore.yuan(-500383));
        eqs("yuan 大额", "¥999,999,999,999.99", LedgerCore.yuan(99999999999999L));
        eqs("plainYuan", "-1234.56", LedgerCore.plainYuan(-123456));
        eq("parse/plain往返", -500383,
            LedgerCore.parseCents(LedgerCore.plainYuan(-500383)));

        // ===== 支出/收入/还款/话费 =====
        JSONArray accs = new JSONArray(), phs = new JSONArray();
        JSONObject wx = acc(1, "balance", 100000, 0);   // 微信 ¥1000
        JSONObject hb = acc(2, "credit", 0, 50000);     // 花呗欠 ¥500
        accs.put(wx); accs.put(hb);
        JSONObject ph = phone(1, 2000, 3000);           // 话费 ¥20 月租 ¥30
        phs.put(ph);
        eq("初始净资产", 50000, LedgerCore.netAssets(accs));

        LedgerCore.applyTx(accs, phs, tx("expense", 1, null, null, 12345), 1);
        eq("余额支出扣余额", 87655, wx.optLong("balance_cents"));
        LedgerCore.applyTx(accs, phs, tx("expense", 2, null, null, 10000), 1);
        eq("信用支出加欠款", 60000, hb.optLong("owed_cents"));
        eq("支出后净资产", 27655, LedgerCore.netAssets(accs));

        LedgerCore.applyTx(accs, phs, tx("income", 1, null, null, 50000), 1);
        eq("收入加余额", 137655, wx.optLong("balance_cents"));
        LedgerCore.applyTx(accs, phs, tx("income", 2, null, null, 5000), 1);
        eq("收入进信用减欠款", 55000, hb.optLong("owed_cents"));

        long netBefore = LedgerCore.netAssets(accs);
        LedgerCore.applyTx(accs, phs, tx("repayment", 1, 2L, null, 20000), 1);
        eq("还款扣余额", 117655, wx.optLong("balance_cents"));
        eq("还款减欠款", 35000, hb.optLong("owed_cents"));
        eq("还款净资产不变", netBefore, LedgerCore.netAssets(accs));

        // 超额还款（溢缴）：欠款为负，净资产仍不变，不凭空多钱
        LedgerCore.applyTx(accs, phs, tx("repayment", 1, 2L, null, 40000), 1);
        eq("超额还款欠款为负", -5000, hb.optLong("owed_cents"));
        eq("超额还款净资产不变", netBefore, LedgerCore.netAssets(accs));
        LedgerCore.applyTx(accs, phs, tx("repayment", 1, 2L, null, 40000), -1);
        eq("撤销超额还款", 35000, hb.optLong("owed_cents"));

        // 充话费：扣账号 + 加话费
        LedgerCore.applyTx(accs, phs, tx("expense", 1, null, 1L, 5000), 1);
        eq("充话费扣账号", 112655, wx.optLong("balance_cents"));
        eq("充话费加话费", 7000, ph.optLong("balance_cents"));
        // 免费活动充值：只加话费
        JSONObject free = tx("expense", 0, null, 1L, 1000);
        free.put("free_topup", true);
        long balBefore = wx.optLong("balance_cents");
        LedgerCore.applyTx(accs, phs, free, 1);
        eq("免费充值不扣账号", balBefore, wx.optLong("balance_cents"));
        eq("免费充值加话费", 8000, ph.optLong("balance_cents"));
        // 话费月扣：只扣话费
        LedgerCore.applyTx(accs, phs, tx("phone_deduction", 0, null, 1L, 3000), 1);
        eq("月扣扣话费", 5000, ph.optLong("balance_cents"));
        eq("月扣不动账号", balBefore, wx.optLong("balance_cents"));

        // ===== 编辑/删除回滚严格互逆（随机账目往返）=====
        Random rnd = new Random(42);
        String[] kinds = {"expense", "income", "repayment", "phone_deduction"};
        for (int round = 0; round < 200; round++) {
            long wx0 = wx.optLong("balance_cents"), hb0 = hb.optLong("owed_cents");
            long ph0 = ph.optLong("balance_cents");
            String k = kinds[rnd.nextInt(kinds.length)];
            long amt = 1 + rnd.nextInt(100000);
            JSONObject t = tx(k, k.equals("repayment") ? 1 : 1 + rnd.nextInt(2),
                k.equals("repayment") ? 2L : null,
                rnd.nextBoolean() ? 1L : null, amt);
            if (rnd.nextBoolean()) t.put("free_topup", true);
            LedgerCore.applyTx(accs, phs, t, 1);
            LedgerCore.applyTx(accs, phs, t, -1);
            if (wx.optLong("balance_cents") != wx0 || hb.optLong("owed_cents") != hb0
                    || ph.optLong("balance_cents") != ph0) {
                ok("随机往返第" + round + "轮 " + k, false);
                break;
            }
            if (round == 199) ok("随机200笔应用+撤销全部回滚", true);
        }
        // 编辑模拟：撤销旧 -> 改金额/账号 -> 应用新
        JSONObject edit = tx("expense", 1, null, null, 1000);
        LedgerCore.applyTx(accs, phs, edit, 1);
        long wxAfterAdd = wx.optLong("balance_cents");
        LedgerCore.applyTx(accs, phs, edit, -1);
        edit.put("account_id", 2); edit.put("amount_cents", 3000);
        LedgerCore.applyTx(accs, phs, edit, 1);
        eq("编辑换账号旧账号恢复", wxAfterAdd + 1000, wx.optLong("balance_cents"));
        eq("编辑换账号新账号加欠", 38000, hb.optLong("owed_cents"));
        LedgerCore.applyTx(accs, phs, edit, -1);

        // 已删账号的账目撤销不影响别人
        JSONObject ghost = tx("expense", 999, null, null, 7777);
        long netG = LedgerCore.netAssets(accs);
        LedgerCore.applyTx(accs, phs, ghost, 1);
        LedgerCore.applyTx(accs, phs, ghost, -1);
        eq("已删账号账目无影响", netG, LedgerCore.netAssets(accs));

        // 超额度支出：欠款可超额度（真实花呗也会超临时额度），汇总如实反映
        LedgerCore.applyTx(accs, phs, tx("expense", 2, null, null, 200000), 1);
        eq("超额度欠款如实", 235000, hb.optLong("owed_cents"));
        LedgerCore.applyTx(accs, phs, tx("expense", 2, null, null, 200000), -1);

        // 归档账号不计入汇总
        JSONObject arch = acc(3, "balance", 888800, 0);
        arch.put("archived", true);
        accs.put(arch);
        eq("归档不计总余额", 112655, LedgerCore.totalBalance(accs));
        eq("总欠款", 35000, LedgerCore.totalOwed(accs));
        eq("净资产=余额-欠款", 77655, LedgerCore.netAssets(accs));

        // ===== 本月收支/趋势（北京时间跨月边界）=====
        JSONArray txs = new JSONArray();
        JSONObject t1 = tx("expense", 1, null, null, 1000);           // 12月
        JSONObject t2 = tx("income", 1, null, null, 2000);
        JSONObject t3 = tx("expense", 0, null, 1L, 500); t3.put("free_topup", true);
        JSONObject t4 = tx("repayment", 1, 2L, null, 3000);
        JSONObject t5 = tx("phone_deduction", 0, null, 1L, 3000);
        JSONObject t6 = tx("expense", 1, null, null, 9999);
        t6.put("occurred_at", "2026-11-30T16:30:00.000Z"); // 北京 12-01 00:30，算12月
        JSONObject t7 = tx("expense", 1, null, null, 8888);
        t7.put("occurred_at", "2026-11-30T15:30:00.000Z"); // 北京 11-30 23:30，算11月
        for (JSONObject t : new JSONObject[]{t1, t2, t3, t4, t5, t6, t7}) txs.put(t);
        long[] ms = LedgerCore.monthSums(txs, 2026, 11);
        eq("本月支出(免费/还款/扣费不算,跨月按北京)", 1000 + 9999, ms[0]);
        eq("本月收入", 2000, ms[1]);
        long[][] trend = LedgerCore.trend6(txs,
            LedgerCore.parseIso("2026-12-16T02:00:00.000Z"));
        eq("趋势本月支出", 10999, trend[5][0]);
        eq("趋势上月支出", 8888, trend[4][0]);
        eq("趋势本月收入", 2000, trend[5][1]);

        // ===== 周期账单防重复 =====
        JSONObject r = new JSONObject();
        r.put("id", 7); r.put("enabled", true); r.put("day_of_month", 31);
        r.put("last_posted_ym", "");
        long feb28 = LedgerCore.parseIso("2026-02-28T02:00:00.000Z"); // 北京2-28
        ok("周期31号在2月28日到期", LedgerCore.recurringDue(r, feb28));
        long feb27 = LedgerCore.parseIso("2026-02-27T02:00:00.000Z");
        ok("周期31号2月27日未到期(钳到28)", !LedgerCore.recurringDue(r, feb27));
        r.put("last_posted_ym", "2026-02");
        ok("周期本月已记不再到期", !LedgerCore.recurringDue(r, feb28));
        r.put("last_posted_ym", ""); r.put("enabled", false);
        ok("周期停用不到期", !LedgerCore.recurringDue(r, feb28));
        JSONObject posted = tx("expense", 1, null, null, 100);
        posted.put("recurring_id", 7); posted.put("recurring_ym", "2026-02");
        JSONArray txs2 = new JSONArray(); txs2.put(posted);
        ok("周期已生成账目检测", LedgerCore.recurringPosted(txs2, 7, "2026-02"));
        ok("周期下月未生成", !LedgerCore.recurringPosted(txs2, 7, "2026-03"));

        // ===== 备份导出->导入往返 =====
        JSONObject data = new JSONObject();
        data.put("accounts", accs); data.put("phones", phs);
        data.put("transactions", txs);
        data.put("recurring_bills", new JSONArray());
        long now = LedgerCore.parseIso("2026-12-16T02:00:00.000Z");
        JSONObject exp = LedgerCore.buildExport(data, now);
        // 模拟写文件再读回
        JSONObject back = new JSONObject(exp.toString(2));
        JSONObject clean = LedgerCore.sanitizeBackup(back);
        ok("备份往返可导入", clean != null);
        eq("备份往返净资产一致", LedgerCore.netAssets(accs),
            LedgerCore.netAssets(clean.optJSONArray("accounts")));
        eq("备份往返账目数", txs.length(), clean.optJSONArray("transactions").length());
        eq("备份往返话费一致", ph.optLong("balance_cents"),
            clean.optJSONArray("phones").optJSONObject(0).optLong("balance_cents"));

        // 脏备份清洗
        JSONObject dirty = new JSONObject(
            "{\"format\":\"ji-zhang-ben-backup\",\"accounts\":["
            + "{\"id\":1,\"kind\":\"balance\",\"balance_cents\":1000},"
            + "{\"id\":1,\"kind\":\"weird\",\"balance_cents\":2000},"
            + "\"junk\",{\"kind\":\"credit\",\"owed_cents\":500,\"credit_limit_cents\":-9}],"
            + "\"phones\":[{\"id\":1,\"balance_cents\":100,\"monthly_fee_cents\":-5}],"
            + "\"transactions\":[{\"id\":1,\"kind\":\"expense\",\"account_id\":1,"
            + "\"amount_cents\":-1234},42]}");
        JSONObject dc = LedgerCore.sanitizeBackup(dirty);
        ok("脏备份可清洗导入", dc != null);
        eq("脏备份丢非对象账号", 3, dc.optJSONArray("accounts").length());
        ok("脏备份重复id已重分配",
            dc.optJSONArray("accounts").optJSONObject(1).optLong("id") != 1);
        eqs("脏备份未知kind归balance", "balance",
            dc.optJSONArray("accounts").optJSONObject(1).optString("kind"));
        eq("脏备份负额度归零", 0,
            dc.optJSONArray("accounts").optJSONObject(2).optLong("credit_limit_cents"));
        eq("脏备份负月租归零", 0,
            dc.optJSONArray("phones").optJSONObject(0).optLong("monthly_fee_cents"));
        eq("脏备份负账目金额取绝对值", 1234,
            dc.optJSONArray("transactions").optJSONObject(0).optLong("amount_cents"));
        eq("脏备份丢非对象账目", 1, dc.optJSONArray("transactions").length());
        ok("非备份文件拒绝", LedgerCore.sanitizeBackup(
            new JSONObject("{\"format\":\"other\"}")) == null);
        ok("缺数组拒绝", LedgerCore.sanitizeBackup(
            new JSONObject("{\"format\":\"ji-zhang-ben-backup\"}")) == null);

        // id 分配容忍脏元素
        JSONArray dirtyArr = new JSONArray("[{\"id\":5},\"x\",{\"id\":9}]");
        eq("nextId跳过脏元素", 10, LedgerCore.nextId(dirtyArr));
        ok("findById跳过脏元素", LedgerCore.findById(dirtyArr, 9) != null);

        // 日期往返
        eq("iso往返", now, LedgerCore.parseIso(LedgerCore.isoUtc(now)));
        eqs("备份时间戳", "2026-12-16_1000", LedgerCore.backupStamp(now));
        eq("坏日期返回0", 0, LedgerCore.parseIso("not-a-date"));

        // ===== 话费预计充值推算 =====
        // 2026-12-16 北京时间10:00 = UTC02:00
        long t1216 = LedgerCore.parseIso("2026-12-16T02:00:00.000Z");
        long[] f1 = LedgerCore.phoneForecast(10000, 3000, 5, t1216); // 余额100月租30每月5号
        eq("话费可撑月数", 3, f1[0]);
        eqs("话费预计充值日", "2027年4月5日", LedgerCore.forecastDateText(f1[1], t1216));
        long[] f2 = LedgerCore.phoneForecast(2000, 3000, 20, t1216); // 不够一次
        eq("话费不够扣月数0", 0, f2[0]);
        eqs("话费不够扣预计日", "12月20日", LedgerCore.forecastDateText(f2[1], t1216));
        eq("话费不够扣剩天数", 4, f2[2]);
        long[] f3 = LedgerCore.phoneForecast(9000, 3000, 16, t1216); // 今天扣费日,正好3次
        eq("话费正好整月", 3, f3[0]);
        eqs("话费今天扣费推算", "2027年3月16日", LedgerCore.forecastDateText(f3[1], t1216));
        long[] f4 = LedgerCore.phoneForecast(6000, 3000, 31,
            LedgerCore.parseIso("2027-01-15T02:00:00.000Z")); // 31号月末钳位
        eqs("话费31号钳位2月", "3月31日",
            LedgerCore.forecastDateText(f4[1], LedgerCore.parseIso("2027-01-15T02:00:00.000Z")));
        long[] f5 = LedgerCore.phoneForecast(10000, 3000, 0, t1216); // 未设扣费日
        eq("话费无扣费日月数", 3, f5[0]);
        eq("话费无扣费日无日期", -1, f5[1]);
        ok("话费月租0不推算", LedgerCore.phoneForecast(10000, 0, 5, t1216) == null);
        long[] f6 = LedgerCore.phoneForecast(-500, 3000, 5, t1216); // 负余额
        eq("话费负余额月数0", 0, f6[0]);
        eqs("话费负余额预计日", "2027年1月5日", LedgerCore.forecastDateText(f6[1], t1216));
        long[] f7 = LedgerCore.phoneForecast(2999, 3000, 1, t1216); // 差1分不够
        eq("话费差1分月数0", 0, f7[0]);


        // ===== 记账自选时间（3.2）=====
        long sel = LedgerCore.parseDateTimeText("2025-01-02 03:04");
        eqs("自选时间回填文本", "2025-01-02 03:04", LedgerCore.dateTimeText(sel));
        eq("自选时间北京时间转UTC", LedgerCore.parseIso("2025-01-01T19:04:00.000Z"), sel);
        eq("自选时间非法返回-1", -1, LedgerCore.parseDateTimeText("2025-13-40 25:99"));
        eq("自选时间空返回-1", -1, LedgerCore.parseDateTimeText(""));
        long now26 = LedgerCore.parseIso("2026-12-24T02:00:00.000Z"); // 北京12-24 10:00
        eqs("同年显示不带年", "12月24日 10:00", LedgerCore.beijingSmart(now26, now26));
        eqs("跨年显示带年", "2025年1月2日 03:04", LedgerCore.beijingSmart(sel, now26));
        eqs("坏时间显示空", "", LedgerCore.beijingSmart(0, now26));
        // 补记旧账排序：按发生时间倒序，同时间 id 大在前
        JSONArray sortArr = new JSONArray();
        String[] occ = {"2026-12-20T02:00:00.000Z","2025-01-01T19:04:00.000Z",
            "2026-12-24T02:00:00.000Z","2026-12-24T02:00:00.000Z"};
        for (int i = 0; i < occ.length; i++) {
            JSONObject t = tx("expense", 1, null, null, 100);
            t.put("id", i + 1); t.put("occurred_at", occ[i]); sortArr.put(t);
        }
        java.util.List<JSONObject> sorted = LedgerCore.sortTxsDesc(sortArr);
        eq("排序最新在前", 4, sorted.get(0).optLong("id"));
        eq("排序同时间id次之", 3, sorted.get(1).optLong("id"));
        eq("排序中间", 1, sorted.get(2).optLong("id"));
        eq("排序补记旧账最后", 2, sorted.get(3).optLong("id"));
        // 旧备份导入：occurred_at 保留、显示文本刷新为带年
        JSONObject oldBk = new JSONObject();
        oldBk.put("format", "ji-zhang-ben-backup"); oldBk.put("format_version", 1);
        oldBk.put("accounts", new JSONArray()); oldBk.put("phones", new JSONArray());
        JSONObject oldTx = tx("expense", 1, null, null, 500);
        oldTx.put("occurred_at", "2025-01-01T19:04:00.000Z");
        oldTx.put("occurred_at_beijing", "1月2日 03:04");
        oldBk.put("transactions", new JSONArray().put(oldTx));
        JSONObject cleaned = LedgerCore.sanitizeBackup(oldBk);
        ok("旧备份可导入", cleaned != null);
        eqs("旧备份时间保留", "2025-01-01T19:04:00.000Z",
            cleaned.optJSONArray("transactions").optJSONObject(0).optString("occurred_at"));
        ok("旧备份显示带年", cleaned.optJSONArray("transactions").optJSONObject(0)
            .optString("occurred_at_beijing").startsWith("2025年"));

        // ===== 账号间转账（3.3）=====
        JSONObject wx2 = acc(1, "balance", 100000, 0);   // 微信 1000
        JSONObject bank = acc(2, "balance", 50000, 0);  // 储蓄卡 500
        JSONObject hb2 = acc(3, "credit", 0, 20000);    // 花呗欠 200
        JSONObject card = acc(4, "credit", 0, 30000);   // 信用卡欠 300
        JSONArray accs2 = new JSONArray().put(wx2).put(bank).put(hb2).put(card);
        JSONArray noPhones = new JSONArray();
        long net0 = LedgerCore.netAssets(accs2); // 1500-500=1000
        // 余额→余额 无手续费
        JSONObject tr1 = tx("transfer", 1, 2L, null, 30000);
        LedgerCore.applyTx(accs2, noPhones, tr1, 1);
        eq("转账余额转出扣款", 70000, wx2.optLong("balance_cents"));
        eq("转账余额转入加款", 80000, bank.optLong("balance_cents"));
        eq("转账无手续费净资产不变", net0, LedgerCore.netAssets(accs2));
        // 花呗→余额 带手续费 6 元：欠款加 500，到账 494，净资产减手续费
        JSONObject tr2 = tx("transfer", 3, 1L, null, 50000);
        tr2.put("fee_cents", 600);
        LedgerCore.applyTx(accs2, noPhones, tr2, 1);
        eq("花呗转出欠款只加金额", 20000 + 50000, hb2.optLong("owed_cents"));
        eq("花呗转入到账金额减手续费", 70000 + 49400, wx2.optLong("balance_cents"));
        eq("转账净资产只减手续费", net0 - 600, LedgerCore.netAssets(accs2));
        // 余额→信用（相当于还款）带手续费
        JSONObject tr3 = tx("transfer", 2, 4L, null, 10000);
        tr3.put("fee_cents", 100);
        LedgerCore.applyTx(accs2, noPhones, tr3, 1);
        eq("余额转信用只扣金额", 80000 - 10000, bank.optLong("balance_cents"));
        eq("余额转信用减欠款到账额", 30000 - 9900, card.optLong("owed_cents"));
        // 信用→信用 超额转入欠款为负（溢缴款，不拦截）
        JSONObject tr4 = tx("transfer", 3, 4L, null, 25000);
        LedgerCore.applyTx(accs2, noPhones, tr4, 1);
        eq("信用转信用转出加欠款", 70000 + 25000, hb2.optLong("owed_cents"));
        eq("信用转入超额欠款为负", 20100 - 25000, card.optLong("owed_cents"));
        // 删除回滚：逐笔撤销恢复初始
        LedgerCore.applyTx(accs2, noPhones, tr4, -1);
        LedgerCore.applyTx(accs2, noPhones, tr3, -1);
        LedgerCore.applyTx(accs2, noPhones, tr2, -1);
        LedgerCore.applyTx(accs2, noPhones, tr1, -1);
        eq("转账删除回滚余额1", 100000, wx2.optLong("balance_cents"));
        eq("转账删除回滚余额2", 50000, bank.optLong("balance_cents"));
        eq("转账删除回滚欠款1", 20000, hb2.optLong("owed_cents"));
        eq("转账删除回滚欠款2", 30000, card.optLong("owed_cents"));
        // 编辑回滚：旧转账撤销后改金额/手续费/方向再应用
        LedgerCore.applyTx(accs2, noPhones, tr2, 1); // 花呗→微信 500 手续费6到账494
        LedgerCore.applyTx(accs2, noPhones, tr2, -1);
        tr2.put("account_id", 1); tr2.put("to_account_id", 3);
        tr2.put("amount_cents", 20000); tr2.put("fee_cents", 0);
        LedgerCore.applyTx(accs2, noPhones, tr2, 1); // 改为微信→花呗 200 无手续费
        eq("转账编辑回滚转出", 80000, wx2.optLong("balance_cents"));
        eq("转账编辑回滚转入欠款", 0, hb2.optLong("owed_cents"));
        LedgerCore.applyTx(accs2, noPhones, tr2, -1);
        eq("转账编辑后删除恢复", net0, LedgerCore.netAssets(accs2));
        // 已删账号一侧跳过，另一侧照常
        JSONObject tr5 = tx("transfer", 99, 1L, null, 10000);
        tr5.put("fee_cents", 50);
        LedgerCore.applyTx(accs2, noPhones, tr5, 1);
        eq("转账转出已删转入到账扣手续费", 100000 + 9950, wx2.optLong("balance_cents"));
        LedgerCore.applyTx(accs2, noPhones, tr5, -1);
        eq("转账已删侧撤销恢复", 100000, wx2.optLong("balance_cents"));
        // 统计：本金不计收支，手续费计支出（monthSums + trend6）
        JSONArray statTxs = new JSONArray();
        JSONObject st1 = tx("transfer", 3, 1L, null, 50000);
        st1.put("fee_cents", 600); statTxs.put(st1);
        JSONObject st2 = tx("transfer", 1, 2L, null, 30000); statTxs.put(st2); // 无手续费
        statTxs.put(tx("expense", 1, null, null, 1000));
        statTxs.put(tx("income", 1, null, null, 2000));
        long[] ms2 = LedgerCore.monthSums(statTxs, 2026, 11); // tx() 时间为北京12月
        eq("统计转账本金不计手续费计支出", 1600, ms2[0]);
        eq("统计转账不计收入", 2000, ms2[1]);
        long[][] tr6 = LedgerCore.trend6(statTxs,
            LedgerCore.parseIso("2026-12-16T02:00:00.000Z"));
        eq("趋势手续费计支出", 1600, tr6[5][0]);
        eq("趋势转账不计收入", 2000, tr6[5][1]);
        // 旧备份（无 transfer/fee 字段）导入不受影响；新备份往返保留 fee
        JSONObject bk2 = new JSONObject();
        bk2.put("format", "ji-zhang-ben-backup"); bk2.put("format_version", 1);
        bk2.put("accounts", new JSONArray().put(acc(1, "balance", 1000, 0)));
        bk2.put("phones", new JSONArray());
        bk2.put("transactions", new JSONArray().put(tx("expense", 1, null, null, 500)));
        ok("旧备份无转账字段可导入", LedgerCore.sanitizeBackup(bk2) != null);
        JSONObject data2 = new JSONObject();
        data2.put("accounts", accs2); data2.put("phones", new JSONArray());
        JSONObject feeTx = tx("transfer", 3, 1L, null, 50000);
        feeTx.put("fee_cents", 600); feeTx.put("category", "转账");
        data2.put("transactions", new JSONArray().put(feeTx));
        JSONObject exp2 = LedgerCore.buildExport(data2, now26);
        eq("导出format_version仍为1", 1, exp2.optInt("format_version"));
        JSONObject reImp = LedgerCore.sanitizeBackup(exp2);
        ok("含转账备份可再导入", reImp != null);
        eq("往返保留手续费", 600, reImp.optJSONArray("transactions")
            .optJSONObject(0).optLong("fee_cents"));
        eqs("往返保留transfer kind", "transfer", reImp.optJSONArray("transactions")
            .optJSONObject(0).optString("kind"));
        // 脏备份负手续费归零
        JSONObject dirtyFee = new JSONObject(
            "{\"format\":\"ji-zhang-ben-backup\",\"accounts\":[],\"phones\":[],"
            + "\"transactions\":[{\"id\":1,\"kind\":\"transfer\",\"account_id\":1,"
            + "\"to_account_id\":2,\"amount_cents\":1000,\"fee_cents\":-50}]}");
        eq("脏备份负手续费归零", 0, LedgerCore.sanitizeBackup(dirtyFee)
            .optJSONArray("transactions").optJSONObject(0).optLong("fee_cents"));


        // ===== 3.4 手续费从金额里扣：迁移与校验 =====
        // 旧口径数据迁移：花呗转500手续费5，旧记欠款+505/到账500，迁移后欠款+500/到账495
        JSONObject migHb = acc(1, "credit", 0, 50500);
        JSONObject migWx = acc(2, "balance", 50000, 0);
        JSONObject migTx = tx("transfer", 1, 2L, null, 50000);
        migTx.put("fee_cents", 500);
        JSONObject migData = new JSONObject();
        migData.put("accounts", new JSONArray().put(migHb).put(migWx));
        migData.put("phones", new JSONArray());
        migData.put("transactions", new JSONArray().put(migTx));
        long migNet = LedgerCore.netAssets(migData.optJSONArray("accounts"));
        eq("迁移调整笔数", 1, LedgerCore.migrateTransferFeeRule(migData));
        eq("迁移后花呗欠款只加金额", 50000, migHb.optLong("owed_cents"));
        eq("迁移后到账四百九十五", 49500, migWx.optLong("balance_cents"));
        eq("迁移净资产不变", migNet,
            LedgerCore.netAssets(migData.optJSONArray("accounts")));
        eq("迁移只跑一次", 0, LedgerCore.migrateTransferFeeRule(migData));
        eq("迁移后余额不再变", 49500, migWx.optLong("balance_cents"));
        // 旧备份（无 transfer_fee_rule）导入自动迁移；新备份往返不重复迁移
        JSONObject migOldBk = new JSONObject();
        migOldBk.put("format", "ji-zhang-ben-backup"); migOldBk.put("format_version", 1);
        migOldBk.put("accounts", new JSONArray()
            .put(acc(1, "credit", 0, 50500)).put(acc(2, "balance", 50000, 0)));
        migOldBk.put("phones", new JSONArray());
        JSONObject migOldTx = tx("transfer", 1, 2L, null, 50000);
        migOldTx.put("fee_cents", 500);
        migOldBk.put("transactions", new JSONArray().put(migOldTx));
        JSONObject impOld = LedgerCore.sanitizeBackup(migOldBk);
        eq("旧备份导入迁移欠款", 50000,
            impOld.optJSONArray("accounts").optJSONObject(0).optLong("owed_cents"));
        eq("旧备份导入迁移到账", 49500,
            impOld.optJSONArray("accounts").optJSONObject(1).optLong("balance_cents"));
        JSONObject expNew = LedgerCore.buildExport(impOld, now26);
        eq("导出带新口径标记", 2, expNew.optInt("transfer_fee_rule"));
        JSONObject impNew = LedgerCore.sanitizeBackup(expNew);
        eq("新备份导入不重复迁移", 49500,
            impNew.optJSONArray("accounts").optJSONObject(1).optLong("balance_cents"));
        // 手续费>=金额的脏备份清洗：手续费压到金额-1分，到账至少1分
        JSONObject dirtyBigFee = new JSONObject(
            "{\"format\":\"ji-zhang-ben-backup\",\"transfer_fee_rule\":2,"
            + "\"accounts\":[],\"phones\":[],"
            + "\"transactions\":[{\"id\":1,\"kind\":\"transfer\",\"account_id\":1,"
            + "\"to_account_id\":2,\"amount_cents\":1000,\"fee_cents\":1000}]}");
        eq("手续费等于金额清洗", 999, LedgerCore.sanitizeBackup(dirtyBigFee)
            .optJSONArray("transactions").optJSONObject(0).optLong("fee_cents"));

        // ===== 3.5 充值优惠（Boss例子）+ 免费领话费统计 =====
        // 例1 充10到账12：实付1000到账1200，账号扣10、话费加12、优惠2、支出记10
        JSONArray dAccs = new JSONArray().put(acc(1, "balance", 100000, 0));
        JSONArray dPhs = new JSONArray().put(phone(1, 5000, 3000));
        JSONObject d1 = tx("expense", 1, null, 1L, 1000);
        d1.put("credited_cents", 1200);
        LedgerCore.applyTx(dAccs, dPhs, d1, 1);
        eq("充10到账12账号扣实付10", 99000, dAccs.optJSONObject(0).optLong("balance_cents"));
        eq("充10到账12话费加12", 6200, dPhs.optJSONObject(0).optLong("balance_cents"));
        eq("充10到账12优惠2元", 200, LedgerCore.discountCents(d1));
        ok("充10到账12识别优惠", LedgerCore.hasDiscountTopup(d1));
        eq("优惠支出只记实付", 1000,
            LedgerCore.monthSums(new JSONArray().put(d1), 2026, 11)[0]);
        LedgerCore.applyTx(dAccs, dPhs, d1, -1);
        eq("优惠删除回滚账号", 100000, dAccs.optJSONObject(0).optLong("balance_cents"));
        eq("优惠删除回滚话费", 5000, dPhs.optJSONObject(0).optLong("balance_cents"));
        // 例2 充10只需9：实付900到账1000，账号扣9、话费加10、优惠1
        JSONObject d2 = tx("expense", 1, null, 1L, 900);
        d2.put("credited_cents", 1000);
        LedgerCore.applyTx(dAccs, dPhs, d2, 1);
        eq("充10只需9账号扣9", 99100, dAccs.optJSONObject(0).optLong("balance_cents"));
        eq("充10只需9话费加10", 6000, dPhs.optJSONObject(0).optLong("balance_cents"));
        eq("充10只需9优惠1元", 100, LedgerCore.discountCents(d2));
        // 到账小于实付不限制，差额为负（多付）；信用账号充优惠加欠实付
        JSONObject d3 = tx("expense", 2, null, 1L, 1000);
        d3.put("credited_cents", 800);
        eq("到账小于实付差额负", -200, LedgerCore.discountCents(d3));
        JSONArray cAccs = new JSONArray().put(acc(2, "credit", 0, 50000));
        LedgerCore.applyTx(cAccs, dPhs, d3, 1);
        eq("花呗充优惠欠款加实付", 51000, cAccs.optJSONObject(0).optLong("owed_cents"));
        // 无 credited 旧记录到账=实付
        JSONObject d4 = tx("expense", 1, null, 1L, 2000);
        eq("旧记录到账等于实付", 2000, LedgerCore.creditedCents(d4));
        ok("旧记录非优惠", !LedgerCore.hasDiscountTopup(d4));
        // 免费领统计：按号码/全部，编辑删除后自动跟随（纯合计）
        JSONObject g1 = tx("expense", 0, null, 1L, 500); g1.put("free_topup", true);
        JSONObject g2 = tx("expense", 0, null, 1L, 300); g2.put("free_topup", true);
        JSONObject g3 = tx("expense", 0, null, 2L, 700); g3.put("free_topup", true);
        JSONArray fTxs = new JSONArray().put(g1).put(g2).put(g3).put(d4);
        eq("免费领按号码统计", 800, LedgerCore.freeTopupTotal(fTxs, 1));
        eq("免费领全部统计", 1500, LedgerCore.freeTopupTotal(fTxs, -1));
        g1.put("amount_cents", 600); // 编辑赠记录金额
        eq("编辑赠记录统计跟随", 900, LedgerCore.freeTopupTotal(fTxs, 1));
        fTxs.remove(1); // 删除一条赠记录
        eq("删除赠记录统计跟随", 600, LedgerCore.freeTopupTotal(fTxs, 1));
        // 备份往返：credited 保留；旧备份无字段可导入；脏 credited 清洗
        JSONObject bk35 = new JSONObject();
        bk35.put("format", "ji-zhang-ben-backup"); bk35.put("format_version", 1);
        bk35.put("transfer_fee_rule", 2);
        bk35.put("accounts", new JSONArray().put(acc(1, "balance", 99000, 0)));
        bk35.put("phones", new JSONArray().put(phone(1, 6200, 3000)));
        bk35.put("transactions", new JSONArray().put(d1).put(g2));
        JSONObject imp35 = LedgerCore.sanitizeBackup(bk35);
        eq("备份导入credited保留", 1200, imp35.optJSONArray("transactions")
            .optJSONObject(0).optLong("credited_cents"));
        eq("旧备份导入免费统计", 300,
            LedgerCore.freeTopupTotal(imp35.optJSONArray("transactions"), -1));
        JSONObject exp35 = LedgerCore.buildExport(imp35, now26);
        eq("导出credited不丢", 1200, LedgerCore.sanitizeBackup(exp35)
            .optJSONArray("transactions").optJSONObject(0).optLong("credited_cents"));
        JSONObject dirtyCr = new JSONObject(
            "{\"format\":\"ji-zhang-ben-backup\",\"transfer_fee_rule\":2,"
            + "\"accounts\":[],\"phones\":[],"
            + "\"transactions\":[{\"id\":1,\"kind\":\"expense\",\"account_id\":1,"
            + "\"phone_id\":1,\"amount_cents\":1000,\"credited_cents\":-5}]}");
        ok("脏credited清洗移除", LedgerCore.sanitizeBackup(dirtyCr)
            .optJSONArray("transactions").optJSONObject(0).isNull("credited_cents"));

        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) System.exit(1);
    }
}
