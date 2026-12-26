# Known-Good Baseline — 17 Desember 2026

Status: **TERUJI BERFUNGSI**

Catatan ini merekam kondisi Promagh/nmaX setelah Live Camera anggota keluarga berhasil pulih.

## Android source yang berhasil diuji

- Branch workflow: `main`
- Android Build `source_ref`: `dd8976e6821c209e53fdb74fac6eb7975cac0668`
- Versi sumber: basis Android v0.1.528
- Hasil uji pengguna: **fungsi anggota keluarga dan Live Camera sudah berfungsi kembali**.

Penting: SHA di atas adalah sumber Android Build. Jangan menganggapnya sebagai SHA sumber Worker.

## Worker

- Worker tidak di-deploy ulang dalam proses pemulihan ini.
- Perubahan pemisahan Room Camera dan Screen Mirroring yang sebelumnya telah diuji berfungsi harus dipertahankan.
- Jangan mengubah atau men-deploy Worker hanya untuk mengulang pemulihan Android ini.
- SHA deployment Worker yang tepat belum dicatat/ diverifikasi dalam catatan ini. Verifikasi dari riwayat deployment Cloudflare sebelum melakukan rollback atau perubahan Worker.

## Aturan menjaga baseline

1. Jangan menimpa atau mengubah sumber Android baseline ini tanpa alasan dan persetujuan yang jelas.
2. Sebelum setiap Android Build, periksa nilai `source_ref` secara khusus. Jangan mengandalkan default workflow karena nilainya dapat berubah.
3. Untuk mengulang build dari baseline Android, gunakan:
   - Branch: `main`
   - `source_ref`: `dd8976e6821c209e53fdb74fac6eb7975cac0668`
4. Jangan gunakan SHA Android ini untuk workflow Deploy Worker.
5. Jangan melakukan deploy Worker sebagai bagian dari build Android.
6. Sebelum perubahan berikutnya, catat baseline ini dan ubah hanya bagian yang memang menjadi sasaran perbaikan. Pertahankan fitur lain yang sudah berfungsi.

## Perangkat uji yang disebutkan

- nmaX / anggota keluarga: Android 13, Redmi 2209116AG.
- Promagh / akun utama: Android 16, Redmi Note 8 Pro.

## Catatan pemulihan

Masalah sebelumnya muncul setelah Android Build dijalankan dengan `source_ref` yang keliru. Pengujian ulang dengan sumber Android di atas membuat fungsi kembali normal menurut konfirmasi pengguna pada 17 Desember 2026.

Catatan ini adalah rekaman kondisi yang telah diuji, bukan jaminan bahwa semua komponen backend telah dicadangkan. Sebelum perubahan backend, verifikasi konfigurasi dan deployment aktif secara terpisah.
