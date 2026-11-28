# Adzan Android

Aplikasi Adzan Android Native — adzan otomatis saat waktu sholat tiba,
dengan 12 suara muadzin yang sama seperti di aplikasi check-in/pantau.

Tahap awal: adzan saja. Kaena merembet ke Qur'an dan fitur lain.
Wajib native APK — bungkusan web/PWA tidak bisa bunyi otomatis saat
aplikasi tertutup.

## Status

PoC: proyek minimal Hello World untuk membuktikan jalur build lewat
GitHub Actions (Gradle di VM tidak bisa mengunduh dependensi karena
proxy me-reset TLS Java). Build APK otomatis tiap push ke `main`
(`.github/workflows/build.yml`); APK diunduh dari tab Actions.
