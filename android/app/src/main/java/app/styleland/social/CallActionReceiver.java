package app.styleland.social;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.webkit.CookieManager;

import androidx.core.app.NotificationManagerCompat;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Gelen arama bildirimindeki "Reddet": uygulamayı açmadan aramayı reddeder. Oturum çerezi WebView'den alınır, istek
 * yalnız sitenin kendi adresine gider (POST /api/calls/decline). Ağ yoksa arama 45 sn sonra kendiliğinden düşer.
 */
public class CallActionReceiver extends BroadcastReceiver {
    static final String ACTION_DECLINE = "app.styleland.social.CALL_DECLINE";
    static final String EXTRA_ID = "callId";
    private static final String SITE = "https://styleland.com.tr";
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F-]{36}");

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_DECLINE.equals(intent.getAction())) return;
        final String id = intent.getStringExtra(EXTRA_ID);
        if (id == null || !ID.matcher(id).matches()) return;
        NotificationManagerCompat.from(context).cancel("call-" + id, 1);
        IncomingCallActivity.close(id);
        final PendingResult pending = goAsync();
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                String cookie = CookieManager.getInstance().getCookie(SITE);
                c = (HttpURLConnection) new URL(SITE + "/api/calls/decline").openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                if (cookie != null) c.setRequestProperty("Cookie", cookie);
                byte[] body = ("{\"id\":\"" + id + "\"}").getBytes(StandardCharsets.UTF_8);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body);
                }
                c.getResponseCode();
            } catch (Exception ignored) {
                // arama süre dolunca kendiliğinden kapanır
            } finally {
                if (c != null) c.disconnect();
                pending.finish();
            }
        }).start();
    }
}
