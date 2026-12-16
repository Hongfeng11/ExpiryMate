package com.expirymate.app;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.getcapacitor.JSObject;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

final class Reminders {
    static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static final String ALARM = "com.expirymate.app.CHECK";
    static final String OPEN = "com.expirymate.app.OPEN_REMINDERS";
    private static final String CHANNEL = "expiry_daily";
    private static final int DAILY = 4160;
    private static final int TEST = 4161;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("expiry_reminders", Context.MODE_PRIVATE);
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format(Locale.ROOT, "%02x", b & 255));
        return s.toString();
    }

    private static String binding(String key) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.US_ASCII))).substring(0, 24);
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "临期提醒", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("按设置的时间汇总所有清单中需要关注的物品");
            c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    static boolean allowed(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT < 26) return true;
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static JSObject status(Context c, String user) {
        SharedPreferences p = prefs(c);
        boolean bound = !user.isEmpty() && user.equals(p.getString("user", null));
        return new JSObject().put("allowed", allowed(c)).put("bound", bound)
                .put("cloud", bound && p.getBoolean("cloud", false))
                .put("enabled", bound && p.getBoolean("enabled", false))
                .put("lastSync", bound ? p.getLong("lastSync", 0) : 0);
    }

    // Bind with the same Android CookieHandler as CapacitorHttp. No session cookie is persisted here.
    static void activate(Context c, String user, boolean explicit, boolean pause) throws Exception {
        SharedPreferences p = prefs(c);
        String base = ReminderApi.base(c);
        if (p.contains("key") && (!user.equals(p.getString("user", "")) || !base.equals(p.getString("base", "")))) {
            clear(c);
        }
        if (pause && p.contains("key")) pause(c);
        if (!allowed(c) || (!explicit && !p.contains("key"))) return;
        String key = p.getString("key", null);
        if (key == null) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            key = hex(bytes);
        }
        JSONObject result = ReminderApi.post(base, "", key, user, p.getString("token", null));
        p.edit().putString("user", user).putString("key", key).putString("base", base).commit();
        applyPlan(c, result);
        if (!FirebaseApp.getApps(c).isEmpty()) {
            String expected = key;
            FirebaseMessaging.getInstance().getToken().addOnSuccessListener(token -> worker.execute(() -> {
                if (expected.equals(p.getString("key", ""))) updateToken(c, token);
            }));
        }
    }

    static void updateToken(Context c, String token) {
        SharedPreferences p = prefs(c);
        if (!p.contains("key") || token.equals(p.getString("token", null))) return;
        p.edit().putString("token", token).commit();
        check(c, false);
    }

    private static synchronized void pause(Context c) {
        // Settings were saved successfully. Suppress the old plan even if the next sync fails.
        prefs(c).edit().putBoolean("enabled", false).remove("counts").commit();
        c.getSystemService(NotificationManager.class).cancel(DAILY);
    }

    static synchronized void clear(Context c) {
        SharedPreferences p = prefs(c);
        String key = p.getString("key", null);
        String base = p.getString("base", null);
        // Keep only today's anonymous deduplication markers across logout and re-enabling.
        var edit = p.edit().clear();
        String date = today();
        if (date.equals(p.getString("sent", ""))) {
            edit.putString("sent", date).putStringSet("sentTo", p.getStringSet("sentTo", null));
        }
        edit.commit();
        c.getSystemService(AlarmManager.class).cancel(alarm(c));
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        manager.cancel(DAILY);
        manager.cancel(TEST);
        if (key != null && base != null) {
            worker.execute(() -> {
                try { ReminderApi.post(base, "/revoke", key, null, null); }
                catch (Exception ignored) { /* The server also expires inactive registrations. */ }
            });
        }
    }

    private static synchronized void applyPlan(Context c, JSONObject result) throws JSONException {
        JSONObject plan = result.getJSONObject("plan");
        SharedPreferences p = prefs(c);
        p.edit().putString("time", plan.getString("preferredTime"))
                .putString("counts", plan.getJSONObject("counts").toString())
                .putBoolean("enabled", plan.getBoolean("enabled"))
                .putBoolean("cloud", result.getBoolean("cloud"))
                .putLong("lastSync", System.currentTimeMillis()).commit();
        if (!plan.getBoolean("enabled") || countToday(p) == 0) c.getSystemService(NotificationManager.class).cancel(DAILY);
        schedule(c, false);
    }

    private static PendingIntent alarm(Context c) {
        return PendingIntent.getBroadcast(c, DAILY, new Intent(c, ReminderReceiver.class).setAction(ALARM),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Calendar.getInstance().getTime());
    }

    private static Calendar target(SharedPreferences p) {
        String time = p.getString("time", "09:00");
        Calendar date = Calendar.getInstance();
        date.set(Calendar.HOUR_OF_DAY, Integer.parseInt(time.substring(0, 2)));
        date.set(Calendar.MINUTE, Integer.parseInt(time.substring(3, 5)));
        date.set(Calendar.SECOND, 0);
        date.set(Calendar.MILLISECOND, 0);
        return date;
    }

    private static long countToday(SharedPreferences p) {
        try { return new JSONObject(p.getString("counts", "{}")).optLong(today()); }
        catch (JSONException ex) { return 0; }
    }

    private static String recipient(SharedPreferences p, String date) {
        return binding(date + "|" + p.getString("base", "") + "|" + p.getString("user", ""));
    }

    private static boolean alreadySent(SharedPreferences p, String date) {
        return date.equals(p.getString("sent", "")) &&
                p.getStringSet("sentTo", java.util.Collections.emptySet()).contains(recipient(p, date));
    }

    private static void schedule(Context c, boolean checked) {
        SharedPreferences p = prefs(c);
        if (!p.contains("key")) return;
        Calendar next = target(p);
        long now = System.currentTimeMillis();
        if (next.getTimeInMillis() <= now) {
            if (!checked && p.getBoolean("enabled", false) && countToday(p) > 0 && !alreadySent(p, today())) {
                next.setTimeInMillis(now + 5000);
            } else next.add(Calendar.DAY_OF_MONTH, 1);
        }
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), alarm(c));
    }

    // Re-check memberships, effective dates and settings even if the application is closed.
    static void check(Context c, boolean alarmFired) {
        SharedPreferences p = prefs(c);
        String key = p.getString("key", null);
        if (key == null) return;
        if (!allowed(c)) { clear(c); return; }
        schedule(c, true);
        boolean cached = false;
        try {
            String base = ReminderApi.base(c);
            if (!base.equals(p.getString("base", ""))) { clear(c); return; }
            JSONObject result = ReminderApi.post(base, "/sync", key, null, p.getString("token", null));
            if (!key.equals(p.getString("key", ""))) return;
            if (result == null) { clear(c); return; }
            applyPlan(c, result);
        } catch (Exception unavailable) {
            cached = true;
        }
        if (!key.equals(p.getString("key", ""))) return;
        if (alarmFired) deliver(c, key, countToday(p), cached);
        schedule(c, alarmFired);
    }

    static synchronized void receive(Context c, Map<String, String> data, long sentAt) {
        SharedPreferences p = prefs(c);
        String key = p.getString("key", null);
        if (key == null || !binding(key).equals(data.get("binding")) || !today().equals(data.get("date"))) return;
        if (sentAt > 0 && sentAt < p.getLong("lastSync", 0)) {
            deliver(c, key, countToday(p), false);
            return;
        }
        try {
            long count = Long.parseLong(data.get("count"));
            if (p.getString("time", "").equals(data.get("time")) && p.getBoolean("enabled", false)) {
                deliver(c, key, count, false);
            } else {
                worker.execute(() -> check(c, true));
            }
        } catch (NumberFormatException ignored) {}
    }

    private static synchronized void deliver(Context c, String key, long count, boolean cached) {
        SharedPreferences p = prefs(c);
        String date = today();
        if (!key.equals(p.getString("key", "")) || !p.getBoolean("enabled", false) || !allowed(c)
                || count <= 0 || alreadySent(p, date)
                || System.currentTimeMillis() < target(p).getTimeInMillis()) return;
        String body = "今天有 " + count + " 件物品需要关注，点击查看所属清单。";
        if (cached) body = "按上次同步记录，今天有 " + count + " 件物品需要关注。";
        if (show(c, DAILY, "ExpiryMate · 临期提醒", body)) {
            var recipients = new HashSet<String>();
            if (date.equals(p.getString("sent", ""))) {
                recipients.addAll(p.getStringSet("sentTo", java.util.Collections.emptySet()));
            }
            recipients.add(recipient(p, date));
            p.edit().putString("sent", date).putStringSet("sentTo", recipients).commit();
        }
    }

    static boolean test(Context c) {
        return show(c, TEST, "ExpiryMate · 测试通知", "已开启本机通知，点击查看今日提醒。");
    }

    @android.annotation.SuppressLint("MissingPermission")
    private static boolean show(Context c, int id, String title, String body) {
        channel(c);
        if (!allowed(c)) return false;
        Intent open = new Intent(c, MainActivity.class).setAction(OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(c, id, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            c.getSystemService(NotificationManager.class).notify(id, new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_reminder).setContentTitle(title).setContentText(body)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true).setContentIntent(content).build());
            return true;
        } catch (SecurityException denied) { return false; }
    }
}
