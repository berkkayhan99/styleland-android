package app.styleland.social;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.PowerManager;

import androidx.core.app.NotificationManagerCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.regex.Pattern;

/**
 * Sesli arama sırasında telefon gibi davranış: ses ahizeden gelir, "Hoparlör" düğmesi sesi hoparlöre alır, telefon
 * kulağa yaklaşınca ekran kapanır (yanak düğmelere basmasın). Gelen arama bildirimi StylePushService'te.
 * Web karşılığı: src/lib/call-client.ts (window.Capacitor.Plugins.StyleCall).
 */
@CapacitorPlugin(name = "StyleCall")
public class StyleCallPlugin extends Plugin {
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F-]{36}");
    /** görüşme sürüyor mu (MainActivity kilit ekranı zamanlayıcısı okur) */
    static volatile boolean inCall;
    private boolean active;
    private boolean speaker;
    private int savedMode = AudioManager.MODE_NORMAL;
    private PowerManager.WakeLock proximity;

    private AudioManager audio() {
        return (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
    }

    /** Görüşme başladı: iletişim modu, ses ahizede. */
    @PluginMethod
    public void start(PluginCall call) {
        try {
            AudioManager am = audio();
            if (!active) savedMode = am.getMode();
            active = true;
            inCall = true;
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            route(call.getBoolean("speaker", false));
        } catch (Exception ignored) {
            // ses ayarı değişmezse görüşme yine sürer
        }
        call.resolve(state());
    }

    @PluginMethod
    public void setSpeaker(PluginCall call) {
        try {
            if (!active) {
                savedMode = audio().getMode();
                active = true;
                audio().setMode(AudioManager.MODE_IN_COMMUNICATION);
            }
            route(call.getBoolean("on", false));
        } catch (Exception ignored) {
            // cihaz izin vermezse eski hâliyle kalır
        }
        call.resolve(state());
    }

    /** Görüşme bitti: ses ayarı ve kilit ekranı eski hâline döner. */
    @PluginMethod
    public void stop(PluginCall call) {
        release();
        MainActivity.showOverLockScreen(false);
        call.resolve(state());
    }

    /** Gelen arama telefonda başka yerden yanıtlandı / reddedildi: çalan bildirim kalksın. */
    @PluginMethod
    public void dismiss(PluginCall call) {
        String id = call.getString("id", "");
        if (id != null && ID.matcher(id).matches()) {
            NotificationManagerCompat.from(getContext()).cancel("call-" + id, 1);
            IncomingCallActivity.close(id);
        }
        call.resolve();
    }

    @Override
    protected void handleOnDestroy() {
        release();
        super.handleOnDestroy();
    }

    private JSObject state() {
        JSObject r = new JSObject();
        r.put("speaker", speaker);
        r.put("active", active);
        return r;
    }

    private void route(boolean on) {
        AudioManager am = audio();
        if (Build.VERSION.SDK_INT >= 31) {
            boolean done = false;
            if (on) {
                for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                    if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        done = am.setCommunicationDevice(d);
                        break;
                    }
                }
            } else {
                // varsayılan: kulaklık takılıysa kulaklık, değilse ahize
                AudioDeviceInfo earpiece = null;
                boolean headset = false;
                for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                    int t = d.getType();
                    if (t == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) earpiece = d;
                    else if (t != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) headset = true;
                }
                if (!headset && earpiece != null) done = am.setCommunicationDevice(earpiece);
                else {
                    am.clearCommunicationDevice();
                    done = true;
                }
            }
            if (!done) am.setSpeakerphoneOn(on);
        } else {
            am.setSpeakerphoneOn(on);
        }
        speaker = on;
        proximity(!on);
    }

    private void proximity(boolean on) {
        try {
            if (on) {
                if (proximity == null) {
                    PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
                    if (pm == null || !pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return;
                    proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "styleland:call");
                    proximity.setReferenceCounted(false);
                }
                if (!proximity.isHeld()) proximity.acquire(6 * 60 * 60 * 1000L);
            } else if (proximity != null && proximity.isHeld()) {
                proximity.release();
            }
        } catch (Exception ignored) {
            // sensör yoksa ekran açık kalır
        }
    }

    private void release() {
        inCall = false;
        proximity(false);
        if (!active) return;
        active = false;
        speaker = false;
        try {
            AudioManager am = audio();
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
            am.setSpeakerphoneOn(false);
            am.setMode(savedMode == AudioManager.MODE_IN_COMMUNICATION ? AudioManager.MODE_NORMAL : savedMode);
        } catch (Exception ignored) {
            // ses ayarı geri alınamazsa Android kendi düzeltir
        }
    }
}
