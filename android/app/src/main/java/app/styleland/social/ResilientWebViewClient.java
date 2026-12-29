package app.styleland.social;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;

import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeWebViewClient;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * "Bağlantı yok" ekranı (mobile-shell/index.html) yalnız gerçekten ulaşılamadığında açılsın.
 *
 * Capacitor her ana sayfa hatasında, sunucunun hata kodlarında bile (404, 500, 503), bu ekranı açıyordu; zayıf
 * çekimdeki tek bir zaman aşımı da kullanıcıyı hemen buraya atıyordu. Burada:
 *  - telefonda ağ varsa aynı sayfa sessizce 0,3 / 1,5 / 4 sn arayla yeniden denenir, ekran ancak sonra açılır;
 *  - telefonda ağ yoksa ekran hemen açılır; ağ gelince ya da uygulama öne gelince kaldığı sayfa açılır;
 *  - sunucu geçici hata verirse (502/503/504, Cloudflare 52x) sayfa iki kez daha istenir, sonra sitenin kendi sayfası
 *    görünür; diğer hata kodlarında (ör. 404) sitenin kendi sayfası görünür, "Bağlantı yok" değil;
 *  - iptal edilen yükleme (başka bir yükleme başladı) yok sayılır;
 *  - ekran açıkken yapılan açılış denemesi düşerse sayfaya haber verilir (window.slNavFailed), takılı kalmaz.
 * capacitor.config.ts'te errorPath bu yüzden yok: Capacitor kendisi hiç açmaz, kararı bu sınıf verir.
 * iOS karşılığı: AppDelegate.swift ResilientNavigation.
 */
public class ResilientWebViewClient extends BridgeWebViewClient {
    private static final long[] RETRY_MS = {300, 1500, 4000};
    private static final long[] SERVER_RETRY_MS = {1000, 3000};
    private static final Set<Integer> TRANSIENT = new HashSet<>(Arrays.asList(502, 503, 504, 520, 521, 522, 523, 524, 525, 526, 527, 530));
    private static final String HOME = "https://styleland.com.tr/";

    private final Bridge bridge;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String offlineBase;
    private int failures = 0;
    private int serverRetries = 0;
    private String target = HOME;
    private Runnable pending;
    private boolean networkOk = true;

    public ResilientWebViewClient(Bridge bridge) {
        super(bridge);
        this.bridge = bridge;
        this.offlineBase = bridge.getScheme() + "://" + bridge.getHost() + "/index.html";
        watchNetwork(bridge.getContext());
    }

    @Override
    public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
        super.onPageStarted(view, url, favicon);
        if (isOurs(url)) target = url;
    }

    @Override
    public void onPageFinished(WebView view, String url) {
        super.onPageFinished(view, url);
        if (isWeb(url) && view.getProgress() == 100) {
            failures = 0;
            serverRetries = 0;
        }
    }

    @Override
    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
        super.onReceivedError(view, request, error); // dinleyiciler (aşağı çekip yenileme simgesi) haber alır
        if (!request.isForMainFrame()) return;
        String url = request.getUrl().toString();
        if (!isWeb(url)) return; // yerel sayfa
        int code = error.getErrorCode();
        CharSequence desc = error.getDescription();
        // başka bir yükleme başladı (net::ERR_ABORTED) / desteklenmeyen adres: internetle ilgisi yok
        if (code == ERROR_UNSUPPORTED_SCHEME) return;
        if (code == ERROR_UNKNOWN && desc != null && desc.toString().contains("ERR_ABORTED")) return;
        if (isOurs(url)) target = url;
        if (showingOffline(view)) {
            view.evaluateJavascript("window.slNavFailed && window.slNavFailed()", null);
            return;
        }
        boolean get = "GET".equalsIgnoreCase(request.getMethod());
        if (!networkOk || !get || failures >= RETRY_MS.length) {
            showOffline(view);
            return;
        }
        long delay = RETRY_MS[failures++];
        schedule(delay, () -> view.loadUrl(url));
    }

    @Override
    public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
        // Capacitor burada da "Bağlantı yok" açıyordu (errorPath yok: artık yalnız dinleyicilere haber verir),
        // sitenin kendi yanıtı görünür
        super.onReceivedHttpError(view, request, errorResponse);
        if (!request.isForMainFrame()) return;
        String url = request.getUrl().toString();
        if (!isOurs(url) || !"GET".equalsIgnoreCase(request.getMethod())) return;
        if (!TRANSIENT.contains(errorResponse.getStatusCode()) || serverRetries >= SERVER_RETRY_MS.length) return;
        long delay = SERVER_RETRY_MS[serverRetries++];
        schedule(delay, () -> view.loadUrl(url));
    }

    /** MainActivity.onResume: ekran açıksa ve ağ varsa kaldığı sayfayı hemen dener. */
    public void onAppResumed() {
        WebView view = bridge.getWebView();
        if (view != null && networkOk && showingOffline(view)) openTarget(view);
    }

    // ---------------------------------------------------------------------------------------------------------------

    private void openTarget(WebView view) {
        failures = 0;
        view.loadUrl(target != null ? target : HOME);
    }

    private void showOffline(WebView view) {
        cancelPending();
        failures = 0;
        String url = offlineBase + "?u=" + Uri.encode(target != null ? target : HOME) + "&net=" + (networkOk ? "1" : "0");
        view.loadUrl(url);
    }

    private boolean showingOffline(WebView view) {
        String url = view.getUrl();
        return url != null && url.startsWith(offlineBase);
    }

    private void schedule(long delayMs, Runnable work) {
        cancelPending();
        pending = work;
        main.postDelayed(work, delayMs);
    }

    private void cancelPending() {
        if (pending != null) main.removeCallbacks(pending);
        pending = null;
    }

    private void watchNetwork(Context context) {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;
        try {
            Network active = cm.getActiveNetwork();
            NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
            networkOk = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    main.post(() -> {
                        boolean cameBack = !networkOk;
                        networkOk = true;
                        WebView view = bridge.getWebView();
                        if (cameBack && view != null && showingOffline(view)) main.postDelayed(() -> {
                            if (showingOffline(view)) openTarget(view);
                        }, 500);
                    });
                }

                @Override
                public void onLost(Network network) {
                    main.post(() -> {
                        networkOk = false;
                        WebView view = bridge.getWebView();
                        if (view != null && showingOffline(view)) view.evaluateJavascript("window.dispatchEvent(new Event('offline'))", null);
                    });
                }
            });
        } catch (SecurityException e) {
            networkOk = true; // izin yoksa ağ var say: yeniden denemeler yine çalışır
        }
    }

    private static boolean isWeb(String url) {
        return url != null && (url.startsWith("https://") || url.startsWith("http://")) && !url.startsWith("https://localhost");
    }

    private static boolean isOurs(String url) {
        if (url == null || !url.startsWith("https://")) return false;
        String host = Uri.parse(url).getHost();
        return "styleland.com.tr".equals(host) || "www.styleland.com.tr".equals(host);
    }
}
