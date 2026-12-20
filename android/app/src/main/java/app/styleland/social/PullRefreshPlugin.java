package app.styleland.social;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Aşağı çekip yenileme yardımcısı. Sayfadaki küçük betik (MainActivity.PTR_JS) her dokunuşta
 * "şu an yenileme yapılmasın" bilgisini buraya yollar: iç liste yukarı kaydırılmışsa, açık bir pencere
 * (dialog) varsa ya da sayfa kaydırmayı kilitlemişse aşağı çekmek sayfayı yenilemez.
 */
@CapacitorPlugin(name = "PullRefresh")
public class PullRefreshPlugin extends Plugin {
    static volatile boolean blocked = false;

    @PluginMethod
    public void setBlocked(PluginCall call) {
        blocked = Boolean.TRUE.equals(call.getBoolean("blocked", false));
        call.resolve();
    }
}
