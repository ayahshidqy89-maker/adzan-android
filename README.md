# Adzan Android

Aplikasi Adzan Android Native — adzan otomatis saat waktu sholat tiba,
dengan 12 suara muadzin yang sama seperti di aplikasi check-in/pantau.

Tahap awal: adzan saja. Kaena merembet ke Qur'an dan fitur lain.
Wajib native APK — bungkusan web/PWA tidak bisa bunyi otomatis saat
aplikasi tertutup.

## Status

v1.1 (versionCode 3): waktu sholat mengikuti GPS perangkat (cadangan
Banjarmasin bila izin ditolak / lokasi tidak ada), tampilan baru hijau
tua + emas Arrumy, dan ikon aplikasi memakai logo resmi Arrumy
(Gemini v8, dipakai apa adanya). 12 suara muadzin ter-bundle; rotasi:
Subuh selalu Mishary Fajr, 4 sholat lain bergilir (dayOfYear +
prayerIndex) % 11.

PoC: proyek minimal Hello World untuk membuktikan jalur build lewat
GitHub Actions (Gradle di VM tidak bisa mengunduh dependensi karena
proxy me-reset TLS Java). Build APK otomatis tiap push ke `main`
(`.github/workflows/build.yml`); APK diunduh dari tab Actions.
