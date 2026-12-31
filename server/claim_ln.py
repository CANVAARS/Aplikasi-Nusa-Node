"""POST /claim-ln, jalur NuKids. Pasang di server klaim: handle(body) -> (status_http, dict).
Env: AIRDROP_API_KEY (wajib), GELOMBANG, NUX_CLI, DB_PAKAI."""
import json, os, re, sqlite3, subprocess, time, urllib.error, urllib.request

API = "https://apiairdrop.taobot.org/bayar-lnurl"
NUSAN = 1_000_000  # 0,01 NUX

# --- HUBUNGKAN ke saldo klaim server Anda (harus atomik, dipakai juga klaim on-chain) ---
def tahan_saldo(alamat, nusan):  # True jika saldo cukup dan berhasil dikunci
    raise NotImplementedError
def selesaikan(alamat, nusan):   # pembayaran sukses: potong permanen
    raise NotImplementedError
def lepaskan(alamat, nusan):     # pembayaran pasti gagal: kembalikan
    raise NotImplementedError

def tanda_tangan_sah(alamat, sig, pesan):
    r = subprocess.run([os.getenv("NUX_CLI", "nusacoin-cli"), "verifymessage", alamat, sig, pesan],
                       capture_output=True, text=True, timeout=15)
    return r.stdout.strip() == "true"

def sekali_pakai(sig):
    with sqlite3.connect(os.getenv("DB_PAKAI", "claim_ln.db")) as db:
        db.execute("CREATE TABLE IF NOT EXISTS pakai(sig TEXT PRIMARY KEY)")
        return db.execute("INSERT OR IGNORE INTO pakai VALUES(?)", (sig,)).rowcount == 1

def bayar(tujuan, alamat):
    """'sukses', 'gagal' (pasti tidak terbayar), atau 'ragu' (status belum pasti)."""
    data = {"lnurl_or_address": tujuan, "nusan": NUSAN, "penerima_id": alamat,
            "gelombang": os.getenv("GELOMBANG", "gelombang-1")}
    req = urllib.request.Request(API, json.dumps(data).encode(),
        {"Content-Type": "application/json", "X-API-Key": os.environ["AIRDROP_API_KEY"],
         "User-Agent": "NusaClaim/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            j = json.load(r)
        if j.get("error") or j.get("ok") is False or j.get("success") is False:
            return "gagal", str(j.get("error") or j.get("message") or "Pembayaran ditolak")
        return "sukses", ""
    except urllib.error.HTTPError as e:
        if 400 <= e.code < 500 and e.code != 408:
            return "gagal", e.read(200).decode("utf-8", "replace")
        return "ragu", ""
    except Exception:
        return "ragu", ""

def handle(body):
    try:
        alamat, sig, tujuan = (str(body[k]) for k in ("address", "signature", "target"))
        t = int(body["time"])
    except (KeyError, TypeError, ValueError):
        return 400, {"error": "Data tidak lengkap"}
    if not re.fullmatch(r"lnurl1[02-9ac-hj-np-z]{20,}|[a-z0-9._+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+", tujuan):
        return 400, {"error": "Jalur ELNUX belum dibuka. Pakai QR Statis NuKids"}
    if abs(time.time() - t) > 120 or not tanda_tangan_sah(alamat, sig, f"claim-ln|{alamat}|{t}|{tujuan}"):
        return 401, {"error": "Tanda tangan salah"}
    if "AIRDROP_API_KEY" not in os.environ:
        return 503, {"error": "Server belum siap"}
    if not sekali_pakai(sig):
        return 409, {"error": "Permintaan sudah diproses"}
    if not tahan_saldo(alamat, NUSAN):
        return 400, {"error": "Saldo klaim belum cukup (0,01 NUX)"}
    status, pesan = bayar(tujuan, alamat)
    if status == "sukses":
        selesaikan(alamat, NUSAN)
        return 200, {"ok": True}
    if status == "gagal":
        lepaskan(alamat, NUSAN)
        return 400, {"error": pesan}
    return 202, {"error": "Status pembayaran belum pasti. Saldo ditahan sampai dicek admin"}
