# Endpoint baru di server klaim: POST /claim-ln

Kode jalur NuKids ada di `server/claim_ln.py`. Hubungkan `tahan_saldo`, `selesaikan`, `lepaskan`, lalu set env `AIRDROP_API_KEY`.

Body: `{"address","time","signature","target"}`
Pesan yang ditandatangani: `claim-ln|<address>|<time>|<target>`

Server wajib:
1. Verifikasi tanda tangan, umur `time`, dan tolak tanda tangan yang sudah dipakai.
2. Rute menurut `target`:
   - `lnurl1…` atau `user@domain` → API NuKids
   - `lnnu…` → API LSP ELNUX
3. Untuk invoice, nominal harus ada dan sama dengan atau di bawah saldo klaim.
4. Kunci/potong saldo sebelum membayar (cegah klaim ganda on-chain + Lightning). Jika status bayar belum pasti, jangan kembalikan saldo dulu.
5. Untuk LNURL/alamat dari pengguna: hanya HTTPS, tolak IP lokal/privat (SSRF).

Balasan sukses: `{"ok":true}`. Gagal: `{"error":"..."}`.
API key NuKids/LSP simpan di server, jangan di APK.
