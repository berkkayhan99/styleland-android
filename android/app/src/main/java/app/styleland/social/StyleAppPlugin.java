package app.styleland.social;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;

import androidx.core.content.pm.PackageInfoCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

/**
 * "Uygulamanı güncelle" uyarısı. Web karşılığı: src/lib/app-update.ts + src/components/app-update-prompt.tsx.
 * info(): yüklü sürüm. updateInfo(): Google Play'e "bu cihaza daha yeni sürüm var mı?" diye sorar
 * (Play'in uygulama içi güncelleme servisi; aşamalı dağıtım ve cihaz uyumluluğu Play tarafında hesaba katılır).
 * openStore(): Play Store'da Styleland sayfasını açar. Bu eklentiyi taşıyan ilk sürüm sitede
 * APP_UPDATE.android.nativeVersionSince olarak yazılı; eklentisiz kabuk ondan eski sayılır.
 */
@CapacitorPlugin(name = "StyleApp")
public class StyleAppPlugin extends Plugin {

    @PluginMethod
    public void info(PluginCall call) {
        try {
            PackageInfo p = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            if (p.versionName == null) {
                call.reject("Sürüm okunamadı");
                return;
            }
            JSObject r = new JSObject();
            r.put("version", p.versionName);
            r.put("build", String.valueOf(PackageInfoCompat.getLongVersionCode(p)));
            call.resolve(r);
        } catch (Exception e) {
            call.reject("Sürüm okunamadı");
        }
    }

    @PluginMethod
    public void updateInfo(PluginCall call) {
        try {
            AppUpdateManager manager = AppUpdateManagerFactory.create(getContext());
            manager.getAppUpdateInfo()
                .addOnSuccessListener(info -> {
                    JSObject r = new JSObject();
                    r.put("availability", info.updateAvailability());
                    r.put("availableVersionCode", info.availableVersionCode());
                    call.resolve(r);
                })
                // Play'den kurulmamış (ör. elle yüklenmiş) ya da Play hizmeti yoksa: bilinmiyor
                .addOnFailureListener(e -> call.reject("Play'e sorulamadı"));
        } catch (Exception e) {
            call.reject("Play'e sorulamadı");
        }
    }

    /** Google Play'in kendi puan penceresi (ne zaman sorulacağı: src/lib/app-review.ts). Çıkıp çıkmayacağına Play karar verir. */
    @PluginMethod
    public void review(PluginCall call) {
        try {
            ReviewManager manager = ReviewManagerFactory.create(getContext());
            manager.requestReviewFlow()
                .addOnSuccessListener(info -> {
                    if (getActivity() == null || getActivity().isFinishing()) {
                        call.reject("Uygulama önde değil");
                        return;
                    }
                    manager.launchReviewFlow(getActivity(), info).addOnCompleteListener(t -> call.resolve());
                })
                .addOnFailureListener(e -> call.reject("Puan penceresi açılamadı"));
        } catch (Exception e) {
            call.reject("Puan penceresi açılamadı");
        }
    }

    /** Yalnızca bu uygulamanın kendi Play sayfası açılır; adres dışarıdan alınmaz. */
    @PluginMethod
    public void openStore(PluginCall call) {
        String pkg = getContext().getPackageName();
        Intent market = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
        market.setPackage("com.android.vending");
        market.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(market);
            call.resolve();
        } catch (ActivityNotFoundException e) {
            try {
                Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
                web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(web);
                call.resolve();
            } catch (ActivityNotFoundException e2) {
                call.reject("Play Store açılamadı");
            }
        }
    }
}
