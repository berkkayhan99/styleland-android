package app.styleland.social;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    /** Custom Tabs'taki "Styleland sepetine ekle" düğmesi (StyleShopPlugin) — Intent verisi = o anki mağaza sayfası */
    public static final String ACTION_ADD_TO_CART = "app.styleland.social.ADD_TO_CART";
    /** Uygulama canlı siteyi yükler (capacitor.config.ts server.url); paylaşılan link ön izleme + onay ekranına gider */
    private static final String CART_URL = "https://styleland.com.tr/cart?text=";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(StyleShopPlugin.class);
        super.onCreate(savedInstanceState);
        handleShared(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShared(intent);
    }

    /**
     * Paylaş menüsü (ACTION_SEND text/plain: mağaza uygulamasından / tarayıcıdan "Paylaş → Styleland") ya da
     * Custom Tabs sepet düğmesi → Styleland sepetinde ön izleme. Otomatik kayıt YOK: kullanıcı onaylar.
     */
    private void handleShared(Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri uri = intent.getData();
            if (uri == null || !"app.styleland.social".equals(uri.getScheme())
                || !"oauth".equals(uri.getAuthority()) || !"/google".equals(uri.getPath())
                || uri.toString().length() > 8192) return;
            String state = uri.getQueryParameter("state");
            String code = uri.getQueryParameter("code");
            if (state == null || !state.matches("android[.][A-Za-z0-9_-]{43}")
                || code == null || code.isEmpty() || code.length() > 2048) return;
            intent.setData(null);
            intent.setAction(null);
            // Only the original WebView has the signed state cookie and PKCE verifier.
            final String target = Uri.parse("https://styleland.com.tr/api/auth/oauth/google/callback")
                .buildUpon().appendQueryParameter("resume", "android")
                .appendQueryParameter("state", state).appendQueryParameter("code", code).build().toString();
            if (getBridge() != null && getBridge().getWebView() != null) {
                android.webkit.WebView web = getBridge().getWebView();
                web.post(() -> web.loadUrl(target));
            }
            return;
        }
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
