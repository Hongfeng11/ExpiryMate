package com.expirymate.app;

import com.getcapacitor.BridgeActivity;
import android.os.Bundle;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle state) {
        registerPlugin(ExpiryNotificationsPlugin.class);
        super.onCreate(state);
    }
}
