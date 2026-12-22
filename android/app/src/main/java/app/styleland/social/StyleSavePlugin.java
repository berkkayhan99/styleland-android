package app.styleland.social;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * Görseli cihaza kaydet (Üzerimde Dene → İndir). Android WebView, &lt;a download&gt; ile data:/blob: indirmeyi desteklemez.
 * Android 10+ (API 29): izin istemeden galeriye (Resimler/Styleland) yazar. Android 7–9: depolama izni istememek için
 * görsel paylaşım menüsüyle açılır (kullanıcı "Kaydet"/Dosyalar seçer). Web karşılığı: src/lib/save-image.ts.
 */
@CapacitorPlugin(name = "StyleSave")
public class StyleSavePlugin extends Plugin {

    @PluginMethod
    public void saveImage(PluginCall call) {
        String data = call.getString("data");
        String name = call.getString("name", "styleland");
        if (data == null || !data.startsWith("data:image/")) {
            call.reject("Geçersiz görsel");
            return;
        }
        String mime = data.substring(5, data.indexOf(';') > 0 ? data.indexOf(';') : 15);
        if (!mime.equals("image/jpeg") && !mime.equals("image/png") && !mime.equals("image/webp")) {
            call.reject("Desteklenmeyen görsel türü");
            return;
        }
        byte[] bytes;
        try {
            bytes = Base64.decode(data.substring(data.indexOf(',') + 1), Base64.DEFAULT);
        } catch (IllegalArgumentException e) {
            call.reject("Görsel okunamadı");
            return;
        }
        String ext = mime.equals("image/png") ? ".png" : mime.equals("image/webp") ? ".webp" : ".jpg";
        String file = name.replaceAll("[^A-Za-z0-9_-]", "-") + "-" + System.currentTimeMillis() + ext;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver resolver = getContext().getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, file);
                v.put(MediaStore.Images.Media.MIME_TYPE, mime);
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Styleland");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new Exception("insert");
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) throw new Exception("stream");
                    out.write(bytes);
                }
                v.clear();
                v.put(MediaStore.Images.Media.IS_PENDING, 0);
                resolver.update(uri, v, null, null);
                JSObject r = new JSObject();
                r.put("saved", true);
                call.resolve(r);
            } else {
                File dir = new File(getContext().getCacheDir(), "kaydet");
                if (!dir.exists() && !dir.mkdirs()) throw new Exception("dir");
                File f = new File(dir, file);
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(bytes);
                }
                Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", f);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType(mime);
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                getActivity().startActivity(Intent.createChooser(send, "Görseli kaydet"));
                JSObject r = new JSObject();
                r.put("shared", true);
                call.resolve(r);
            }
        } catch (Exception e) {
            call.reject("Görsel kaydedilemedi");
        }
    }
}
