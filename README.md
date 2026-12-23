# Remote Changhong

Aplikasi remote Android untuk mengontrol TV **Changhong** dari HP. Pengujian dilakukan pada **Changhong AI PONT dengan Android TV 14**.

Proyek terdiri dari aplikasi HP dan Pendamping Remote yang dipasang pada TV. Kompatibilitas model lain perlu diuji. TV perlu menyediakan Android TV Remote Service. HP dan TV menggunakan jaringan Wi-Fi yang sama.

## Pembaruan versi 0.2

- Ikon launcher baru untuk aplikasi HP dan pendamping TV.
- D-pad lingkaran dan ikon kontrol Material yang konsisten.
- Tombol Keyboard serta Saluran TV tetap tersedia saat halaman digulir.
- Perbaikan jarak, area sentuh, status koneksi, inset sistem, dan tampilan kosong pratinjau.

APK berhasil dibangun dan diverifikasi. Tampilan versi ini diperiksa pada emulator Android 15. Pengujian kontrol langsung pada TV belum diulang untuk pembaruan UI ini.

## Fitur

- Tombol arah, OK, kembali, beranda, volume, hening, sumber input, saluran, dan kontrol media.
- Keyboard HP untuk mengetik pada kolom yang dipilih di TV.
- Daftar saluran TV yang dibaca dari TV, pencarian nama, dan pemilihan saluran.
- Pintasan YouTube, Netflix, Spotify, Wi-Fi, Bluetooth, dan Setelan TV.
- Pratinjau layar TV di bawah remote, dengan target hingga 60 FPS yang menyesuaikan beban TV.
- Ketuk gambar TV untuk memilih, geser untuk menggulir, serta touchpad dan kursor.
- Mulai dan hentikan transmisi dari HP.
- Pairing awal melalui kode pada TV dan penyambungan ulang menggunakan identitas yang tersimpan.
- Pengaturan alamat IP, port remote, dan port pairing di aplikasi HP.

TV tetap menampilkan halaman atau aplikasi yang sedang digunakan selama pratinjau aktif. Android menampilkan indikator berbagi layar.

## Persyaratan

- HP Android 8 atau lebih baru.
- TV Android yang kompatibel dengan Android TV Remote Service.
- Jaringan Wi-Fi yang dapat menghubungkan HP dan TV.
- Aplikasi YouTube, Netflix, atau Spotify terpasang pada TV untuk pintasan terkait.

Versi minimum manifest adalah Android 8. Pengujian perangkat keras dilakukan pada TV Android 14. Kompatibilitas versi Android lain belum diverifikasi menyeluruh.

## Memasang aplikasi

1. Bangun APK HP dari modul app dan APK TV dari modul tv.
2. Pasang APK HP pada HP dan APK TV pada TV.
3. Buka Pendamping Remote pada TV.
4. Buka Remote Changhong pada HP, pilih Sambung, lalu cari TV atau masukkan alamat IP TV.
5. Masukkan kode pairing remote yang muncul di layar TV pada aplikasi HP.

Port standar Android TV Remote adalah **6466** untuk kontrol dan **6467** untuk pairing. Port debugging nirkabel Android merupakan koneksi terpisah untuk pemasangan aplikasi dari komputer.

Pencarian otomatis saat ini mengenali nama AI PONT. Untuk model lain, gunakan alamat IP secara manual dan uji kompatibilitasnya.

## Pratinjau layar dan sentuhan

1. Tekan Lihat layar pada HP.
2. Setujui permintaan berbagi layar pada TV. Android meminta persetujuan untuk setiap sesi baru.
3. Tekan Aktifkan kursor TV, lalu aktifkan Kursor Remote pada Aksesibilitas TV.
4. Ketuk gambar untuk klik atau geser gambar untuk menggulir daftar.
5. Gunakan touchpad untuk memindahkan kursor.
6. Tekan Hentikan pada HP untuk mengakhiri transmisi. Sesi juga dapat dihentikan melalui notifikasi pendamping pada TV.

Aksesibilitas dipakai untuk membaca struktur elemen layar dan menjalankan aksi klik atau gulir. TV yang diuji membatalkan suntikan sentuhan mentah. Dukungan sentuhan bergantung pada aksi aksesibilitas yang disediakan aplikasi tujuan.

Pendamping berhenti menangkap layar setelah sekitar satu menit tanpa permintaan dari HP. Pratinjau ringan memakai JPEG lebar 480 piksel, buffer tangkapan yang dipakai ulang, dan hanya bingkai terbaru. Target 60 FPS bukan jaminan: penangkapan otomatis diperlambat bila waktu encoding meningkat agar beban TV terkendali. FPS dan jeda aktual bergantung pada TV, perubahan gambar, dan jaringan. Video yang dilindungi aplikasi dapat terlihat hitam.

## Privasi dan koneksi

Identitas klien dibuat secara lokal pada setiap pemasangan aplikasi. Data pasangan dan sertifikat disimpan di penyimpanan internal aplikasi.

Pratinjau memakai TLS dengan autentikasi sertifikat HP. Permintaan sesi dibuka melalui koneksi remote yang telah dipasangkan dan dikonfirmasi pada TV. Sertifikat server pendamping diingat setelah koneksi pertama. Menghapus data pendamping dapat mengubah identitas server.

Aplikasi belum diaudit keamanannya secara independen. Gunakan pada jaringan pribadi yang dipercaya. Menu koneksi VPN privat tersedia. Pengaturan akun VPN pada HP dan TV serta pengujian lintas jaringan masih diperlukan.

Kode pairing pengguna, IP pribadi, sertifikat perangkat, kunci signing, kata sandi build, log, dan tangkapan layar pengujian merupakan data lokal. Berkas-berkas tersebut dikecualikan oleh .gitignore.

## Kontrol beda jaringan

Aplikasi menyediakan menu Sambung kemudian Jarak jauh melalui VPN. Pasang Tailscale pada HP dan Android TV, login ke akun yang sama, aktifkan koneksi VPN di kedua perangkat, lalu masukkan alamat IPv4 Tailscale TV pada menu tersebut.

TV harus tetap terhubung ke internet dan layanan remote tersedia. Pratinjau sesi baru tetap meminta persetujuan berbagi layar pada TV. Kecepatan lintas internet bergantung pada jaringan kedua perangkat dan jalur VPN.

Identitas sertifikat TV yang sudah dipasangkan dikenali kembali ketika alamat koneksinya berubah, misalnya dari IP rumah ke IP VPN. Sertifikat yang belum dikenal tetap memerlukan pairing.

Pengaturan koneksi VPN tersedia pada aplikasi. Pengujian kontrol lintas jaringan belum selesai.

Panduan resmi Tailscale tersedia pada https://tailscale.com/docs/install/android.

## Daftar saluran TV

Tekan Saluran TV pada HP. Pada penggunaan pertama, izinkan Pendamping Remote membaca daftar TV melalui dialog Android pada TV. Daftar diambil dari TvContract dengan izin READ_TV_LISTINGS dan hanya memuat saluran yang dapat ditampilkan, dengan mengecualikan baris rekomendasi berjenis preview.

Nama dan nomor saluran mengikuti data TV. Gunakan kolom pencarian untuk menemukan saluran, lalu ketuk barisnya. Daftar saluran dikirim melalui TLS dengan autentikasi sertifikat HP. Tangkapan layar tidak perlu dinyalakan untuk mengambil daftar saluran.

Pembacaan daftar sudah berhasil diuji pada Changhong AI PONT. Pemilihan saluran dari daftar HP belum diverifikasi secara menyeluruh.

## Membangun dengan Android Studio

1. Pasang Android Studio dengan JDK yang mendukung Android Gradle Plugin 8.13.1.
2. Pasang Android SDK Platform 36.
3. Buka folder proyek ini di Android Studio dan lakukan Gradle Sync.
4. Bangun modul app dan tv menggunakan menu Build APKs.

Proyek memakai Gradle 8.14.3 dan Android Gradle Plugin 8.13.1. Gradle Wrapper belum disertakan. Android Studio atau instalasi Gradle lokal diperlukan.

## Membangun melalui PowerShell

Alternatif ini memakai JDK, Android SDK Platform 36, dan Build Tools 36.0.0 yang sudah terpasang.

Jalankan ./build-local.ps1 dari PowerShell. Parameter Sdk, Jdk, BuildDirectory, dan OutputDirectory dapat dipakai untuk menentukan lokasi alat serta hasil build.

APK dihasilkan pada folder dist. Kunci signing dan berkas build lokal disimpan pada .local-build. Setiap pengembang membuat identitas signing lokalnya sendiri. Simpan kunci tersebut secara privat agar pembaruan APK tetap memakai identitas signing yang sama.

## Struktur proyek

- app berisi aplikasi remote HP.
- tv berisi aplikasi pendamping, penangkapan layar, dan layanan kursor.
- build-local.ps1 menyediakan build alternatif melalui SDK lokal.
- .gitignore mengecualikan hasil build dan data pribadi.

## Status pengujian

Pada Changhong AI PONT, pratinjau, penghentian transmisi, klik pada ikon Setelan, gulir daftar Aksesibilitas, keyboard, volume, hening, dan pembukaan aplikasi telah diuji. Bluetooth memerlukan izin Perangkat di sekitar.

Perbaikan juga mencakup penanda input IME, pemrosesan intent baru, pemilihan task tujuan, dan pengurangan penundaan paket TCP pada jalur pratinjau.

Power, bangun dari mati penuh, perpindahan saluran siaran, seluruh kontrol media, dan pemakaian lintas jaringan belum diverifikasi secara menyeluruh.

## Referensi

Format protokol kontrol mengacu pada Android TV Remote v2 dan proyek androidtvremote2.

- https://github.com/tronikos/androidtvremote2
- https://developer.android.com/media/grow/media-projection
- https://developer.android.com/guide/topics/ui/accessibility/service

### Kursor, teks, dan suara

Aktifkan **Kursor Remote** di Aksesibilitas TV melalui tombol **Izin kursor di TV**. Setelah itu **Aktifkan kursor** dan touchpad dapat dipakai tanpa transmisi layar. Gerakan hanya menyimpan posisi terbaru dan mengikuti pembaruan layar TV. Koneksi kontrol memakai mutual TLS pada port 8745, terpisah dari gambar. Gunakan **Matikan kursor** untuk mengakhiri sesi.

Pilih kolom teks di TV, buka **Keyboard**, lalu **Kirim**. Pendamping menggunakan aksi aksesibilitas SET_TEXT untuk mengganti isi kolom yang sedang fokus; teks di HP baru dihapus setelah TV melaporkan aksi berhasil. Sebagian aplikasi TV tidak menyediakan kolom/aksi aksesibilitas sehingga mungkin belum mendukungnya. **Bicara jadi teks** membuka layanan pengenalan suara HP, menampilkan hasil untuk diperiksa, lalu pengguna menekan Kirim. Ini dikte, bukan pengiriman rekaman audio; pemrosesan suara mengikuti layanan pengenalan suara di HP dan mungkin memakai internet.
