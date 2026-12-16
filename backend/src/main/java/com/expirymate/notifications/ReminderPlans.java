package com.expirymate.notifications;

import com.expirymate.settings.ReminderSettingsService;
import java.time.LocalDate;
import java.util.List;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ReminderPlans {
    private final JdbcTemplate jdbc;
    private final ReminderSettingsService settings;

    public ReminderPlans(JdbcTemplate jdbc, ReminderSettingsService settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public record Plan(boolean enabled, String preferredTime, Map<String, Long> counts) {}
    public record DueItem(String listId, String listName, String name, LocalDate expiresOn) {}

    List<DueItem> today(String userId, LocalDate today) {
        var prefs = settings.get(userId);
        if (!prefs.enabled()) return List.of();
        var dates = prefs.remindBeforeDays().stream().map(today::plusDays).toList();
        return jdbc.query("""
                SELECT m.list_id, l.name, i.name, i.expires_on FROM shared_list_members m
                JOIN shared_lists l ON l.id = m.list_id JOIN items i ON i.list_id = m.list_id
                WHERE m.user_id = ? AND i.status = 'active' AND i.deleted_at IS NULL
                AND i.expires_on BETWEEN ? AND ? ORDER BY i.expires_on, l.name, i.name
                """, (rs, row) -> new DueItem(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getObject(4, LocalDate.class)), userId, today, today.plusDays(30))
                .stream().filter(item -> dates.contains(item.expiresOn())).toList();
    }

    // A device only needs daily totals. Never cache names or send item details to FCM.
    Plan plan(String userId, LocalDate today, boolean todayOnly) {
        var prefs = settings.get(userId);
        var counts = new TreeMap<String, Long>();
        if (prefs.enabled()) {
            var offsets = prefs.remindBeforeDays();
            var last = todayOnly ? today.plusDays(offsets.stream().max(Integer::compareTo).orElse(0))
                                 : LocalDate.of(9999, 12, 31);
            jdbc.query("""
                    SELECT i.expires_on, COUNT(*) AS total
                    FROM shared_list_members m JOIN items i ON i.list_id = m.list_id
                    WHERE m.user_id = ? AND i.status = 'active' AND i.deleted_at IS NULL
                    AND i.expires_on BETWEEN ? AND ? GROUP BY i.expires_on
                    """, rs -> {
                var expiry = rs.getObject("expires_on", LocalDate.class);
                long total = rs.getLong("total");
                for (int offset : offsets) {
                    var date = expiry.minusDays(offset);
                    if (date.equals(today) || (!todayOnly && date.isAfter(today))) {
                        counts.merge(date.toString(), total, Long::sum);
                    }
                }
            }, userId, today, last);
        }
        return new Plan(prefs.enabled(), prefs.preferredTime().format(DateTimeFormatter.ofPattern("HH:mm")), counts);
    }
}
