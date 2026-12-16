package com.expirymate.app;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;

public class CloudMessaging extends FirebaseMessagingService {
    @Override
    public void onNewToken(String token) {
        Reminders.worker.execute(() -> Reminders.updateToken(getApplicationContext(), token));
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        Map<String, String> data = message.getData();
        Reminders.receive(this, data, message.getSentTime());
    }
}
