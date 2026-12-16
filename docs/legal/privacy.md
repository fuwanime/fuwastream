# Kebijakan Privasi FuwaStream

Terakhir diperbarui: 15 Desember 2026

## Ringkasan

FuwaStream bisa dipakai tanpa akun, dan tanpa akun tidak ada data yang dikirim ke pengembang.
FuwaStream tidak punya iklan maupun pelacak. Akun FuwaStream bersifat opsional: kalau kamu membuatnya,
data akun dan data yang disinkronkan disimpan di server pengembang (`api.fuwanime.cyou`). Data yang
kamu buat disimpan di perangkatmu. Namun aplikasi ini
mengambil konten dari banyak situs pihak ketiga, dan fitur terjemahan manga mengunggah gambar halaman
ke layanan MangaTranslate lewat akun sekali pakai yang dibuat otomatis (lihat bagian koneksi di bawah).

## Data yang disimpan di perangkat

- Riwayat tontonan, posisi episode, penanda posisi pemutaran, dan statistik menonton.
- Favorit, riwayat, dan progres anime, manga, serta novel; koleksi; filter pencarian tersimpan;
  riwayat pencarian (maksimal 12 entri).
- Profil, XP, misi, dan bingkai yang dibuka.
- Pengaturan aplikasi, tautan anime ke AniList (cache), dan statistik sumber.
- Token akses AniList (hanya jika kamu menghubungkan akun AniList) dan progres episode yang sudah dikirim.
- File yang diunduh: episode, chapter manga, dan berkas CBZ.
- Hasil terjemahan manga (cache halaman).
- File akun penerjemah: email sekali pakai, kata sandi, dan kunci API akun MangaTranslate yang dibuat
  otomatis oleh aplikasi.
- Cache gambar dan cache katalog.
- Cookie dan penyimpanan lokal pemutar trailer (WebView).

Semua ini berada di database lokal (Room), penyimpanan privat aplikasi, atau folder unduhan yang
dipilih pengguna. Tidak ada satu pun yang dikirim ke pengembang, kecuali data yang disinkronkan saat
kamu masuk ke akun FuwaStream.

## Data yang tidak dikumpulkan

- Tanpa akun FuwaStream: tidak ada email, nomor telepon, atau nama pengguna yang diisi pengguna.
- Dengan akun FuwaStream (opsional): username, email, kata sandi (disimpan sebagai hash), nama
  perangkat, alamat IP saat terhubung, serta riwayat, favorit, progres, koleksi, profil, dan pengaturan
  yang disinkronkan tersimpan di server pengembang. Untuk menghapus akun beserta datanya, hubungi
  pengembang (lihat Kontak).
- Tidak ada analitik, pelacakan perilaku, iklan, maupun SDK yang memprofilkan pengguna.
- Tidak ada laporan crash otomatis. Jika aplikasi berhenti mendadak, laporan terakhir disimpan hanya di perangkat; pengguna yang memutuskan membagikannya.
- Cookie: pemutar trailer memuat YouTube atau Dailymotion di WebView dengan JavaScript. Situs itu dapat
  menyimpan cookie dan data lokal di perangkat. Data itu tetap di perangkat, dikecualikan dari
  cadangan, dan dihapus oleh "Hapus semua data".

## Koneksi ke layanan pihak ketiga

Jika kamu menghubungkan AniList (opsional, mati secara default), judul dan nomor episode yang selesai kamu tonton dikirim ke `anilist.co` memakai token akunmu; token disimpan di berkas yang tidak ikut cadangan dan dihapus saat putus atau hapus data.

Aplikasi terhubung langsung dari perangkat ke situs berikut. Alamat IP dan User-Agent terlihat oleh
setiap situs yang dihubungi.

| Kelompok | Domain |
| --- | --- |
| Sumber anime dan video | `animein.net` (katalog di `xyz-api.animein.net`), `kuramanime.ing`, `animekompi.sbs`, `rajadonghua.com`, `pixeldrain.com`, `filedon.co`, `krakenfiles.com`, `blogger.com`, `otakudesu.blog`, `otakudesu.show`, `desustream.net`, `desustream.com`, `odcloud.net`, `odvidhide.com`, `archive.org` |
| Sumber manga dan novel | `shinigami.io`, `shngm.io`, `shngm.id`, `shinigami.gg`, `komiku.org`, `komiku.to`, `rawkuma.net`, `webtoons.com`, `katamanga.com`, `kakamanga.com`, `natomanga.com`, `nelomanga.com`, `mangapark.cc`, `ranahnovel.com` |
| Metadata dan lewati intro | `anilist.co`, `aniskip.com` |
| DNS-over-HTTPS | `dns.google` |
| Terjemahan manga (unggah gambar dan email sekali pakai) | `mangatranslate.com`, `akunlama.com` |
| Pembaruan aplikasi | `github.com`, `githubusercontent.com` |
| Akun FuwaStream (opsional, server pengembang) | `fuwanime.cyou` |
| Pemutar trailer (WebView) | `youtube.com`, `youtube-nocookie.com`, `google.com`, `gstatic.com`, `googlevideo.com`, `ytimg.com`, `dailymotion.com`, `dmcdn.net`, `youtu.be` |
| CDN gambar | `pstatic.net`, `rawkuma.com` |

Situs sumber konten dapat menyajikan video dan gambar dari server lain yang alamatnya baru diketahui
saat aplikasi berjalan. Daftar sumber manga yang aktif diambil dari GitHub (`raw.githubusercontent.com`);
GitHub melihat alamat IP dan User-Agent-mu seperti situs lain. Daftar itu bisa mengganti alamat sebuah
sumber; situs pengganti menerima data yang sama seperti yang diterima sumber itu biasanya (alamat IP,
User-Agent, Referer, dan judul atau kata kunci yang kamu cari).

**Sinkronisasi WebDAV bersifat opsional dan nonaktif secara bawaan.** Jika kamu mengisi alamat server WebDAV sendiri (wajib https), aplikasi mengirim dan mengambil file cadangan (favorit, riwayat tonton, progres) ke server itu dengan nama pengguna dan kata sandi yang kamu isi. Server tersebut milikmu, bukan milik kami, dan file-nya tidak dienkripsi di sisi aplikasi. Kredensial disimpan di file privat yang tidak ikut cadangan dan dihapus oleh "Hapus semua data" (file di server tidak ikut terhapus). Penghapusan item tidak ikut tersinkron.

**Nonton bareng bersifat opsional dan hanya muncul jika pengembang mengaktifkan servernya.** Saat kamu membuat atau bergabung ke ruangan, aplikasi terhubung ke server relai milik pengembang dan mengirim kode ruangan, nama profil (maks. 16 karakter), id bingkai, id acak perangkat ini, posisi dan status putar, serta pesan chat dan reaksi yang kamu kirim. Chat bersifat sementara: pesan hanya diteruskan ke anggota ruangan, tidak disimpan di perangkat maupun di basis data, dan hanya 50 pesan terakhir yang ditahan di memori server selama ruangan masih ada. Video tidak lewat server ini. Keluar dari ruangan memutus koneksi.

**Terjemahan manga memakai layanan cloud, bukan di perangkat.** Saat pengguna menerjemahkan chapter,
gambar halaman manga diunggah ke server MangaTranslate dan hasilnya diunduh kembali. Agar bisa memakai
layanan itu, aplikasi membuat akun MangaTranslate sendiri secara otomatis dengan kotak masuk email
sekali pakai dari `akunlama.com` (email akun itu berakhiran `@akunlama.com`, kotak masuknya dapat
dibaca publik). Aplikasi juga mengarahkan pembuatan akun dan panggilan terjemahan lewat proxy HTTP
publik milik pihak lain. Operator proxy dapat melihat alamat IP, situs tujuan, dan waktunya, tetapi
tidak isi lalu lintas HTTPS. Tidak ada yang dikirim jika terjemahan tidak dipakai.

Pencarian alamat (DNS) untuk beberapa situs manga dikirim lewat DNS-over-HTTPS ke `dns.google`
(Google), sehingga nama situs itu terlihat oleh Google. Sebagian koneksi memakai HTTP tanpa enkripsi
(cleartext) karena sumber atau proxy tertentu hanya menyediakannya.

Pengembang tidak menerima, menyimpan, atau menjual data tersebut. Penggunaan layanan pihak ketiga
tunduk pada kebijakan privasi masing-masing layanan.

## Izin aplikasi

| Izin | Kegunaan | Wajib? |
| --- | --- | --- |
| `INTERNET` | Mengambil katalog, memutar video, terjemahan | Ya |
| `ACCESS_NETWORK_STATE` | Mendeteksi Wi-Fi vs data seluler (kualitas video, aturan unduh) | Ya |
| `POST_NOTIFICATIONS` | Notifikasi episode/chapter baru, pembaruan, progres unduhan dan terjemahan | Tidak (opsional) |
| `FOREGROUND_SERVICE` | Dasar untuk layanan latar di bawah | Ya |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Audio saat layar mati atau aplikasi di latar | Ya, untuk audio latar |
| `FOREGROUND_SERVICE_DATA_SYNC` | Unduhan dan terjemahan manga di latar | Ya, untuk unduhan |
| `WAKE_LOCK` | Menjaga perangkat aktif saat memutar atau mengunduh | Ya |
| `REQUEST_INSTALL_PACKAGES` | Membuka pemasang sistem untuk memasang pembaruan yang diunduh di aplikasi | Ya, untuk pembaruan dalam aplikasi |
| `CAMERA` | Memindai kode QR untuk transfer data antarperangkat (hanya di layar itu) | Tidak (opsional) |

## Cadangan dan transfer

Aplikasi punya cadangan harian sendiri ke folder yang dipilih pengguna, dan transfer antarperangkat
lewat kode QR di layar, tanpa server. Jika cadangan otomatis Android aktif, data lokal aplikasi dapat
ikut dicadangkan oleh Google sesuai setelan perangkat; berkas unduhan, file akun penerjemah, dan data
WebView dikecualikan dari cadangan itu.

## Anak-anak

Aplikasi ditujukan untuk pengguna berusia 13 tahun ke atas. Aplikasi tidak mengumpulkan data
pribadi apa pun dari siapa pun, termasuk anak-anak.

## Keamanan

Data tersimpan di penyimpanan privat aplikasi yang dilindungi sandbox Android. Tidak ada data pribadi
yang dikirim ke server pengembang karena server tersebut tidak ada. Pengecualian yang perlu diketahui:
gambar halaman manga yang diterjemahkan dikirim ke MangaTranslate, akun otomatisnya memakai email
publik sekali pakai, dan proxy publik dapat melihat metadata koneksi.

## Hak dan penghapusan data

Data dapat dihapus kapan saja di aplikasi: **Pengaturan → Data → Hapus semua data**. Tindakan ini
menghapus permanen dari perangkat: favorit, riwayat, progres, koleksi, profil, pengaturan, file
unduhan (episode, manga, CBZ), file akun penerjemah, cache gambar/katalog/terjemahan, serta cookie dan
data WebView; pekerjaan latar dibatalkan dan izin folder dilepas. Tindakan ini tidak menghapus berkas
cadangan di folder yang dipilih pengguna sendiri dan tidak menghapus akun MangaTranslate di server
mereka. Menghapus aplikasi menghapus data privat aplikasi, tetapi tidak menghapus berkas cadangan dan
unduhan yang disimpan ke folder pilihan pengguna.

## Perubahan kebijakan

Perubahan akan dirilis bersama versi baru aplikasi dan tercatat di repositori publik:
<https://github.com/fuwanime/fuwastream>

## Kontak

fuwanimereal@gmail.com
