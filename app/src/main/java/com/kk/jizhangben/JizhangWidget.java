package com.kk.jizhangben;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 桌面小组件：净资产 / 总欠款 / 本月支出，点击打开记账本 */
public class JizhangWidget extends AppWidgetProvider {
    @Override public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(intent.getAction())
                && !intent.hasExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS))
            refreshAll(ctx);
    }
    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx, mgr.getAppWidgetOptions(id)));
    }
    @Override public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr,
            int id, android.os.Bundle options) {
        mgr.updateAppWidget(id, build(ctx, options)); // 拉伸大小时自适应字号/显隐
    }
    static void refreshAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, JizhangWidget.class));
            for (int id : ids)
                mgr.updateAppWidget(id, build(ctx, mgr.getAppWidgetOptions(id)));
        } catch (Exception ignored) {}
    }
    static RemoteViews build(Context ctx) { return build(ctx, null); }
    static RemoteViews build(Context ctx, android.os.Bundle options) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_jizhang);
        long balance = 0, owed = 0, monthExp = 0;
        try {
            File f = new File(ctx.getFilesDir(), "jizhangben.json");
            if (f.exists()) {
                String s = new String(ReminderReceiver.readAll(new FileInputStream(f)),
                    StandardCharsets.UTF_8);
                JSONObject data = new JSONObject(s);
                JSONArray accs = data.optJSONArray("accounts");
                if (accs != null) for (int i = 0; i < accs.length(); i++) {
                    JSONObject a = accs.optJSONObject(i);
                    if (a.optBoolean("archived")) continue;
                    if ("credit".equals(a.optString("kind"))) owed += a.optLong("owed_cents");
                    else balance += a.optLong("balance_cents");
                }
                JSONArray txs = data.optJSONArray("transactions");
                Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
                if (txs != null) for (int i = 0; i < txs.length(); i++) {
                    JSONObject t = txs.optJSONObject(i);
                    if (!"expense".equals(t.optString("kind"))
                            || t.optBoolean("free_topup")) continue;
                    long ms = parseIso(t.optString("occurred_at"));
                    Calendar tc = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
                    tc.setTimeInMillis(ms);
                    if (tc.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                            && tc.get(Calendar.MONTH) == now.get(Calendar.MONTH))
                        monthExp += t.optLong("amount_cents");
                }
            }
        } catch (Exception ignored) {}
        rv.setTextViewText(R.id.w_net, ReminderReceiver.yuan(balance - owed));
        rv.setTextViewText(R.id.w_sub, "总余额 " + ReminderReceiver.yuan(balance)
            + (owed > balance ? " · 欠款大于余额" : ""));
        rv.setTextViewText(R.id.w_owed, ReminderReceiver.yuan(owed));
        rv.setTextViewText(R.id.w_exp, ReminderReceiver.yuan(monthExp));
        // 大小适配：窄/矮时缩小净资产字号并隐藏下方两格，避免挤压裁切
        int minW = options == null ? 0
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int minH = options == null ? 0
            : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        float netSp = (minW > 0 && minW < 200) ? 22f : 30f;
        rv.setTextViewTextSize(R.id.w_net, android.util.TypedValue.COMPLEX_UNIT_SP, netSp);
        rv.setViewVisibility(R.id.w_stats,
            (minH > 0 && minH < 130) ? android.view.View.GONE : android.view.View.VISIBLE);
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 3001, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        Intent upd = new Intent(ctx, JizhangWidget.class);
        upd.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        rv.setOnClickPendingIntent(R.id.w_refresh, PendingIntent.getBroadcast(ctx, 3002, upd,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }
    static long parseIso(String s) {
        try {
            java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(s).getTime();
        } catch (Exception e) {
            try {
                java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                return f.parse(s).getTime();
            } catch (Exception e2) { return 0; }
        }
    }
}
