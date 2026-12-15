package com.garagedoor.auto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationCompat.Action;
import androidx.core.app.NotificationCompat.MessagingStyle;
import androidx.core.app.Person;

import com.garagedoor.auto.provider.DoorState;

/**
 * Foreground service that keeps an OPEN / CLOSE notification on screen while the phone is
 * connected to the car. The notification uses MessagingStyle because Android Auto only shows
 * messaging notifications (with their action buttons) on the car display — this is what makes
 * the buttons usable from the car without a Play-Store-approved Android Auto app.
 */
public class GarageDoorNotificationService extends Service {
    public static final String CHANNEL_ID = "garage_door_control";
    public static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_OPEN = "com.garagedoor.auto.ACTION_OPEN";
    public static final String ACTION_CLOSE = "com.garagedoor.auto.ACTION_CLOSE";
    public static final String ACTION_REFRESH = "com.garagedoor.auto.ACTION_REFRESH";
    public static final String ACTION_UPDATE_NOTIFICATION = "com.garagedoor.auto.ACTION_UPDATE_NOTIFICATION";

    static final String EXTRA_STATE = "state";
    static final String EXTRA_MESSAGE = "message";
    /** If set, the service stops itself after this many ms (used by "Test notification"). */
    static final String EXTRA_AUTO_STOP_MS = "auto_stop_ms";

    /** True between onCreate and onDestroy; late status updates must not resurrect a stopped service. */
    private static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = this::stopSelf;
    private DoorState state = DoorState.UNKNOWN;
    private String message = "Checking…";
    private boolean refreshed;

    /** Start (or update) the notification from anywhere. */
    static void start(Context context, Intent extras) {
        Intent i = new Intent(context, GarageDoorNotificationService.class);
        if (extras != null) i.putExtras(extras);
        context.startForegroundService(i);
    }

    /** Push a new state into the running notification. */
    static void update(Context context, DoorState state, String message) {
        if (!running) return;
        Intent i = new Intent(context, GarageDoorNotificationService.class)
                .setAction(ACTION_UPDATE_NOTIFICATION)
                .putExtra(EXTRA_STATE, state.name())
                .putExtra(EXTRA_MESSAGE, message);
        context.startForegroundService(i);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Garage Door Controls", NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Garage door buttons shown while connected to your car");
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_UPDATE_NOTIFICATION.equals(intent.getAction())) {
            String s = intent.getStringExtra(EXTRA_STATE);
            if (s != null) state = DoorState.valueOf(s);
            String m = intent.getStringExtra(EXTRA_MESSAGE);
            if (m != null) message = m;
        }
        startForeground(NOTIFICATION_ID, buildNotification());

        long autoStopMs = intent != null ? intent.getLongExtra(EXTRA_AUTO_STOP_MS, 0) : 0;
        if (autoStopMs > 0) {
            handler.removeCallbacks(autoStop);
            handler.postDelayed(autoStop, autoStopMs);
        }

        if (!refreshed) {
            refreshed = true;
            GarageController.get(this).run(GarageController.Command.REFRESH,
                    (st, msg) -> update(this, st, msg));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(autoStop);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private PendingIntent actionIntent(String action, int requestCode) {
        Intent i = new Intent(this, GarageDoorActionReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(this, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification() {
        String doorName = GarageController.get(this).settings().getDoorName();

        Intent tap = new Intent(this, ConfigActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tapPending = PendingIntent.getActivity(this, 0, tap,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Person door = new Person.Builder().setName(doorName).setImportant(true).build();
        String text = doorName + ": " + message;
        MessagingStyle style = new MessagingStyle(door)
                .setConversationTitle(doorName)
                .addMessage(text, System.currentTimeMillis(), door);

        Action open = new Action.Builder(android.R.drawable.ic_menu_upload, "OPEN",
                actionIntent(ACTION_OPEN, 1)).build();
        Action close = new Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "CLOSE",
                actionIntent(ACTION_CLOSE, 2)).build();
        Action refresh = new Action.Builder(android.R.drawable.ic_menu_rotate, "REFRESH",
                actionIntent(ACTION_REFRESH, 3)).build();

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setStyle(style)
                .setOngoing(true)
                .setOnlyAlertOnce(true) // status updates while the door moves should not re-alert
                .setContentIntent(tapPending)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_HIGH);

        // The most likely action goes first: it is the biggest target on the car screen.
        if (state.isOpenish()) {
            b.addAction(close).addAction(open);
        } else {
            b.addAction(open).addAction(close);
        }
        return b.addAction(refresh).build();
    }
}
