package com.kk.jizhangben;

import android.app.*;
import android.content.*;
import android.os.Build;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** 还款日 / 话费扣费日本地通知：每天约 9 点检查一次（非精确闹钟，不需特殊权限） */
public class ReminderReceiver extends BroadcastReceiver {
    static final String CHANNEL = "jizhang_remind";

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(ctx);
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis())
            c.add(Calendar.DAY_OF_YEAR, 1);
        // 非精确窗口闹钟：省电且无需 SCHEDULE_EXACT_ALARM 权限
        am.setWindow(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), 3600_000L, pi);
    }
    static PendingIntent pending(Context ctx) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        return PendingIntent.getBroadcast(ctx, 1001, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(ctx));
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            if (ctx.getSharedPreferences("meta", Context.MODE_PRIVATE)
                    .getBoolean("notify_on", false)) schedule(ctx);
            return;
        }
        checkAndNotify(ctx);
        if (ctx.getSharedPreferences("meta", Context.MODE_PRIVATE)
                .getBoolean("notify_on", false)) schedule(ctx);
    }

    /** 立即检查并通知（开启通知时也会调用一次）；同一条同一天只发一次 */
    static void checkAndNotify(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), "jizhangben.json");
            if (!f.exists()) return;
            String s = new String(readAll(new FileInputStream(f)), StandardCharsets.UTF_8);
            JSONObject data = new JSONObject(s);
            SharedPreferences sp = ctx.getSharedPreferences("meta", Context.MODE_PRIVATE);
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                .format(new Date());
            Set<String> sent = new HashSet<>(
                sp.getStringSet("notify_sent", Collections.emptySet()));
            sent.removeIf(k -> !k.startsWith(today));
            int nid = 2000;
            JSONArray accs = data.optJSONArray("accounts");
            if (accs != null) for (int i = 0; i < accs.length(); i++) {
                JSONObject a = accs.optJSONObject(i);
                if (a.optBoolean("archived") || !"credit".equals(a.optString("kind"))
                        || a.optLong("owed_cents") <= 0 || a.isNull("repayment_day")) continue;
                int d = daysUntil(a.optInt("repayment_day"));
                if (d > 3) continue;
                String key = today + "_repay_" + a.optLong("id");
                if (!sent.add(key)) continue;
                notify(ctx, nid++, "还款提醒",
                    "「" + a.optString("name") + "」" + (d == 0 ? "今天" : d + " 天后")
                        + "还款，已欠 " + yuan(a.optLong("owed_cents")));
            }
            JSONArray phs = data.optJSONArray("phones");
            if (phs != null) for (int i = 0; i < phs.length(); i++) {
                JSONObject p = phs.optJSONObject(i);
                if (p.isNull("billing_day") || p.optLong("monthly_fee_cents") <= 0
                        || p.optLong("balance_cents") >= p.optLong("monthly_fee_cents"))
                    continue;
                int d = daysUntil(p.optInt("billing_day"));
                if (d > 2) continue;
                String key = today + "_phone_" + p.optLong("id");
                if (!sent.add(key)) continue;
                String label = p.optString("label").isEmpty()
                    ? p.optString("number") : p.optString("label") + " " + p.optString("number");
                notify(ctx, nid++, "话费提醒",
                    label + " " + (d == 0 ? "今天" : d + " 天后") + "扣月租 "
                        + yuan(p.optLong("monthly_fee_cents")) + "，余额 "
                        + yuan(p.optLong("balance_cents")) + " 不够，记得充值");
            }
            JSONArray recs = data.optJSONArray("recurring_bills");
            if (recs != null) for (int i = 0; i < recs.length(); i++) {
                JSONObject r = recs.optJSONObject(i);
                if (!r.optBoolean("enabled", true)) continue;
                Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
                String ym = String.format(Locale.US, "%04d-%02d",
                    now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1);
                if (ym.equals(r.optString("last_posted_ym"))) continue;
                int d = daysUntil(r.optInt("day_of_month", 1));
                if (d > 2) continue;
                String key = today + "_recurring_" + r.optLong("id");
                if (!sent.add(key)) continue;
                notify(ctx, nid++, "周期账单提醒",
                    "「" + r.optString("name") + "」" + (d == 0 ? "今天" : d + " 天后")
                        + "到期 " + yuan(r.optLong("amount_cents"))
                        + (r.optBoolean("auto") ? "，打开记账本会自动记账"
                                                : "，打开记账本确认记账"));
            }
            sp.edit().putStringSet("notify_sent", sent).apply();
        } catch (Exception ignored) {}
    }

    static void notify(Context ctx, int id, String title, String text) {
        NotificationManager nm =
            (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL,
                "还款与话费提醒", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, id, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(ctx, CHANNEL) : new Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi).setAutoCancel(true);
        try { nm.notify(id, b.build()); } catch (Exception ignored) {}
    }

    static int daysUntil(int dayOfMonth) {
        Calendar now = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.DAY_OF_MONTH,
            Math.min(dayOfMonth, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        long diff = (startOfDay(c) - startOfDay(now)) / 86400000L;
        if (diff < 0) {
            c.add(Calendar.MONTH, 1);
            c.set(Calendar.DAY_OF_MONTH,
                Math.min(dayOfMonth, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
            diff = (startOfDay(c) - startOfDay(now)) / 86400000L;
        }
        return (int) diff;
    }
    static long startOfDay(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.set(Calendar.HOUR_OF_DAY, 0); x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0); x.set(Calendar.MILLISECOND, 0);
        return x.getTimeInMillis();
    }
    static String yuan(long cents) {
        return String.format(Locale.US, "¥%,.2f", cents / 100.0);
    }
    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        in.close(); return o.toByteArray();
    }
}
