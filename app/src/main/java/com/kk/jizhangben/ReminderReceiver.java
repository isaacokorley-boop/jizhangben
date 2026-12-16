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
    static final String ACTION_BACKUP = "com.kk.jizhangben.AUTO_BACKUP";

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

    /** 每天定点自动备份：时间在备份页设置（backup_hour/backup_minute，默认 23:00） */
    static void scheduleBackup(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        SharedPreferences sp = ctx.getSharedPreferences("meta", Context.MODE_PRIVATE);
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        c.set(Calendar.HOUR_OF_DAY, sp.getInt("backup_hour", 23));
        c.set(Calendar.MINUTE, sp.getInt("backup_minute", 0));
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis())
            c.add(Calendar.DAY_OF_YEAR, 1);
        PendingIntent pi = backupPending(ctx);
        // 能精确就精确到点，不能就 10 分钟窗口内（免 SCHEDULE_EXACT_ALARM 权限）
        if (Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms())
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
        else if (Build.VERSION.SDK_INT >= 23)
            am.setWindow(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), 600_000L, pi);
        else
            am.set(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
    }
    static PendingIntent backupPending(Context ctx) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction(ACTION_BACKUP);
        return PendingIntent.getBroadcast(ctx, 1002, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static void cancelBackup(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(backupPending(ctx));
    }
    /** 导出到下载目录，文件名带备份时间（如 记账本自动备份_2026-12-16_2300.json），只保留最近10份 */
    static boolean doBackup(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            File f = new File(ctx.getFilesDir(), "jizhangben.json");
            if (!f.exists()) return false;
            JSONObject data = new JSONObject(new String(
                readAll(new FileInputStream(f)), StandardCharsets.UTF_8));
            JSONObject o = new JSONObject();
            o.put("format", "ji-zhang-ben-backup");
            o.put("format_version", 1);
            o.put("app_name", "记账本");
            o.put("currency", "CNY");
            long now = System.currentTimeMillis();
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            o.put("exported_at", iso.format(new Date(now)));
            SimpleDateFormat bj = new SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA);
            bj.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            o.put("exported_at_beijing", bj.format(new Date(now)));
            JSONArray accs = data.optJSONArray("accounts");
            if (accs == null) accs = new JSONArray();
            for (int i = 0; i < accs.length(); i++) {
                JSONObject a = accs.optJSONObject(i);
                a.put("balance_yuan", a.optLong("balance_cents") / 100.0);
                a.put("owed_yuan", a.optLong("owed_cents") / 100.0);
                a.put("credit_limit_yuan", a.optLong("credit_limit_cents") / 100.0);
            }
            JSONArray phs = data.optJSONArray("phones");
            if (phs == null) phs = new JSONArray();
            for (int i = 0; i < phs.length(); i++) {
                JSONObject ph = phs.optJSONObject(i);
                ph.put("balance_yuan", ph.optLong("balance_cents") / 100.0);
                ph.put("monthly_fee_yuan", ph.optLong("monthly_fee_cents") / 100.0);
            }
            o.put("accounts", accs);
            o.put("phones", phs);
            o.put("transactions", data.optJSONArray("transactions") == null
                ? new JSONArray() : data.optJSONArray("transactions"));
            o.put("recurring_bills", data.optJSONArray("recurring_bills") == null
                ? new JSONArray() : data.optJSONArray("recurring_bills"));
            o.put("notes", new JSONArray(Arrays.asList(
                "金额字段 *_cents 单位是分（整数），*_yuan 单位是元；以 cents 为准。",
                "accounts.kind：balance=余额账号；credit=信用账号。",
                "transactions.kind：expense 支出 / income 收入 / repayment 还款 / phone_deduction 话费扣费。",
                "账目照片文件存 App 私有目录、不进 JSON 备份。")));
            SimpleDateFormat stamp = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US);
            stamp.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
            String name = "记账本自动备份_" + stamp.format(new Date(now)) + ".json";
            ContentResolver cr = ctx.getContentResolver();
            android.net.Uri uri = null;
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
                cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
                cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_DOWNLOADS);
                uri = cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            }
            if (uri == null) return false;
            try (OutputStream out = cr.openOutputStream(uri, "wt")) {
                out.write(o.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            ctx.getSharedPreferences("meta", Context.MODE_PRIVATE).edit()
                .putLong("last_auto_backup", now).apply();
            MainActivity.pruneAutoBackups(cr);
            return true;
        } catch (Exception e) { return false; }
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        SharedPreferences sp = ctx.getSharedPreferences("meta", Context.MODE_PRIVATE);
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            if (sp.getBoolean("notify_on", false)) schedule(ctx);
            if (sp.getBoolean("auto_backup", false)) scheduleBackup(ctx);
            return;
        }
        if (ACTION_BACKUP.equals(intent.getAction())) {
            if (sp.getBoolean("auto_backup", false)) {
                doBackup(ctx);
                scheduleBackup(ctx); // 排明天同一时间
            }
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
