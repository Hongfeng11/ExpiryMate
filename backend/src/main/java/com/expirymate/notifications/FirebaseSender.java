package com.expirymate.notifications;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class FirebaseSender {
    enum Result { SENT, INVALID_TOKEN, RETRY }
    private final ObjectMapper mapper;
    private final String project;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private GoogleCredentials credentials;

    FirebaseSender(ObjectMapper mapper, @Value("${app.fcm.project-id:}") String project) {
        this.mapper = mapper;
        this.project = project.trim();
    }

    boolean configured() { return !project.isBlank(); }

    Result send(String token, Map<String, String> data) throws IOException, InterruptedException {
        if (credentials == null) {
            credentials = GoogleCredentials.getApplicationDefault()
                    .createScoped("https://www.googleapis.com/auth/firebase.messaging");
        }
        credentials.refreshIfExpired();
        var message = Map.of("token", token, "data", data,
                "android", Map.of("priority", "HIGH", "ttl", "3600s", "collapse_key", "daily-expiry"));
        var request = HttpRequest.newBuilder(URI.create("https://fcm.googleapis.com/v1/projects/" + project + "/messages:send"))
                .header("Authorization", "Bearer " + credentials.getAccessToken().getTokenValue())
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of("message", message))))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) return Result.SENT;
        if (response.statusCode() == 404 && response.body().contains("UNREGISTERED")) return Result.INVALID_TOKEN;
        return Result.RETRY;
    }
}
