package app.styleland.social;

import android.net.Uri;

import androidx.browser.customtabs.CustomTabsIntent;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Google ile giriş: Google uygulama içi WebView'de girişe izin vermez, giriş Chrome Custom Tabs'ta açılır.
 * Dönüşte site app.styleland.social://oauth?t=… adresine yönlendirir; MainActivity bileti WebView'e verir
 * (src/lib/native-auth.ts, src/app/auth/uygulama). Yalnızca Styleland'in kendi giriş adresi açılır.
 */
@CapacitorPlugin(name = "StyleAuth")
public class StyleAuthPlugin extends Plugin {

    @PluginMethod
    public void open(PluginCall call) {
        String url = call.getString("url");
        Uri uri = url == null ? null : Uri.parse(url);
        if (uri == null || !"https".equals(uri.getScheme()) || !MainActivity.isSiteHost(uri.getHost())
                || uri.getPath() == null || !uri.getPath().startsWith("/api/auth/oauth/")) {
            call.reject("Geçersiz giriş adresi");
            return;
        }
        try {
            new CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(getActivity(), uri);
            call.resolve();
        } catch (Exception e) {
            call.reject("Giriş sayfası açılamadı", e);
        }
    }
}
