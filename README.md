# Styleland Android

Styleland'ın Google Play uygulaması. Uygulama bir kabuktur: açılınca canlı https://styleland.com.tr sitesini gösterir, bu yüzden sitedeki her güncelleme uygulamaya anında yansır. Yeni bir Play sürümü yalnızca bu depodaki native kod değiştiğinde gerekir.

Sitenin kendisi bu depoda değildir.

## İmzalı paket (AAB)

Actions → "Android sürümü (AAB)" → Run workflow. Her Play yüklemesinde sürüm kodunu bir artır. Paket imzasız derlenip "aab" dalına konur; Play yükleme anahtarıyla imzalama depo dışında yapılır, anahtar bu depoya girmez.

## Site izleme

Actions, "Site izleme": canlı siteyi dışarıdan yoklar. Yarım saatte bire kuruludur, GitHub yoğunken saatlerce gecikebilir; hızlı uyarıyı sitenin kendi saatlik kontrolü verir. Site üç denemede de açılmazsa iş kırmızı biter ve GitHub depo sahibine e-posta atar. Uyarıyı sınamak için Run workflow, "Uyarı denemesi" kutusunu işaretle. Depoda 60 gün hiç değişiklik olmazsa GitHub zamanlanmış işleri durdurur ve önceden haber verir; Actions sayfasından yeniden açılır.
