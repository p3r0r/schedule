package com.defu3.raspisanie;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

// После перезагрузки телефона JobScheduler сам фоновую проверку не вернёт,
// поэтому вешаю её заново отсюда.

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            if (new Store(context).notifyEnabled()) Notifier.schedule(context, true);
        } catch (Exception ignored) { }
    }
}
