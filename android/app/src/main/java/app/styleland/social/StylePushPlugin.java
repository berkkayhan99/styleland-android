package app.styleland.social;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.core.app.NotificationManagerCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import org.unifiedpush.android.connector.ConstantsKt;
import org.unifiedpush.android.connector.UnifiedPush;

/**
 * Uygulama kapalıyken bildirim — kayıt. Sitenin Web Push anahtarıyla (VAPID) Google'ın hattına abone olur; Firebase
 * projesi gerekmez. Gelen bildirimi StylePushService gösterir. Web karşılığı: src/lib/push-client.ts.
 */
@CapacitorPlugin(name = "StylePush", permissions = @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS }))
public class StylePushPlugin extends Plugin {
    private static final Object LOCK = new Object();
    private static final long TIMEOUT_MS = 20_000;
    private static PluginCall waiting;
    private static Handler timer;

    @PluginMethod
    public void status(PluginCall call) {
        JSObject r = new JSObject();
        r.put("permission", permission());
        r.put("fullScreen", canFullScreen());
        call.resolve(r);
    }

    /** Android 14+: gelen aramanın kilit ekranında tam ekran açılması kullanıcı iznine bağlıdır. */
    private boolean canFullScreen() {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager m = getContext().getSystemService(NotificationManager.class);
        return m == null || m.canUseFullScreenIntent();
    }

    /** Telefonun "tam ekran bildirimler" iznini açar (kullanıcı kendisi verir). */
    @PluginMethod
    public void openFullScreen(PluginCall call) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                getActivity().startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getContext().getPackageName())));
            }
            call.resolve();
        } catch (Exception e) {
            call.reject("Ayar açılamadı");
        }
    }

    @PluginMethod
    public void register(PluginCall call) {
        if ("prompt".equals(permission())) requestPermissionForAlias("notifications", call, "onPermission");
        else start(call);
    }

    @PermissionCallback
    private void onPermission(PluginCall call) {
        start(call);
    }

    @PluginMethod
    public void unregister(PluginCall call) {
        try {
            UnifiedPush.unregister(getContext(), ConstantsKt.INSTANCE_DEFAULT);
        } catch (Exception ignored) {
            // kayıt yoksa sorun değil
        }
        call.resolve();
    }

    private String permission() {
        if (Build.VERSION.SDK_INT >= 33) {
            PermissionState s = getPermissionState("notifications");
            if (s == PermissionState.DENIED) return "denied";
            if (s != PermissionState.GRANTED) return "prompt";
        }
        return NotificationManagerCompat.from(getContext()).areNotificationsEnabled() ? "granted" : "denied";
    }

    private void start(PluginCall call) {
        if (!"granted".equals(permission())) {
            JSObject r = new JSObject();
            r.put("permission", "denied");
            call.resolve(r);
            return;
        }
        String key = call.getString("publicKey", "");
        synchronized (LOCK) {
            if (waiting != null) waiting.reject("Yeni kayıt başladı");
            waiting = call;
            if (timer == null) timer = new Handler(Looper.getMainLooper());
            timer.removeCallbacksAndMessages(null);
            timer.postDelayed(() -> failed("Zaman aşımı"), TIMEOUT_MS);
        }
        try {
            Context c = getContext();
            StylePushService.ensureChannels(c);
            // dağıtıcı = uygulamanın kendisi (gömülü Google hattı); telefondaki başka bir dağıtıcı seçilmez
            UnifiedPush.saveDistributor(c, c.getPackageName());
            UnifiedPush.register(c, ConstantsKt.INSTANCE_DEFAULT, null, key);
        } catch (Exception e) {
            failed("Kayıt başlatılamadı");
        }
    }

    private static PluginCall take() {
        synchronized (LOCK) {
            PluginCall c = waiting;
            waiting = null;
            if (timer != null) timer.removeCallbacksAndMessages(null);
            return c;
        }
    }

    static void registered(String url, String p256dh, String auth) {
        PluginCall c = take();
        if (c == null) return;
        JSObject r = new JSObject();
        r.put("permission", "granted");
        r.put("endpoint", url);
        r.put("p256dh", p256dh);
        r.put("auth", auth);
        c.resolve(r);
    }

    static void failed(String why) {
        PluginCall c = take();
        if (c != null) c.reject("Bildirim kaydı yapılamadı: " + why);
    }
}
