#!/usr/bin/env python3
"""
ParanoidTV / ParanoidVPN — Generator zaszyfrowanych pakietów Auto-Config (.pconf).

Szyfruje zestaw profili WireGuard (.conf) + link VPS (vless://) w formacie
w 100% kompatybilnym z `AutoConfigBundle.kt`:
  - PBKDF2-HMAC-SHA256 (100 000 iteracji, 256-bit key, 16-byte random salt)
  - AES-256-GCM (12-byte random IV, 128-bit auth tag)
  - Nazwa pliku slotu: sha256("paranoid-slot:" + CODE.upper())[:16] + ".pconf"

Przykład użycia:
  python scripts/build_autoconfig_bundle.py \
    --code MARIAN \
    --name "Domowy Pakiet" \
    --vps "vless://..." \
    --mode chaining \
    --conf profile1.conf profile2.conf \
    --out-dir ./out
"""
import argparse
import base64
import hashlib
import json
import os
import sys
from pathlib import Path

try:
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError:
    print(
        "[BŁĄD] Brak biblioteki Python 'cryptography'. Zainstaluj: pip install cryptography",
        file=sys.stderr,
    )
    sys.exit(1)

PBKDF2_ITERATIONS = 100_000


def slot_filename(code: str) -> str:
    normalized = code.strip().upper()
    digest = hashlib.sha256(f"paranoid-slot:{normalized}".encode("utf-8")).digest()
    return f"{digest[:8].hex()}.pconf"


def encrypt_envelope(plain_json: str, passphrase: str) -> str:
    salt = os.urandom(16)
    iv = os.urandom(12)
    key = hashlib.pbkdf2_hmac(
        "sha256",
        passphrase.encode("utf-8"),
        salt,
        PBKDF2_ITERATIONS,
        dklen=32,
    )
    ct = AESGCM(key).encrypt(iv, plain_json.encode("utf-8"), None)
    envelope = {
        "v": 1,
        "alg": "aes-256-gcm",
        "salt": base64.b64encode(salt).decode("ascii"),
        "iv": base64.b64encode(iv).decode("ascii"),
        "ct": base64.b64encode(ct).decode("ascii"),
    }
    return json.dumps(envelope, separators=(",", ":"))


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Buduje zaszyfrowany plik .pconf dla ParanoidTV / ParanoidVPN."
    )
    parser.add_argument("--code", required=True, help="Kod dostępu (np. MARIAN)")
    parser.add_argument("--name", default="Pakiet Startowy", help="Nazwa pakietu wyświetlana po imporcie")
    parser.add_argument("--vps", default="", help="Link vless://... (opcjonalnie)")
    parser.add_argument(
        "--mode",
        default="chaining",
        choices=["standard", "amnezia_wg", "vless_reality", "chaining"],
        help="Domyślny tryb maskowania po imporcie",
    )
    parser.add_argument("--doh", default="cloudflare", help="Domyślny DoH (cloudflare / quad9 / mullvad)")
    parser.add_argument("--mtu", type=int, default=1280, help="Domyślne MTU (1200..1500)")
    parser.add_argument("--conf", nargs="*", default=[], help="Ścieżki do plików .conf WireGuard (Proton)")
    parser.add_argument("--out-dir", default=".", help="Katalog wyjściowy na plik <slot>.pconf")
    args = parser.parse_args()

    code = args.code.strip().upper()
    if len(code) < 3:
        print("[BŁĄD] Kod dostępu musi mieć co najmniej 3 znaki.", file=sys.stderr)
        return 1

    profiles = []
    for raw_path in args.conf:
        path = Path(raw_path)
        if not path.is_file():
            print(f"[BŁĄD] Nie znaleziono pliku: {path}", file=sys.stderr)
            return 1
        conf_text = path.read_text(encoding="utf-8").strip()
        profiles.append({"name": path.stem, "conf": conf_text})

    vps_uri = args.vps.strip()
    if not vps_uri and not profiles:
        print("[BŁĄD] Podaj co najmniej jeden plik --conf lub link --vps.", file=sys.stderr)
        return 1

    payload = {
        "paranoid_bundle": 1,
        "name": args.name,
        "default_mode": args.mode,
        "default_doh": args.doh,
        "default_mtu": args.mtu,
        "profiles": profiles,
    }
    if vps_uri:
        payload["vps_uri"] = vps_uri

    plain_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    encrypted = encrypt_envelope(plain_json, code)

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    filename = slot_filename(code)
    out_file = out_dir / filename
    out_file.write_text(encrypted, encoding="utf-8")

    print(json.dumps({
        "file": str(out_file.resolve()),
        "slot": filename,
        "code": code,
        "profiles_count": len(profiles),
        "has_vps": bool(vps_uri),
    }))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
