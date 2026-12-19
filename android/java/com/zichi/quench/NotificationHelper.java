package com.zichi.quench;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Calendar;

public final class NotificationHelper {

    private static final String CHANNEL_ID = "daily_reminder";
    private static final String INTERACTION_CHANNEL_ID = "interaction_events";
    private static final int NOTIFICATION_ID = 1001;
    private static final int ALARM_REQUEST_CODE = 1002;
    private static final int POLL_ALARM_REQUEST_CODE = 1010;
    private static final int DAILY_REMINDER_HOUR = 20;
    /* Android 12+ (targetSdk 34) 强制要求 PendingIntent 指定 FLAG_IMMUTABLE 或 FLAG_MUTABLE，缺失会在启动时直接闪退 */
    private static final int PI_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    /* 互动通知轮询：安卓后台定时任务的最短周期为 15 分钟，耗电可忽略 */
    static final long POLL_INTERVAL_MS = 15 * 60 * 1000L;
    static final String POLL_ACTION = "com.zichi.quench.action.POLL_NOTIFICATIONS";
    static final String ROUTE_EXTRA = "quench_route";
    private static final String PREFS = "quench_auth_prefs";
    private static final String KEY_TOKEN = "auth_token";
    private static final String KEY_DEV = "auth_dev";

    private NotificationHelper() {
    }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel daily = new NotificationChannel(
                CHANNEL_ID,
                "每日打卡提醒",
                NotificationManager.IMPORTANCE_DEFAULT);
        daily.setDescription("每晚固定时间提醒你回来打卡");
        nm.createNotificationChannel(daily);

        NotificationChannel interaction = new NotificationChannel(
                INTERACTION_CHANNEL_ID,
                "互动通知",
                NotificationManager.IMPORTANCE_HIGH);
        interaction.setDescription("收到好友呼救、加好友等互动时提醒你");
        interaction.enableVibration(true);
        interaction.setVibrationPattern(new long[]{0, 180, 100, 180});
        interaction.setShowBadge(true);
        nm.createNotificationChannel(interaction);
    }

    public static void scheduleDailyReminder(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, NotificationReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                ALARM_REQUEST_CODE,
                intent,
                PI_FLAGS);
        am.cancel(pi);

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, DAILY_REMINDER_HOUR);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        am.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY,
                pi);
    }

    /* ---------- 登录态（供后台轮询使用） ---------- */
    public static void saveAuthSession(Context context, String token, boolean devMode) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putString(KEY_TOKEN, token == null ? "" : token).putBoolean(KEY_DEV, devMode).apply();
        if (token == null || token.isEmpty()) {
            cancelInteractionPoll(context);
        } else {
            scheduleInteractionPoll(context);
        }
    }

    public static String getAuthToken(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getString(KEY_TOKEN, "");
    }

    public static boolean isDevMode(Context context) {
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_DEV, false);
    }

    public static void scheduleInteractionPoll(Context context) {
        if (getAuthToken(context).isEmpty()) return;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, NotificationPollReceiver.class);
        intent.setAction(POLL_ACTION);
        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                POLL_ALARM_REQUEST_CODE,
                intent,
                PI_FLAGS);
        am.cancel(pi);
        long trigger = System.currentTimeMillis() + 60 * 1000L;
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, trigger, POLL_INTERVAL_MS, pi);
    }

    public static void cancelInteractionPoll(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(context, NotificationPollReceiver.class);
        intent.setAction(POLL_ACTION);
        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                POLL_ALARM_REQUEST_CODE,
                intent,
                PI_FLAGS);
        am.cancel(pi);
    }

    /* ---------- 每晚打卡提醒（原有） ---------- */
    public static void showNotification(Context context, String title, String message) {
        ensureChannel(context);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent intent = new Intent(context, MainActivity.class);
        PendingIntent contentPi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PI_FLAGS);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(context, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(context);
        }
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title == null || title.isEmpty() ? "熄 QUENCH" : title)
                .setContentText(message == null ? "" : message)
                .setAutoCancel(true)
                .setContentIntent(contentPi);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_DEFAULT);
        }
        nm.notify(NOTIFICATION_ID, builder.build());
    }

    /* ---------- 互动通知（v4.12-dev12：好友呼救 / 加好友等） ---------- */
    public static void showInteractionNotification(Context context, String title, String message, String route) {
        ensureChannel(context);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (route != null && !route.isEmpty()) {
            intent.putExtra(ROUTE_EXTRA, route);
        }
        int reqCode = 4000 + (int) (System.currentTimeMillis() % 10000);
        PendingIntent contentPi = PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PI_FLAGS);

        String safeTitle = (title == null || title.isEmpty()) ? "熄 QUENCH" : title;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(context, INTERACTION_CHANNEL_ID);
        } else {
            builder = new Notification.Builder(context);
        }
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(safeTitle)
                .setContentText(message == null ? "" : message)
                .setStyle(new Notification.BigTextStyle().bigText(message == null ? "" : message))
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setPriority(Notification.PRIORITY_HIGH);
            builder.setDefaults(Notification.DEFAULT_ALL);
        }
        int notifId = 2000 + (int) (System.currentTimeMillis() % 100000);
        nm.notify(notifId, builder.build());
    }
}