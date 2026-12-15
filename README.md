# Styleland Android

Styleland'ın Google Play uygulaması. Uygulama bir kabuktur: açılınca canlı https://styleland.com.tr sitesini gösterir, bu yüzden sitedeki her güncelleme uygulamaya anında yansır. Yeni bir Play sürümü yalnızca bu depodaki native kod değiştiğinde gerekir.

Sitenin kendisi bu depoda değildir.

## İmzalı paket (AAB)

Actions → "Android sürümü (AAB)" → Run workflow. Her Play yüklemesinde sürüm kodunu bir artır. Paket imzasız derlenip "aab" dalına konur; Play yükleme anahtarıyla imzalama depo dışında yapılır, anahtar bu depoya girmez.
