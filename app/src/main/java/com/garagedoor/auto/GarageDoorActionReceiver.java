package com.garagedoor.auto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles the OPEN / CLOSE / REFRESH buttons on the notification. */
public class GarageDoorActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;

        GarageController.Command command;
        switch (action) {
            case GarageDoorNotificationService.ACTION_OPEN: command = GarageController.Command.OPEN; break;
            case GarageDoorNotificationService.ACTION_CLOSE: command = GarageController.Command.CLOSE; break;
            case GarageDoorNotificationService.ACTION_REFRESH: command = GarageController.Command.REFRESH; break;
            default: return;
        }
        Context app = context.getApplicationContext();
        // The foreground service keeps the process alive while the command runs and polls.
        GarageController.get(app).run(command,
                (state, message) -> GarageDoorNotificationService.update(app, state, message));
    }
}
