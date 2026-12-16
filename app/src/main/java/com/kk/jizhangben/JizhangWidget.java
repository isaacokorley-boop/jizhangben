package com.kk.jizhangben;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 桌面小组件：净资产 / 总欠款 / 本月支出，点击打开记账本。
 *  注意：RemoteViews 只支持带 @RemoteView 的控件（LinearLayout/TextView 等），
 *  普通 View 会让桌面加载失败，布局里不要用。 */
public class JizhangWidget extends AppWidgetProvider {
    static final String ACTION_REFRESH = "com.kk.jizhangben.WIDGET_REFRESH";
    /** 4x2=false；2x2 子类 JizhangWidget2x2 覆盖为 true。 */
    boolean isSmall() { return false; }

    @Override public void onReceive(Context ctx, Intent intent) {
        try {
            String act = intent.getAction();
            // 手动刷新 + 小米负一屏/桌面曝光刷新（滑到该页时系统通知刷新）
            if (ACTION_REFRESH.equals(act)
                    || "miui.appwidget.action.APPWIDGET_UPDATE".equals(act)) {
                refreshAll(ctx); return;
            }
        } catch (Exception ignored) {}
        super.onReceive(ctx, intent);
    }
    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        if (ids == null) return;
        for (int id : ids) {
            try { mgr.updateAppWidget(id, build(ctx, mgr.getAppWidgetOptions(id), isSmall())); }
            catch (Exception ignored) {
                try { mgr.updateAppWidget(id, fallback(ctx, isSmall())); } catch (Exception ignored2) {}
            }
        }
    }
    @Override public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr,
            int id, android.os.Bundle options) {
        try { mgr.updateAppWidget(id, build(ctx, options, isSmall())); }
        catch (Exception ignored) {
            try { mgr.updateAppWidget(id, fallback(ctx, isSmall())); } catch (Exception ignored2) {}
        }
    }
    static void refreshAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            Class<?>[] variants = {JizhangWidget.class, JizhangWidget2x2.class};
            for (int v = 0; v < variants.length; v++) {
                boolean small = v == 1;
                int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, variants[v]));
                if (ids == null) continue;
                for (int id : ids) {
                    try { mgr.updateAppWidget(id, build(ctx, mgr.getAppWidgetOptions(id), small)); }
                    catch (Exception ignored) {
                        try { mgr.updateAppWidget(id, fallback(ctx, small)); }
                        catch (Exception ignored2) {}
                    }
                }
            }
        } catch (Exception ignored) {}
    }
    /** 兜底：只设默认文案和点击，任何异常都不让桌面显示“加载失败” */
    static RemoteViews fallback(Context ctx, boolean small) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
            small ? R.layout.widget_jizhang_2x2 : R.layout.widget_jizhang);
        try {
            if (small) {
                rv.setTextViewText(R.id.w2_net, "记账本");
                rv.setTextViewText(R.id.w2_owed, "¥0.00");
            } else {
                rv.setTextViewText(R.id.w_net, "记账本");
                rv.setTextViewText(R.id.w_sub, "点开查看净资产");
                rv.setTextViewText(R.id.w_owed, "¥0.00");
                rv.setTextViewText(R.id.w_exp, "¥0.00");
            }
            setClicks(ctx, rv, small);
        } catch (Exception ignored) {}
        return rv;
    }
    static void setClicks(Context ctx, RemoteViews rv, boolean small) {
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(small ? R.id.w2_root : R.id.w_root,
            PendingIntent.getActivity(ctx, small ? 3011 : 3001, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent upd = new Intent(ctx, small ? JizhangWidget2x2.class : JizhangWidget.class);
        upd.setAction(ACTION_REFRESH);
        rv.setOnClickPendingIntent(small ? R.id.w2_refresh : R.id.w_refresh,
            PendingIntent.getBroadcast(ctx, small ? 3012 : 3002, upd,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }
    static RemoteViews build(Context ctx, android.os.Bundle options, boolean small) {
        try {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                small ? R.layout.widget_jizhang_2x2 : R.layout.widget_jizhang);
            long balance = 0, owed = 0, monthExp = 0;
            try {
                File f = new File(ctx.getFilesDir(), "jizhangben.json");
                if (f.exists()) {
                    String s = new String(ReminderReceiver.readAll(new FileInputStream(f)),
                        StandardCharsets.UTF_8);
                    JSONObject data = new JSONObject(s);
                    JSONArray accs = data.optJSONArray("accounts");
                    balance = LedgerCore.totalBalance(accs);
                    owed = LedgerCore.totalOwed(accs);
                    monthExp = LedgerCore.monthSums(data.optJSONArray("transactions"),
                        System.currentTimeMillis())[0];
                    JSONArray txs = data.optJSONArray("transactions");
                    Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
                    if (txs != null) for (int i = 0; i < txs.length(); i++) {
                        JSONObject t = txs.optJSONObject(i);
                        if (t == null || !"expense".equals(t.optString("kind"))
                                || t.optBoolean("free_topup")) continue;
                        long ms = parseIso(t.optString("occurred_at"));
                        if (ms <= 0) continue;
                        Calendar tc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
                        tc.setTimeInMillis(ms);
                        if (tc.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                                && tc.get(Calendar.MONTH) == now.get(Calendar.MONTH))
                            monthExp += t.optLong("amount_cents");
                    }
                }
            } catch (Exception ignored) {}
            if (small) {
                rv.setTextViewText(R.id.w2_net, ReminderReceiver.yuan(balance - owed));
                rv.setTextViewText(R.id.w2_owed, ReminderReceiver.yuan(owed));
            } else {
                rv.setTextViewText(R.id.w_net, ReminderReceiver.yuan(balance - owed));
                rv.setTextViewText(R.id.w_sub, "总余额 " + ReminderReceiver.yuan(balance)
                    + (owed > balance ? " · 欠款大于余额" : ""));
                rv.setTextViewText(R.id.w_owed, ReminderReceiver.yuan(owed));
                rv.setTextViewText(R.id.w_exp, ReminderReceiver.yuan(monthExp));
            }
            // 尺寸锁死（4x2 / 2x2），布局已按 110dp 高度精简，不再按尺寸缩放/隐藏
            setClicks(ctx, rv, small);
            return rv;
        } catch (Exception e) {
            return fallback(ctx, small);
        }
    }
    static long parseIso(String s) { return LedgerCore.parseIso(s); }
}
