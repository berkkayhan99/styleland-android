package app.styleland.social;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONObject;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.PushService;
import org.unifiedpush.android.connector.data.PublicKeySet;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;

import java.nio.charset.StandardCharsets;

/**
 * Bildirimi telefonda gösterir. Android bu servisi uygulama kapalıyken de uyandırır. Yük sunucuda bu cihaz için
 * şifrelenir, burada açılır: { title, body, url, tag, kind } (src/lib/server/push.ts).
 */
public class StylePushService extends PushService {
    static final String CHANNEL_GENERAL = "genel";
    static final String CHANNEL_CALLS = "aramalar";
    private static final long[] RING = { 0, 900, 500, 900, 500, 900, 500, 900 };

    static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager m = c.getSystemService(NotificationManager.class);
        NotificationChannel general = new NotificationChannel(CHANNEL_GENERAL, c.getString(R.string.push_channel_general), NotificationManager.IMPORTANCE_HIGH);
        m.createNotificationChannel(general);
        NotificationChannel calls = new NotificationChannel(CHANNEL_CALLS, c.getString(R.string.push_channel_calls), NotificationManager.IMPORTANCE_HIGH);
        calls.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        calls.enableVibration(true);
        calls.setVibrationPattern(RING);
        m.createNotificationChannel(calls);
    }

    @Override
    public void onNewEndpoint(PushEndpoint endpoint, String instance) {
        PublicKeySet k = endpoint.getPubKeySet();
        if (k == null) StylePushPlugin.failed("Şifreleme anahtarı yok");
        else StylePushPlugin.registered(endpoint.getUrl(), k.getPubKey(), k.getAuth());
    }

    @Override
    public void onRegistrationFailed(FailedReason reason, String instance) {
        StylePushPlugin.failed(reason.name());
    }

    @Override
    public void onUnregistered(String instance) {
        StylePushPlugin.failed("Kayıt kaldırıldı");
    }

    @Override
    @SuppressLint("MissingPermission")
    public void onMessage(PushMessage message, String instance) {
        // şifresi bu cihazın anahtarıyla açılamayan yük bizim sunucumuzdan değildir
        if (!message.getDecrypted()) return;
        JSONObject d;
        try {
            d = new JSONObject(new String(message.getContent(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return;
        }
        boolean call = "call".equals(d.optString("kind"));
        // uygulama ekrandayken arama ekranı zaten çalar; sayaçlar tazelenir
        MainActivity.refreshIfOpen();
        if (call && MainActivity.isVisible()) return;
        NotificationManagerCompat nm = NotificationManagerCompat.from(this);
        if (!nm.areNotificationsEnabled()) return;
        ensureChannels(this);

        String url = d.optString("url", "/");
        String body = d.optString("body", "");
        String tag = d.optString("tag", "");
        if (tag.isEmpty()) tag = "styleland-" + System.currentTimeMillis();
        Intent open = new Intent(this, MainActivity.class)
            .setAction(MainActivity.ACTION_OPEN_PUSH)
            .putExtra(MainActivity.EXTRA_PATH, url)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent tap = PendingIntent.getActivity(this, tag.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, call ? CHANNEL_CALLS : CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_styleland)
            .setColor(0xFF6E1F2E)
            .setContentTitle(d.optString("title", "Styleland"))
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(call ? NotificationCompat.CATEGORY_CALL : NotificationCompat.CATEGORY_SOCIAL);
        if (call) b.setVibrate(RING).setTimeoutAfter(45_000);
        Notification n = b.build();
        if (call) n.flags |= Notification.FLAG_INSISTENT; // yanıtlanana ya da süre bitene dek çalar
        nm.notify(tag, 1, n);
    }
}
