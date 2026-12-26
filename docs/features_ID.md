# Panduan Fitur (0.0.1)

[English](features.md) | [Bahasa Indonesia](features_ID.md)

## Pemutaran terpadu (lokal, offline, YouTube)

- File audio lokal dibaca lewat Android `MediaStore` jika izin audio diberikan.
- Kamu juga bisa memilih satu atau beberapa folder secara manual di Settings, Local music folders (Storage Access Framework). Pilihan folder tersimpan permanen.
- Pencarian dan ekstraksi stream YouTube dijalankan lewat `libmediora.so`. URL stream diambil ulang sebelum pemutaran dan otomatis diulang sekali jika kedaluwarsa.

## Download offline tanpa FFmpeg

- Ketuk ikon download pada lagu YouTube di halaman Search atau Now Playing.
- Sonora mengunduh format audio asli (`.m4a` `itag 140` diprioritaskan, cadangan `.opus`) ke penyimpanan privat aplikasi (`filesDir/downloads/`).
- Unduhan ditulis ke file sementara `.part`, mengecek `Content-Range` saat resume, dibatasi maksimal 200 MB, lalu dipindahkan secara atomik setelah selesai.
- Semua file download YouTube bisa dihapus dari Settings, Clear downloads tanpa menyentuh file MP3 lokal milikmu.

## Playlist, antrean putar, dan lirik

- Buat playlist lokal di Library, sematkan hingga 4 playlist di atas, buka detail playlist untuk Putar semua atau hapus lagu, dan tambahkan lagu langsung dari Now Playing.
- Geser baris lagu ke kanan untuk memasukkan ke Play next tanpa menghapus antrean manual yang sudah ada.
- Buka panel Queue dari Now Playing untuk menggeser urutan, menghapus satu lagu, atau mengosongkan antrean.
- Ketuk ikon lirik di Now Playing untuk mengambil lirik sinkron atau teks biasa dari LRCLIB. Ketuk baris lirik mana pun untuk langsung lompat ke waktunya.

## Statistik dengar dan kartu Wrapped

- Sonora hanya mencatat durasi pemutaran aktif (waktu jeda dan lompatan di bawah 1 detik diabaikan).
- Rekap Today, This Week, This Month, dan All Time dihitung sesuai zona waktu di Settings (`Asia/Jakarta` / WIB, `Asia/Makassar` / WITA, `Asia/Jayapura` / WIT, `UTC`, dan lainnya).
- Ekspor kartu PNG offline dalam ukuran Story (`1080×1920`) atau Square (`1080×1080`) lewat menu share Android. Setiap kartu menampilkan watermark kecil: `sonora.muaraai.com · github.com/MuaraAI/Sonora`.

## Update dari GitHub Releases

- Saat aplikasi dibuka, Sonora mengecek `https://api.github.com/repos/MuaraAI/Sonora/releases/latest`.
- Jika ada versi semver yang lebih baru, muncul dialog untuk menunda atau mengunduh APK sesuai ABI HP langsung dari GitHub lalu membuka installer sistem.
- Pengecekan manual juga tersedia di Settings, Check updates.
