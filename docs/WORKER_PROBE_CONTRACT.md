# Kontrak Worker: uji koneksi server LiveKit

Aplikasi Parent (Pengelola Server) memanggil dua aksi baru di `REMOTE_TOKEN_ENDPOINT`.
Semua permintaan memakai header `Authorization: Bearer <Firebase ID token>`, sama seperti aksi lain.

## 1. `probe_server`

Request:

    { "action": "probe_server", "slot": 1 }

Worker:
- Memastikan slot 1..15 sudah dikonfigurasi (`save_server_config`).
- Menerbitkan token uji untuk satu room sementara (misalnya `probe-<slot>-<random>`), berumur pendek, dengan izin join saja.
- Tidak mencatat sesi, tidak mengirim perintah ke Child, dan tidak memakai room yang dipakai sesi nyata.

Response 200:

    { "serverUrl": "wss://...", "participantToken": "...", "room": "probe-...", "serverSlot": 1 }

Response bila slot belum diisi atau aksi tidak didukung: status 4xx dengan `{ "error": "<kode>" }`.
Aplikasi menganggap `error: "unknown_action"` sebagai "Worker belum mendukung uji koneksi".

## 2. `report_probe_status`

Dipanggil aplikasi setelah uji selesai.

Request:

    { "action": "report_probe_status", "slot": 1, "status": "active" | "quota_exhausted" }

Worker menyimpan status itu untuk slot tersebut, dengan aturan yang sama seperti `report_server_status`:
- `active`: slot ditandai AKTIF dan penanda kuota dihapus.
- `quota_exhausted`: slot ditandai KUOTA HABIS, sehingga `get_server_status` mengembalikannya dengan status `quota_exhausted`.

Aplikasi tidak mengirim `dead` lewat aksi ini. Kegagalan sementara tidak menandai server sebagai mati.

## Catatan

- Token uji dibuat dengan API secret di Worker, tidak pernah sampai ke HP.
- Setiap uji memakai beberapa detik dari kuota menit LiveKit.
- Aplikasi melakukan satu uji setelah setiap Simpan dan tidak melakukan uji otomatis lain.
