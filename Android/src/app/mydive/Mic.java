package app.mydive;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/** Lets the microphone work while other apps are open, and shows that it does. */
public final class Mic extends Service {
    static void on(Context context) {
        // Android allows this only while our own screen is open or was just touched.
        try { context.startForegroundService(new Intent(context, Mic.class)); } catch (RuntimeException ignored) { }
    }
    static void off(Context context) { context.stopService(new Intent(context, Mic.class)); }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("mic", "듣는 중 표시", NotificationManager.IMPORTANCE_LOW));
        Notification note = new Notification.Builder(this, "mic").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("My Dive가 듣고 있어").setContentText("끄려면 앱을 열어서 '항상 듣기'를 꺼 줘")
            .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, Main.class), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).build();
        try { startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); } catch (RuntimeException e) { stopSelf(); }
        return START_NOT_STICKY;
    }
}
