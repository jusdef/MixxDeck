package com.mixxdeck.app;
import android.content.*;
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        UpdateNotifier.schedule(ctx);
    }
}
