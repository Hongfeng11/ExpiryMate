package com.expirymate.notifications;

import com.expirymate.auth.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/reminder-devices")
public class AndroidDevices {
    private final JdbcTemplate jdbc;
    private final ReminderPlans plans;
    private final FirebaseSender sender;

    public AndroidDevices(JdbcTemplate jdbc, ReminderPlans plans, FirebaseSender sender) {
        this.jdbc = jdbc;
        this.plans = plans;
        this.sender = sender;
    }

    public record Registration(@NotBlank String zoneId,
            @Pattern(regexp = "[A-Za-z0-9_:\\-]{20,1024}") String token, String userId) {}
    public record SyncResult(ReminderPlans.Plan plan, boolean cloud) {}

    @GetMapping("/today")
    public java.util.List<ReminderPlans.DueItem> today(@AuthenticationPrincipal UserPrincipal user,
                                                        @RequestParam String zoneId) {
        return plans.today(user.getId(), LocalDate.now(zone(zoneId)));
    }

    // Login is required to bind. The high-entropy device key can subsequently read
    // only the daily counts for this binding, refresh its token or revoke it.
    @PostMapping
    @Transactional
    public SyncResult bind(@AuthenticationPrincipal UserPrincipal user,
                           @RequestHeader("X-Reminder-Key") String key,
                           @Valid @RequestBody Registration data) {
        if (!user.getId().equals(data.userId())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        String hash = hash(key);
        var zone = zone(data.zoneId());
        if (data.token() != null) {
            // Reassign a token after an offline logout without revoking another installation's key.
            jdbc.update("UPDATE android_reminder_devices SET fcm_token = NULL WHERE fcm_token = ? AND key_hash <> ?",
                    data.token(), hash);
        }
        jdbc.update("""
                INSERT INTO android_reminder_devices (key_hash, user_id, zone_id, fcm_token)
                VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE
                zone_id = VALUES(zone_id), fcm_token = VALUES(fcm_token), last_sync = CURRENT_TIMESTAMP
                """, hash, user.getId(), zone.getId(), data.token());
        if (!owner(hash).equals(user.getId())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return result(user.getId(), zone, data.token());
    }

    @PostMapping("/sync")
    @Transactional
    public SyncResult sync(@RequestHeader("X-Reminder-Key") String key, @Valid @RequestBody Registration data) {
        String hash = hash(key);
        String user = owner(hash);
        ZoneId zone = zone(data.zoneId());
        String token = data.token();
        try {
            jdbc.update("""
                    UPDATE android_reminder_devices SET last_sync = CURRENT_TIMESTAMP,
                    zone_id = ?, fcm_token = ? WHERE key_hash = ?
                    """, zone.getId(), token, hash);
        } catch (DuplicateKeyException conflict) {
            // Only a logged-in bind may transfer a token. Local reminders still work meanwhile.
            jdbc.update("""
                    UPDATE android_reminder_devices SET last_sync = CURRENT_TIMESTAMP,
                    zone_id = ?, fcm_token = NULL WHERE key_hash = ?
                    """, zone.getId(), hash);
            token = null;
        }
        return result(user, zone, token);
    }

    @PostMapping("/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@RequestHeader("X-Reminder-Key") String key) {
        jdbc.update("DELETE FROM android_reminder_devices WHERE key_hash = ?", hash(key));
    }

    private SyncResult result(String user, ZoneId zone, String token) {
        return new SyncResult(plans.plan(user, LocalDate.now(zone), false), token != null && sender.configured());
    }

    private String owner(String hash) {
        return jdbc.queryForList("""
                SELECT user_id FROM android_reminder_devices WHERE key_hash = ?
                AND last_sync > CURRENT_TIMESTAMP - INTERVAL 90 DAY FOR UPDATE
                """, String.class, hash).stream().findFirst().orElseThrow(AndroidDevices::invalidKey);
    }

    private static ZoneId zone(String name) {
        try { return ZoneId.of(name); }
        catch (DateTimeException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "时区无效"); }
    }

    private static ResponseStatusException invalidKey() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    static String hash(String key) {
        if (!key.matches("[a-f0-9]{64}")) throw invalidKey();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
