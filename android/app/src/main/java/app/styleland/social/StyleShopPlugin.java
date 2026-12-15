package app.styleland.social;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;

import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.ContextCompat;

import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Ortak sepet — uygulama içi mağaza tarayıcısı (Chrome Custom Tabs).
 * Araç çubuğunda ve menüde "Styleland sepetine ekle": Custom Tabs, basıldığında O ANKİ SAYFANIN ADRESİNİ PendingIntent'in
 * verisi olarak MainActivity'ye gönderir (yalnızca adres; mağazanın çerezi/oturumu/şifresi uygulamaya geçmez).
 * Custom Tabs destekleyen tarayıcı yoksa sistem tarayıcısı açılır (düğme olmadan) — kullanıcı Paylaş → Styleland ile devam eder.
 */
@CapacitorPlugin(name = "StyleShop")
public class StyleShopPlugin extends Plugin {

    @PluginMethod
    public void openStore(PluginCall call) {
        String url = call.getString("url");
        if (url == null || !url.startsWith("https://")) {
            call.reject("Geçersiz mağaza linki");
            return;
        }
        Activity activity = getActivity();
        Intent add = new Intent(activity, MainActivity.class);
        add.setAction(MainActivity.ACTION_ADD_TO_CART);
        // Custom Tabs geçerli sayfanın adresini bu Intent'in verisine yazar → değiştirilebilir (MUTABLE) olmalı
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        PendingIntent pending = PendingIntent.getActivity(activity, 4711, add, flags);

        CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder()
                .setShowTitle(true)
                .addMenuItem("Styleland sepetine ekle", pending);
        Bitmap icon = cartIcon(activity);
        if (icon != null) builder.setActionButton(icon, "Styleland sepetine ekle", pending, true);
        try {
            builder.build().launchUrl(activity, Uri.parse(url));
            call.resolve();
        } catch (Exception e) {
            call.reject("Mağaza açılamadı", e);
        }
    }

    private static Bitmap cartIcon(Activity a) {
        Drawable d = ContextCompat.getDrawable(a, R.drawable.ic_cart_add);
        if (d == null) return null;
        int size = Math.round(24 * a.getResources().getDisplayMetrics().density);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(c);
        return b;
    }
}
