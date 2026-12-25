#!/usr/bin/env python3
"""
ParanoidTV / ParanoidVPN — Generator zaszyfrowanych pakietów Auto-Config v2 (.pconf).

Format v2 (100% kompatybilny z `AutoConfigBundle.kt`):
  - Losowy kod dostępu Crockford Base32 (min. 12 znaków, generowany przez `secrets`)
  - Nazwa slotu: pierwsze 16 znaków hex z PBKDF2-HMAC-SHA256(CODE, sól b"paranoid-slot-v2", 600 000 iteracji) + ".pconf"
  - Klucz AES-256-GCM: osobne PBKDF2-HMAC-SHA256(CODE, losowa sól 16 B, 600 000 iteracji), `"v": 2`
  - Liczba iteracji jest stała w kodzie (zależna od wersji v2), nigdy nie jest zapisywana/odczytywana z pliku.

Przykład użycia:
  python scripts/build_autoconfig_bundle.py \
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
import secrets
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

ENVELOPE_VERSION = 2
PBKDF2_ITERATIONS_V2 = 600_000
SLOT_SALT_V2 = b"paranoid-slot-v2"
CROCKFORD_BASE32 = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
MIN_CODE_LENGTH = 12


def generate_access_code(length: int = MIN_CODE_LENGTH) -> str:
    if length < MIN_CODE_LENGTH:
        raise ValueError(f"Kod dostępu musi mieć co najmniej {MIN_CODE_LENGTH} znaków Crockford Base32.")
    return "".join(secrets.choice(CROCKFORD_BASE32) for _ in range(length))


def slot_filename(code: str) -> str:
    normalized = code.strip().upper()
    derived = hashlib.pbkdf2_hmac(
        "sha256",
        normalized.encode("utf-8"),
        SLOT_SALT_V2,
        PBKDF2_ITERATIONS_V2,
        dklen=32,
    )
    return f"{derived[:8].hex()}.pconf"


def encrypt_envelope(
    plain_json: str,
    passphrase: str,
    salt: bytes | None = None,
    iv: bytes | None = None,
) -> str:
    salt_bytes = salt if salt is not None else os.urandom(16)
    iv_bytes = iv if iv is not None else os.urandom(12)
    key = hashlib.pbkdf2_hmac(
        "sha256",
        passphrase.encode("utf-8"),
        salt_bytes,
        PBKDF2_ITERATIONS_V2,
        dklen=32,
    )
    ct = AESGCM(key).encrypt(iv_bytes, plain_json.encode("utf-8"), None)
    envelope = {
        "v": ENVELOPE_VERSION,
        "alg": "aes-256-gcm",
        "salt": base64.b64encode(salt_bytes).decode("ascii"),
        "iv": base64.b64encode(iv_bytes).decode("ascii"),
        "ct": base64.b64encode(ct).decode("ascii"),
    }
    return json.dumps(envelope, separators=(",", ":"))


def normalize_vps_node(raw: dict) -> dict:
    if not isinstance(raw, dict):
        raise ValueError("Każdy element vps_nodes musi być obiektem JSON.")
    uri = str(raw.get("uri", "")).strip()
    if not uri or not uri.lower().startswith(("vless://", "hy2://", "hysteria2://", "ss://")):
        raise ValueError(f"Nieprawidłowy lub brakujący URI w vps_nodes: {uri!r}")
    name = str(raw.get("name", "")).strip() or "Kraj"
    cc = str(raw.get("country_code", "")).strip().upper()
    provider = str(raw.get("provider", "")).strip() or "Proton VPN"
    node = {
        "name": name,
        "provider": provider,
        "uri": uri,
    }
    if cc:
        node["country_code"] = cc
    return node


def parse_vps_node_cli(spec: str) -> dict:
    spec = spec.strip()
    if spec.startswith("{"):
        return normalize_vps_node(json.loads(spec))
    parts = [p.strip() for p in spec.split("|")]
    if len(parts) == 3:
        name, cc, uri = parts
        return normalize_vps_node({"name": name, "country_code": cc, "uri": uri})
    if len(parts) == 4:
        name, cc, provider, uri = parts
        return normalize_vps_node({"name": name, "country_code": cc, "provider": provider, "uri": uri})
    raise ValueError("Format --vps-node: 'Nazwa|CC|vless://...' lub 'Nazwa|CC|Dostawca|vless://...' albo JSON.")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Buduje zaszyfrowany plik .pconf (v2) z losowym kodem Crockford Base32."
    )
    parser.add_argument(
        "--code-length",
        type=int,
        default=MIN_CODE_LENGTH,
        help=f"Długość losowanego kodu Crockford Base32 (min. {MIN_CODE_LENGTH})",
    )
    parser.add_argument("--name", default="Pakiet Startowy", help="Nazwa pakietu wyświetlana po imporcie")
    parser.add_argument(
        "--bundle-id",
        default="",
        help="Stały identyfikator pakietu (do podania przy odświeżaniu; domyślnie losowany 32-znakowy hex)",
    )
    parser.add_argument("--vps", default="", help="Link vless://... (opcjonalnie)")
    parser.add_argument(
        "--vps-nodes-file",
        default="",
        help="Ścieżka do pliku JSON z tablicą węzłów Server-Side Chaining (vps_nodes)",
    )
    parser.add_argument(
        "--vps-node",
        action="append",
        default=[],
        help="Pojedynczy węzeł kraju: 'Nazwa|CC|vless://...' lub 'Nazwa|CC|Dostawca|vless://...' (można powtarzać)",
    )
    parser.add_argument(
        "--mode",
        default="chaining",
        choices=["standard", "amnezia_wg", "vless_reality", "chaining"],
        help="Domyślny tryb maskowania po imporcie",
    )
    parser.add_argument("--doh", default="cloudflare", help="Domyślny DoH (cloudflare / quad9 / mullvad)")
    parser.add_argument("--mtu", type=int, default=None, help="Opcjonalne domyślne MTU pakietu (1200..1500; zapisywane tylko po jawnym podaniu)")
    parser.add_argument("--conf", nargs="*", default=[], help="Ścieżki do plików .conf WireGuard (Proton)")
    parser.add_argument("--out-dir", default=".", help="Katalog wyjściowy na plik <slot>.pconf")
    args = parser.parse_args(argv)

    if args.code_length < MIN_CODE_LENGTH:
        print(f"[BŁĄD] --code-length musi wynosić co najmniej {MIN_CODE_LENGTH}.", file=sys.stderr)
        return 1

    code = generate_access_code(args.code_length)

    profiles = []
    for raw_path in args.conf:
        path = Path(raw_path)
        if not path.is_file():
            print(f"[BŁĄD] Nie znaleziono pliku: {path}", file=sys.stderr)
            return 1
        conf_text = path.read_text(encoding="utf-8").strip()
        profiles.append({"name": path.stem, "conf": conf_text})

    vps_nodes = []
    if args.vps_nodes_file:
        nodes_path = Path(args.vps_nodes_file)
        if not nodes_path.is_file():
            print(f"[BŁĄD] Nie znaleziono pliku --vps-nodes-file: {nodes_path}", file=sys.stderr)
            return 1
        try:
            loaded = json.loads(nodes_path.read_text(encoding="utf-8"))
            if not isinstance(loaded, list):
                raise ValueError("Plik --vps-nodes-file musi zawierać tablicę JSON.")
            for item in loaded:
                vps_nodes.append(normalize_vps_node(item))
        except Exception as exc:
            print(f"[BŁĄD] Nieprawidłowy --vps-nodes-file: {exc}", file=sys.stderr)
            return 1

    for raw_node in args.vps_node:
        try:
            vps_nodes.append(parse_vps_node_cli(raw_node))
        except Exception as exc:
            print(f"[BŁĄD] Nieprawidłowy --vps-node: {exc}", file=sys.stderr)
            return 1

    vps_uri = args.vps.strip()
    if not vps_uri and not profiles and not vps_nodes:
        print("[BŁĄD] Podaj co najmniej jeden --conf, --vps lub --vps-node/--vps-nodes-file.", file=sys.stderr)
        return 1

    if args.mtu is not None and not (1200 <= args.mtu <= 1500):
        print("[BŁĄD] --mtu musi być z zakresu 1200..1500.", file=sys.stderr)
        return 1

    bundle_id = args.bundle_id.strip() or secrets.token_hex(16)

    payload = {
        "paranoid_bundle": 1,
        "bundle_id": bundle_id,
        "name": args.name,
        "default_mode": args.mode,
        "default_doh": args.doh,
        "profiles": profiles,
    }
    if args.mtu is not None:
        payload["default_mtu"] = args.mtu
    if vps_uri:
        payload["vps_uri"] = vps_uri
    if vps_nodes:
        payload["vps_nodes"] = vps_nodes

    plain_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    encrypted = encrypt_envelope(plain_json, code)

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    filename = slot_filename(code)
    out_file = out_dir / filename
    out_file.write_text(encrypted, encoding="utf-8")

    print(json.dumps({
        "version": ENVELOPE_VERSION,
        "bundle_id": bundle_id,
        "file": str(out_file.resolve()),
        "slot": filename,
        "code": code,
        "profiles_count": len(profiles),
        "vps_nodes_count": len(vps_nodes),
        "has_vps": bool(vps_uri or vps_nodes),
    }))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
