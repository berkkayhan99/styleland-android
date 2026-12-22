package app.styleland.social;

import android.content.Intent;
import android.net.Uri;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Styleland Plus — Google Play Billing abonelik satın alma. Web karşılığı: src/lib/store-client.ts → /api/subscription/google.
 * Ödeme tamamen Google Play'de olur; uygulama yalnız satın alma jetonunu sunucuya iletir, sunucu Google Play Developer
 * API ile doğrular ve onaylar (acknowledge). Ürün: styleland_plus, temel planlar: monthly, yearly.
 */
@CapacitorPlugin(name = "StyleStore")
public class StyleStorePlugin extends Plugin implements PurchasesUpdatedListener {
    private BillingClient client;
    private PluginCall pendingPurchase;

    @Override
    public void load() {
        client = BillingClient.newBuilder(getContext())
            .setListener(this)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .build();
    }

    /** Bağlantı hazır olunca işi çalıştırır; bağlanamazsa çağrıyı reddeder. */
    private void ready(PluginCall call, Runnable work) {
        if (client.isReady()) {
            work.run();
            return;
        }
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult r) {
                if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) work.run();
                else call.reject("Google Play'e bağlanılamadı.");
            }

            @Override
            public void onBillingServiceDisconnected() {
                // bir sonraki çağrıda yeniden bağlanılır
            }
        });
    }

    private void details(List<String> ids, PluginCall call, DetailsCallback cb) {
        List<QueryProductDetailsParams.Product> products = new ArrayList<>();
        for (String id : ids) {
            products.add(QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(BillingClient.ProductType.SUBS).build());
        }
        if (products.isEmpty()) {
            call.reject("ürün yok");
            return;
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build(), (r, result) -> {
            // Billing 8: sonuç QueryProductDetailsResult (bulunanlar + bulunamayanlar)
            if (r.getResponseCode() != BillingClient.BillingResponseCode.OK || result == null) call.reject("Abonelik bilgisi Google Play'den alınamadı.");
            else cb.done(result.getProductDetailsList());
        });
    }

    private interface DetailsCallback {
        void done(List<ProductDetails> list);
    }

    /** { ids } → { products: [{ id, basePlan, price }] } — her temel planın yenilenen dönem fiyatı. */
    @PluginMethod
    public void products(PluginCall call) {
        List<String> ids = new ArrayList<>();
        try {
            JSArray arr = call.getArray("ids");
            if (arr != null) for (Object o : arr.toList()) ids.add(String.valueOf(o));
        } catch (Exception e) {
            call.reject("geçersiz liste");
            return;
        }
        ready(call, () -> details(ids, call, list -> {
            JSArray out = new JSArray();
            for (ProductDetails pd : list) {
                List<ProductDetails.SubscriptionOfferDetails> offers = pd.getSubscriptionOfferDetails();
                if (offers == null) continue;
                for (ProductDetails.SubscriptionOfferDetails o : offers) {
                    if (o.getOfferId() != null) continue; // yalnız temel plan (kampanya teklifleri değil)
                    List<ProductDetails.PricingPhase> phases = o.getPricingPhases().getPricingPhaseList();
                    if (phases.isEmpty()) continue;
                    JSObject p = new JSObject();
                    p.put("id", pd.getProductId());
                    p.put("basePlan", o.getBasePlanId());
                    p.put("price", phases.get(phases.size() - 1).getFormattedPrice());
                    out.put(p);
                }
            }
            JSObject res = new JSObject();
            res.put("products", out);
            call.resolve(res);
        }));
    }

    /** { id, basePlan } → Google Play satın alma penceresi; sonuç onPurchasesUpdated'de. */
    @PluginMethod
    public void purchase(PluginCall call) {
        String id = call.getString("id");
        String basePlan = call.getString("basePlan");
        if (!"styleland_plus".equals(id) || basePlan == null) {
            call.reject("Geçersiz ürün");
            return;
        }
        ready(call, () -> details(Collections.singletonList(id), call, list -> {
            if (list.isEmpty()) {
                call.reject("Abonelik Google Play'de şu an bulunamadı. Biraz sonra tekrar dener misin?");
                return;
            }
            ProductDetails pd = list.get(0);
            String token = null;
            if (pd.getSubscriptionOfferDetails() != null) {
                for (ProductDetails.SubscriptionOfferDetails o : pd.getSubscriptionOfferDetails()) {
                    if (basePlan.equals(o.getBasePlanId()) && o.getOfferId() == null) token = o.getOfferToken();
                }
            }
            if (token == null) {
                call.reject("Bu plan Google Play'de bulunamadı.");
                return;
            }
            BillingFlowParams params = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(
                    BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd).setOfferToken(token).build()))
                .build();
            getActivity().runOnUiThread(() -> {
                pendingPurchase = call;
                BillingResult r = client.launchBillingFlow(getActivity(), params);
                if (r.getResponseCode() != BillingClient.BillingResponseCode.OK && pendingPurchase == call) {
                    pendingPurchase = null;
                    call.reject("Satın alma başlatılamadı.");
                }
            });
        }));
    }

    @Override
    public void onPurchasesUpdated(BillingResult r, List<Purchase> purchases) {
        PluginCall call = pendingPurchase;
        pendingPurchase = null;
        JSObject res = new JSObject();
        int code = r.getResponseCode();
        if (code == BillingClient.BillingResponseCode.USER_CANCELED) {
            res.put("cancelled", true);
        } else if (code == BillingClient.BillingResponseCode.OK && purchases != null) {
            JSArray tokens = new JSArray();
            boolean pending = false;
            for (Purchase p : purchases) {
                if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) tokens.put(p.getPurchaseToken());
                else if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) pending = true;
                // satın alma penceresi dışında tamamlanan işlem: sayfa dinliyorsa sunucuya bildirir
                if (call == null && p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    JSObject ev = new JSObject();
                    ev.put("purchaseToken", p.getPurchaseToken());
                    notifyListeners("transaction", ev);
                }
            }
            if (tokens.length() > 0) res.put("purchaseTokens", tokens);
            else if (pending) res.put("pending", true);
            else res.put("cancelled", true);
        } else if (code == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            // zaten abone: geri yükleme ile aynı
            if (call != null) entitlementsInto(call);
            return;
        } else {
            if (call != null) call.reject("Satın alma tamamlanamadı.");
            return;
        }
        if (call != null) call.resolve(res);
    }

    private void entitlementsInto(PluginCall call) {
        ready(call, () -> client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),
            (r, list) -> {
                JSArray tokens = new JSArray();
                if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    for (Purchase p : list) if (p.getPurchaseState() == Purchase.PurchaseState.PURCHASED) tokens.put(p.getPurchaseToken());
                }
                JSObject res = new JSObject();
                res.put("purchaseTokens", tokens);
                call.resolve(res);
            }));
    }

    /** Satın alımları geri yükle: bu Google hesabındaki geçerli abonelikler. */
    @PluginMethod
    public void restore(PluginCall call) {
        entitlementsInto(call);
    }

    /** Sessiz eşitleme (açılışta). */
    @PluginMethod
    public void entitlements(PluginCall call) {
        entitlementsInto(call);
    }

    /** Google Play abonelik yönetimi/iptal sayfası. */
    @PluginMethod
    public void manage(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions?sku=styleland_plus&package=com.styleland.app"));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        call.resolve();
    }
}
