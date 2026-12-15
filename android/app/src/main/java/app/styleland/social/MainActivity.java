package app.styleland.social;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    /** Custom Tabs'taki "Styleland sepetine ekle" düğmesi (StyleShopPlugin) — Intent verisi = o anki mağaza sayfası */
    public static final String ACTION_ADD_TO_CART = "app.styleland.social.ADD_TO_CART";
    /** Uygulama canlı siteyi yükler (capacitor.config.ts server.url); paylaşılan link ön izleme + onay ekranına gider */
    private static final String SITE = "https://styleland.com.tr";
    private static final String CART_URL = SITE + "/cart?text=";
    /** Google girişi dönüşü (StyleAuthPlugin): app.styleland.social://oauth?t=<devir bileti> ya da ?e=<hata kodu> */
    private static final String AUTH_SCHEME = "app.styleland.social";

    /** Uygulamanın açtığı site (capacitor.config.ts server.url) */
    static boolean isSiteHost(String host) {
        return "styleland.com.tr".equals(host) || "www.styleland.com.tr".equals(host);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(StyleShopPlugin.class);
        registerPlugin(StyleAuthPlugin.class);
        super.onCreate(savedInstanceState);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (!handleAuthReturn(intent)) handleShared(intent);
    }

    /**
     * Custom Tabs'taki Google girişinden dönüş. Bilet yalnızca biçim denetiminden geçirilip WebView'deki
     * /auth/uygulama sayfasına (# kısmında, sunucuya gitmez) verilir; oturumu o sayfa, WebView'in sakladığı
     * doğrulayıcıyla açar. Doğrulayıcı olmadan bilet işe yaramaz.
     */
    private boolean handleAuthReturn(Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return false;
        Uri data = intent.getData();
        if (data == null || !AUTH_SCHEME.equals(data.getScheme()) || !"oauth".equals(data.getHost())) return false;
        intent.setAction(null);
        String t = data.getQueryParameter("t");
        String e = data.getQueryParameter("e");
        String frag;
        if (t != null && t.matches("[A-Za-z0-9_.-]{20,4000}")) frag = "t=" + t;
        else if (e != null && e.matches("[a-z_]{1,30}")) frag = "e=" + e;
        else frag = "e=state";
        final String target = SITE + "/auth/uygulama#" + frag;
        if (getBridge() == null || getBridge().getWebView() == null) return true;
        getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl(target));
        return true;
    }

    /**
     * Paylaş menüsü (ACTION_SEND text/plain: mağaza uygulamasından / tarayıcıdan "Paylaş → Styleland") ya da
     * Custom Tabs sepet düğmesi → Styleland sepetinde ön izleme. Otomatik kayıt YOK: kullanıcı onaylar.
     */
    private void handleShared(Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String link = null;
        if (ACTION_ADD_TO_CART.equals(intent.getAction())) link = intent.getDataString();
        else if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) link = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (link == null || link.trim().isEmpty() || link.length() > 4000) return;
        intent.setAction(null); // döndürme/yeniden oluşturmada aynı paylaşım tekrar işlenmesin
        final String target = CART_URL + Uri.encode(link.trim());
        if (getBridge() == null || getBridge().getWebView() == null) return;
        getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl(target));
    }
}
