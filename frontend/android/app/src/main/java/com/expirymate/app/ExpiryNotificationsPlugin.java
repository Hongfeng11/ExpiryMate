package com.expirymate.app;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

@CapacitorPlugin(name = "ExpiryNotifications", permissions = {
    @Permission(alias = "display", strings = { Manifest.permission.POST_NOTIFICATIONS })
})
public class ExpiryNotificationsPlugin extends Plugin {
    private Context app() { return getContext().getApplicationContext(); }

    @PluginMethod
    public void status(PluginCall call) {
        call.resolve(Reminders.status(app(), call.getString("userId", "")));
    }

    @PluginMethod
    public void authorize(PluginCall call) {
        Reminders.channel(app());
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("display") != PermissionState.GRANTED) {
            requestPermissionForAlias("display", call, "afterPermission");
        } else afterPermission(call);
    }

    @PermissionCallback
    private void afterPermission(PluginCall call) {
        call.resolve(new JSObject().put("allowed", Reminders.allowed(app())));
    }

    @PluginMethod
    public void sync(PluginCall call) {
        String user = call.getString("userId", "");
        if (user.isEmpty()) { call.reject("请先登录"); return; }
        Context context = app();
        Reminders.worker.execute(() -> {
            try {
                Reminders.activate(context, user, call.getBoolean("explicit", false), call.getBoolean("pause", false));
                call.resolve(Reminders.status(context, user));
            } catch (Exception e) {
                call.reject("无法同步手机提醒，请检查网络及后端版本后重试。");
            }
        });
    }

    @PluginMethod
    public void disable(PluginCall call) {
        Context context = app();
        Reminders.worker.execute(() -> {
            Reminders.clear(context);
            call.resolve();
        });
    }

    @PluginMethod
    public void preview(PluginCall call) {
        if (Reminders.test(app())) call.resolve();
        else call.reject("请先在系统设置中允许临期通知。");
    }

    @PluginMethod
    public void openSettings(PluginCall call) {
        Intent intent = Build.VERSION.SDK_INT >= 26
                ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app().getPackageName())
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app().getPackageName()));
        getActivity().startActivity(intent);
        call.resolve();
    }

    @Override
    protected void handleOnNewIntent(Intent intent) {
        if (Reminders.OPEN.equals(intent.getAction())) {
            intent.setAction(null);
            notifyListeners("openReminders", new JSObject(), true);
        }
    }
}
