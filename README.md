<p align="center"><img src="docs/logo.svg" width="96" alt="Logo HourBoost"></p>

<h1 align="center">HourBoost</h1>

<p align="center">Aplikasi Android ringan untuk menambah jam main game di akun Steam milikmu,<br>
langsung dari ponsel, tanpa komputer, server, root, atau Web API key.</p>

<p align="center"><a href="https://github.com/enggarhakim/hourboost/releases/latest"><b>Unduh APK terbaru</b></a> (Android 8.0 ke atas)</p>

![Tampilan HourBoost: masuk, idle, tema gelap, dan pengaturan](docs/screens.png)

> **Aplikasi tidak resmi. Risiko ditanggung sendiri.** HourBoost tidak terafiliasi dengan Valve. Menambah jam main
> secara otomatis menyalahi Steam Subscriber Agreement, dan Steam bisa membatasi akunmu karenanya. Pembuat aplikasi
> tidak bertanggung jawab atas akibat apa pun.

## Cara mulai

1. Unduh APK dari [rilis terbaru](https://github.com/enggarhakim/hourboost/releases/latest), lalu buka di ponsel.
   Android akan meminta izin memasang aplikasi dari browser atau pengelola berkas.
2. Baca peringatannya, lalu masuk dengan akun Steam.
3. Izinkan notifikasi dan penggunaan baterai tanpa batas supaya sesi tidak terputus.
4. Pilih game, lalu ketuk **mulai idle** di bagian atas.

Bahasa bawaan aplikasi adalah Inggris. Untuk menggantinya, ketuk **English** di halaman masuk. Versi baru bisa dipasang
langsung di atas versi lama, dan pengaturanmu tetap tersimpan.

## Fitur

- Masuk dengan kata sandi dan Steam Guard: kode email, kode autentikator, atau persetujuan di aplikasi Steam.
- Masuk dengan kode QR, tanpa mengetik kata sandi.
- Idle hingga 32 game sekaligus, sesuai batas Steam, juga saat layar mati.
- Menampilkan semua game, termasuk game gratis seperti Dota 2 yang belum pernah dimainkan.
- Menambah game lewat App ID atau tautan Steam. Game itu tampil di urutan teratas.
- Mengurutkan menurut terakhir dimainkan, baru ditambahkan, gratis, berbayar, jam main, atau judul.
- Menampilkan status online dan sedang bermain di Steam, atau menyembunyikannya.
- Lampu indikator: merah tidak idle, kuning menghubungkan atau menunggu, hijau sedang idle.
- Terhubung ulang sendiri, dan berhenti sementara saat kamu bermain di perangkat lain.
- Target jam per game. Game berhenti saat mencapai target, yang lain tetap berjalan.
- Batas waktu idle dan log diagnostik tanpa data akun.
- Tema terang, gelap, dan OLED dengan tujuh warna aksen, dalam bahasa Indonesia dan Inggris.
- Ketuk nomor versi untuk melihat riwayat perubahan dan memasang pembaruan dari GitHub.

## Privasi

Kata sandi hanya dipakai sekali untuk masuk dan tidak pernah disimpan. Sesi dienkripsi dengan kunci di Android Keystore.
Tidak ada pelacakan. Aplikasi hanya menghubungi Steam, dan GitHub saat kamu mencari pembaruan.

## Batasan

- Android dan beberapa merek ponsel masih bisa menghentikan aplikasi di latar belakang. Sesi dilanjutkan saat diizinkan.
- Penghitung waktu berjalan di ponsel. Hanya jam main di daftar yang berasal dari Steam, dan bisa terlambat diperbarui.
- "Gratis" dan "berbayar" menunjukkan cara game masuk ke akunmu, bukan harganya sekarang.
- Keluar akun menghapus sesi dari ponsel. Untuk mencabutnya di Steam juga, pakai "Deauthorize all devices" di
  pengaturan Steam Guard.

## Dokumen

- [Riwayat perubahan](CHANGELOG.md)
- [Cara membangun aplikasi](BUILD.md), [pengujian](docs/TESTING.md), dan [catatan riset](docs/RESEARCH.md) (bahasa Inggris)
- [Lisensi pihak ketiga](THIRD_PARTY_NOTICES.txt)

Ada masalah atau saran? Tulis di [Issues](https://github.com/enggarhakim/hourboost/issues).

## Acuan dan sumber

| Proyek | Yang dipelajari HourBoost | Lisensi |
| --- | --- | --- |
| [ArchiSteamFarm](https://github.com/JustArchiNET/ArchiSteamFarm) | Logika koneksi: batas 32 game, bentrok sesi, batas percobaan, kapan mengulang dan kapan berhenti | [Apache-2.0](licenses/ArchiSteamFarm-Apache-2.0.txt) |
| [CardFarm-Android](https://github.com/UntrustedGuy/CardFarm-Android) | Memakai JavaSteam di Android: masuk, daftar game, idle | [MIT](licenses/CardFarm-Android-MIT.txt) |
| [UpdogFarmer](https://github.com/steevp/UpdogFarmer) | Idle beberapa game dari layanan Android | [GPL-3.0](licenses/UpdogFarmer-GPL-3.0.txt) |

Tidak ada kode yang disalin dari ketiga proyek itu. Koneksi ke Steam memakai
[JavaSteam](https://github.com/Longi94/JavaSteam) ([MIT](licenses/JavaSteam-MIT.txt)), dan tampilannya memakai
[font Ubuntu](https://design.ubuntu.com/font) ([UFL 1.0](licenses/Ubuntu-font-UFL-1.0.txt)). Sumber lainnya tercantum di
halaman "tentang dan sumber" di aplikasi.

## Lisensi

HourBoost tersedia dengan [Lisensi MIT](LICENSE).
