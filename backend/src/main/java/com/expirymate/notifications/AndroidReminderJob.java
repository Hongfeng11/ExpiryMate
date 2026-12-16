package com.expirymate.notifications;

import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.LocalTime;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class AndroidReminderJob {
    private static final Logger log = LoggerFactory.getLogger(AndroidReminderJob.class);
    private final JdbcTemplate jdbc;
    private final FirebaseSender sender;
    private final ReminderPlans plans;

    AndroidReminderJob(JdbcTemplate jdbc, FirebaseSender sender, ReminderPlans plans) {
        this.jdbc = jdbc;
        this.sender = sender;
        this.plans = plans;
    }

    private record Device(String hash, String user, String token, String zone, LocalDate sent, LocalTime time) {}

    @Scheduled(cron = "0 17 3 * * *")
    void expireDevices() {
        jdbc.update("DELETE FROM android_reminder_devices WHERE last_sync < CURRENT_TIMESTAMP - INTERVAL 90 DAY");
    }

    @Scheduled(fixedDelay = 60000)
    void deliver() {
        if (!sender.configured()) return;
        var devices = jdbc.query("""
                SELECT d.*, p.preferred_time FROM android_reminder_devices d
                JOIN reminder_preferences p ON p.user_id = d.user_id
                WHERE p.enabled AND d.fcm_token IS NOT NULL AND d.retry_after <= ?
                AND d.last_sync > CURRENT_TIMESTAMP - INTERVAL 90 DAY
                """, (rs, row) -> new Device(rs.getString("key_hash"), rs.getString("user_id"),
                rs.getString("fcm_token"), rs.getString("zone_id"), rs.getObject("last_sent", LocalDate.class),
                rs.getObject("preferred_time", LocalTime.class)), System.currentTimeMillis());
        for (Device device : devices) {
            try { deliver(device); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            catch (Exception ex) {
                log.warn("手机提醒发送异常，将在稍后重试。错误类型 {}", ex.getClass().getSimpleName());
            }
        }
    }

    private void deliver(Device device) throws Exception {
        var now = ZonedDateTime.now(ZoneId.of(device.zone()));
        var date = now.toLocalDate();
        if (date.equals(device.sent()) || now.toLocalTime().isBefore(device.time())) return;
        var plan = plans.plan(device.user(), date, true);
        Long count = plan.counts().get(date.toString());
        if (count == null || now.toLocalTime().isBefore(LocalTime.parse(plan.preferredTime()))) return;
        // A short database lease prevents two server instances sending the same digest.
        long ms = System.currentTimeMillis();
        if (jdbc.update("""
                UPDATE android_reminder_devices SET retry_after = ?
                WHERE key_hash = ? AND user_id = ? AND fcm_token = ? AND retry_after <= ?
                AND (last_sent IS NULL OR last_sent <> ?)
                """, ms + 300000, device.hash(), device.user(), device.token(), ms, date) != 1) return;
        var result = sender.send(device.token(), Map.of("binding", device.hash().substring(0, 24),
                "date", date.toString(), "count", count.toString(), "time", plan.preferredTime()));
        switch (result) {
            case SENT -> jdbc.update("""
                    UPDATE android_reminder_devices SET last_sent = ?, retry_after = 0
                    WHERE key_hash = ? AND fcm_token = ?
                    """, date, device.hash(), device.token());
            case INVALID_TOKEN -> jdbc.update("""
                    UPDATE android_reminder_devices SET fcm_token = NULL, retry_after = 0
                    WHERE key_hash = ? AND fcm_token = ?
                    """, device.hash(), device.token());
            case RETRY -> log.warn("FCM 未接受临期通知，将在 5 分钟后重试");
        }
    }
}
