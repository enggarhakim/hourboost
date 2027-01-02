# Riwayat perubahan

## 2.3.0

- **HourBoost kini benar-benar tahu saat kamu bermain di perangkat lain.** Pustaka Steam yang dipakai aplikasi
  membuang laporan itu, jadi sebelumnya game di komputer bisa terganggu. Idle kini menunggu laporan itu sebelum mulai.
  Kalau Steam tidak mengirim kabar sama sekali, idle dimulai setelah 15 detik.
- Masuk dengan kode QR: pindai dengan aplikasi Steam di ponsel lain, atau buka langsung di aplikasi Steam.
- Target jam per game: ketuk "target" di samping game yang dipilih. Game berhenti saat total jam mainnya mencapai
  target, dan game lain tetap berjalan.

## 2.2.0

- Kalau Steam tidak menjawab permintaan daftar game, detail lisensi, atau judul padahal koneksinya baik, aplikasi
  meminta sekali lagi. Sebelumnya daftar gagal dimuat dan muncul galat.
- Server Steam tiruan untuk tes kini menjawab dengan jeda singkat seperti server asli. Jawaban yang terlalu cepat bisa
  hilang dan membuat tes kadang gagal.
- README, riwayat perubahan, dan keterangan repo kini berbahasa Indonesia.

## 2.1.0

- Game yang ditambahkan lewat App ID atau tautan Steam tampil di urutan teratas dengan judul aslinya, bukan "App 570".
- "All" dan "none" menjadi satu tombol: "select" atau "unselect".
- Halaman tentang menjelaskan kegunaan aplikasi, menampilkan versinya, dan menautkan halaman untuk melaporkan masalah.
- Halaman masuk lebih singkat dan rata tengah. Peringatan lengkap tetap muncul sebelum masuk pertama kali dan ada di
  pengaturan.
- Perubahan setiap versi tercantum di aplikasi. Ketuk versi di pengaturan.
- Catatan versi baru dari GitHub tampil sebagai baris yang rapi, bukan Markdown mentah.

## 2.0.0

### Diperbaiki

- **Aplikasi tidak lagi berhenti di "reconnecting" setelah masuk.** Versi 1.0.0 terputus begitu Steam mengirim daftar
  teman, jadi akun yang punya teman atau grup terus terputus dan terhubung lagi, dan game tidak pernah dimuat.
  Penyebabnya, proses rilis membuang dua konstruktor yang dipanggil pustaka Steam secara tidak langsung.
- Game gratis seperti Dota 2 dan game lain yang belum pernah dimainkan kini tampil.
- Steam menampilkan kamu online dan sedang bermain selama idle. Versi 1.0.0 tidak pernah memberi tahu Steam bahwa kamu
  online. Pengaturan "tampilkan sedang bermain di steam" bisa mematikannya.
- Tema gelap kini biru keabu-abuan, jadi jelas berbeda dari tema OLED yang hitam.
- Pencarian dan "tambah" menerima tautan steamcommunity.com selain tautan toko.
- Jumlah pilihan dan "mulai idle" pindah ke atas supaya tidak terpotong layar.

### Koneksi

- Logikanya lebih mengikuti ArchiSteamFarm: jawaban sementara dari Steam dicoba lagi dengan jeda yang makin panjang,
  batas percobaan ditunggu sampai selesai, dan login yang terus ditolak berhenti setelah tiga kali.
- Alasan koneksi terputus tampil di layar utama dan tercatat di log diagnostik.
- Satu pesan yang tidak terbaca tidak lagi memutus koneksi.
- Hanya bagian pustaka Steam yang diperlukan yang aktif, jadi aplikasi tidak lagi meminta detail setiap teman.

### Ditambahkan

- Lampu indikator di samping judul: merah tidak idle, kuning menghubungkan atau menunggu, hijau sedang idle.
- Ketuk versi untuk mencari pembaruan di GitHub, lalu perbarui lewat aplikasi atau unduh dari GitHub. Ukuran, checksum,
  dan kunci penanda berkas diperiksa sebelum dipasang.
- Bahasa Indonesia dan Inggris, terpisah dari bahasa ponsel.
- Tema, warna aksen, dan bahasa bisa diatur di halaman masuk.
- "Tentang dan sumber" mencantumkan semua yang dipakai aplikasi.
- Permintaan izin notifikasi dan penggunaan baterai tanpa batas supaya Android tidak membekukan sesi.
- Peringatan yang lebih jelas sebelum masuk pertama kali.
- Logo baru: jam analog dan tanda plus di atas gamepad.
- Font Ubuntu dan warna aksen merah.

### Diubah

- Tema terang, aksen merah, dan bahasa Inggris menjadi bawaan. Pilihan dari versi 1.0.0 tetap dipakai.

## 1.0.0

Versi pertama: masuk ke Steam dengan Steam Guard, daftar game yang pernah dimainkan, idle hingga 32 game, layanan latar
depan, hubungkan ulang, batas waktu, App ID manual, dan log diagnostik. Tampilan ringkas bergaya terminal dengan tema
OLED, gelap, dan terang serta enam warna aksen. Urutan menurut terakhir dimainkan, baru ditambahkan, gratis, berbayar,
jam main, dan judul.
