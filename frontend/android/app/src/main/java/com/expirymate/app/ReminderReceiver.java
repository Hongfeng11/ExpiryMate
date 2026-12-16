package com.expirymate.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        Context app = context.getApplicationContext();
        Reminders.worker.execute(() -> {
            try {
                Reminders.check(app, Reminders.ALARM.equals(intent.getAction()));
            } finally {
                result.finish();
            }
        });
    }
}
