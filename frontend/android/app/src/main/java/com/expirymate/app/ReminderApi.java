package com.expirymate.app;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.TimeZone;
import org.json.JSONException;
import org.json.JSONObject;

final class ReminderApi {
    static String base(Context context) throws IOException, JSONException {
        try (InputStream in = context.getAssets().open("public/android-api.json")) {
            return new JSONObject(read(in)).getString("base");
        }
    }

    static JSONObject post(String base, String action, String key, String user, String token)
            throws IOException, JSONException {
        URL url = new URL(base + "/api/v1/reminder-devices" + action);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(2200);
            connection.setReadTimeout(3000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("X-Reminder-Key", key);
            connection.setDoOutput(true);
            JSONObject body = new JSONObject().put("zoneId", TimeZone.getDefault().getID())
                    .put("userId", user).put("token", token);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if (status == 401 && action.equals("/sync")) return null;
            if (status == 204) return new JSONObject();
            if (status != 200) throw new IOException("HTTP " + status);
            try (InputStream in = connection.getInputStream()) {
                return new JSONObject(read(in));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) text.append(line);
        return text.toString();
    }
}
