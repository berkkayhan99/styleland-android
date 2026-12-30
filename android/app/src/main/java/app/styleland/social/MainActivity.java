package app.styleland.social;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;

import androidx.core.app.NotificationManagerCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.getcapacitor.BridgeActivity;
import com.getcapacitor.WebViewListener;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;

public class MainActivity extends BridgeActivity {
    /** Custom Tabs'taki "Styleland sepetine ekle" düğmesi (StyleShopPlugin) — Intent verisi = o anki mağaza sayfası */
    public static final String ACTION_ADD_TO_CART = "app.styleland.social.ADD_TO_CART";
    /** Uygulama canlı siteyi yükler (capacitor.config.ts server.url); paylaşılan link ön izleme + onay ekranına gider */
    private static final String CART_URL = "https://styleland.com.tr/cart?text=";
    /** Ana ekran kısayolları (res/xml/shortcuts.xml) yalnızca bu sayfaları açabilir */
    private static final List<String> SHORTCUT_PATHS = Arrays.asList("/finder", "/wardrobe", "/cart");

    /** Bildirime dokunuldu (StylePushService) — EXTRA_PATH = açılacak site içi yol */
    static final String ACTION_OPEN_PUSH = "app.styleland.social.OPEN_PUSH";
    static final String EXTRA_PATH = "path";
    /** Gelen arama bildiriminden açıldı: arama ekranı kilit ekranının üstünde görünür (görüşme bitince kalkar) */
    static final String EXTRA_CALL = "call";
    /** Açılınca kaldırılacak bildirim (Cevapla düğmesi) */
    static final String EXTRA_CANCEL_TAG = "cancelTag";
    private static WeakReference<MainActivity> current = new WeakReference<>(null);
    private static volatile boolean visible;

    static boolean isVisible() {
        return visible;
    }

    /** Uygulama açıksa sayfadaki okunmamış sayaçları hemen tazelenir. */
    static void refreshIfOpen() {
        MainActivity a = current.get();
        if (a == null || !visible) return;
        a.runOnUiThread(() -> {
            if (a.getBridge() != null) a.getBridge().triggerWindowJSEvent("styleland:refresh");
        });
    }

    /** Kilit ekranının üstünde gösterme (yalnız arama sırasında açık; StyleCallPlugin.stop kapatır). */
    static void showOverLockScreen(boolean on) {
        MainActivity a = current.get();
        if (a == null) return;
        a.runOnUiThread(() -> a.applyOverLockScreen(on));
    }

    private void applyOverLockScreen(boolean on) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(on);
            setTurnScreenOn(on);
        } else if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        // görüşme başlamadıysa (cevaplanmadı, sayfa açılamadı) çalma süresi bitince kilit ekranı geri gelir
        if (on) getWindow().getDecorView().postDelayed(() -> {
            if (!StyleCallPlugin.inCall) applyOverLockScreen(false);
        }, 60_000);
    }

    @Override
    public void onResume() {
        super.onResume();
        current = new WeakReference<>(this);
        visible = true;
        if (resilient != null) resilient.onAppResumed();
    }

    @Override
    public void onPause() {
        visible = false;
        super.onPause();
    }

    /**
     * Sayfaya her yüklemede eklenen küçük betik: dokunulan yerde yukarı kaydırılmış bir iç liste, açık bir pencere,
     * harita/kamera gibi kendi hareketini kullanan bir alan ya da kilitli sayfa kaydırması varsa yenilemeyi kapatır.
     */
    private static final String PTR_JS = "(function(){if(window.__slPtr)return;var C=window.Capacitor;"
        + "var P=C&&C.Plugins&&C.Plugins.PullRefresh;if(!P)return;window.__slPtr=1;var last=null;"
        + "function blocked(t){var d=document,s=d.scrollingElement||d.documentElement;if(s.scrollTop>0)return true;"
        + "if(getComputedStyle(d.body).overflowY==='hidden'||getComputedStyle(d.documentElement).overflowY==='hidden')return true;"
        + "for(var e=t;e&&e.nodeType===1&&e!==d.body&&e!==d.documentElement;e=e.parentElement){"
        + "if(e.scrollTop>0)return true;var n=e.tagName;if(n==='CANVAS'||n==='VIDEO'||n==='IFRAME')return true;"
        + "if(e.getAttribute('aria-modal')==='true'||e.getAttribute('role')==='dialog'||e.hasAttribute('data-no-ptr'))return true;}"
        + "return false;}"
        + "document.addEventListener('touchstart',function(ev){var b=false;try{b=blocked(ev.target)}catch(_){}"
        + "if(b!==last){last=b;try{P.setBlocked({blocked:b})}catch(_){}}},{capture:true,passive:true});})();";

    private SwipeRefreshLayout refresher;
    private ResilientWebViewClient resilient;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(StyleShopPlugin.class);
        // görseli galeriye kaydet (Üzerimde Dene → İndir; WebView data:/blob: indirmeyi desteklemez)
        registerPlugin(StyleSavePlugin.class);
        // Styleland Plus aboneliği — Google Play Billing
        registerPlugin(StyleStorePlugin.class);
        // uygulama kapalıyken bildirim
        registerPlugin(StylePushPlugin.class);
        registerPlugin(PullRefreshPlugin.class);
        // sesli arama: ahize / hoparlör, gelen arama bildirimini kaldırma
        registerPlugin(StyleCallPlugin.class);
        // "uygulamanı güncelle" uyarısı: yüklü sürüm + Play'de güncelleme var mı
        registerPlugin(StyleAppPlugin.class);
        super.onCreate(savedInstanceState);
        current = new WeakReference<>(this);
        // "Bağlantı yok" ekranı yalnız gerçekten ulaşılamıyorsa (ResilientWebViewClient)
        resilient = new ResilientWebViewClient(getBridge());
        getBridge().setWebViewClient(resilient);
        setupPullToRefresh();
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
            if (uri != null && "https".equals(uri.getScheme()) && "styleland.com.tr".equals(uri.getHost())) {
                // Ana ekran kısayolu: Muadil bul, Dolabım, Sepet
                String path = uri.getPath();
                if (path == null || !SHORTCUT_PATHS.contains(path)) return;
                intent.setData(null);
                intent.setAction(null);
                final String target = "https://styleland.com.tr" + path;
                if (getBridge() == null || getBridge().getWebView() == null) return;
                WebView web = getBridge().getWebView();
                web.post(() -> web.loadUrl(target));
                return;
            }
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
        if (ACTION_OPEN_PUSH.equals(intent.getAction())) {
            String path = intent.getStringExtra(EXTRA_PATH);
            intent.setAction(null);
            String cancelTag = intent.getStringExtra(EXTRA_CANCEL_TAG);
            if (cancelTag != null && cancelTag.startsWith("call-")) {
                NotificationManagerCompat.from(this).cancel(cancelTag, 1);
                IncomingCallActivity.close(cancelTag.substring(5));
            }
            if (intent.getBooleanExtra(EXTRA_CALL, false)) applyOverLockScreen(true);
            if (path == null || !path.startsWith("/") || path.startsWith("//") || path.contains("\\") || path.length() > 1000) return;
            if (getBridge() == null || getBridge().getWebView() == null) return;
            getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl("https://styleland.com.tr" + path));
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

    /** WebView'i SwipeRefreshLayout içine alır: sayfanın en üstündeyken aşağı çekmek sayfayı yeniler. */
    private void setupPullToRefresh() {
        if (getBridge() == null || getBridge().getWebView() == null) return;
        final WebView web = getBridge().getWebView();
        if (!(web.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) web.getParent();
        int index = parent.indexOfChild(web);
        ViewGroup.LayoutParams params = web.getLayoutParams();
        parent.removeView(web);
        refresher = new SwipeRefreshLayout(this);
        refresher.addView(web, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        parent.addView(refresher, index, params);

        // Sayfa durum çubuğunun altına uzanıyor (StatusBar overlaysWebView): dönen simge durum çubuğunun altında görünsün
        int top = 0;
        int res = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (res > 0) top = getResources().getDimensionPixelSize(res);
        int distance = Math.round(72 * getResources().getDisplayMetrics().density);
        refresher.setProgressViewOffset(false, top, top + distance);
        refresher.setColorSchemeColors(0xFF2B2B2B);
        refresher.setOnChildScrollUpCallback((layout, child) ->
            web.getScrollY() > 0 || web.canScrollVertically(-1) || PullRefreshPlugin.blocked);
        refresher.setOnRefreshListener(() -> {
            PullRefreshPlugin.blocked = false;
            web.reload();
            // Sayfa bir türlü bitmezse simge sonsuza kadar dönmesin
            refresher.postDelayed(() -> refresher.setRefreshing(false), 10000);
        });
        getBridge().addWebViewListener(new WebViewListener() {
            @Override
            public void onPageLoaded(WebView webView) {
                if (refresher != null) refresher.setRefreshing(false);
                PullRefreshPlugin.blocked = false;
                webView.evaluateJavascript(PTR_JS, null);
            }

            @Override
            public void onReceivedError(WebView webView) {
                if (refresher != null) refresher.setRefreshing(false);
            }
        });
    }
}
