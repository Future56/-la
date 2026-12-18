package com.zichi.quench;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class NotificationReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        NotificationHelper.showNotification(
                context,
                "熄 QUENCH",
                "今晚还没熄火，来守护你的火苗吧。");
    }
}
