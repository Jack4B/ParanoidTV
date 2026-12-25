#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# ParanoidTV / ParanoidVPN — Mysterium Residential Exit Manager (sing-box 1.14+)
# ==============================================================================
# Polecenia:
#   sudo bash scripts/oracle_mysterium_setup.sh keygen
#   sudo bash scripts/oracle_mysterium_setup.sh set <plik.conf> --country <ISO> [--test-port 10899] [--no-restart]
#   sudo bash scripts/oracle_mysterium_setup.sh status
#   sudo bash scripts/oracle_mysterium_setup.sh off [--no-restart]
#
# Zasady bezpieczeństwa:
# - Klucz prywatny nigdy nie jest przekazywany w argumentach poleceń ani wypisywany.
# - Kopia zapasowa /etc/sing-box/config.json tworzona z umask 077 (chmod 600) przed każdą zmianą.
# - Walidacja sing-box check -C /etc/sing-box oraz automatyczny rollback przy błędzie walidacji lub startu.
# - Brak modyfikacji istniejących użytkowników, UUID, kluczy Reality ani krajów Proton.
# ==============================================================================

umask 077

SINGBOX_DIR="${SINGBOX_DIR:-/etc/sing-box}"
SINGBOX_CFG="${SINGBOX_CFG:-${SINGBOX_DIR}/config.json}"
STATE_DIR="${STATE_DIR:-/var/lib/paranoid-manager}"
BACKUP_DIR="${BACKUP_DIR:-${STATE_DIR}/backups}"
STATE_FILE="${STATE_FILE:-${STATE_DIR}/mysterium-state.json}"
HEALTH_FILE="${HEALTH_FILE:-${STATE_DIR}/mysterium-health.json}"
DEFAULT_KEY_FILE="${DEFAULT_KEY_FILE:-/root/mysterium.key}"
CHECK_SCRIPT="${CHECK_SCRIPT:-/usr/local/bin/paranoid-mysterium-check.sh}"
CHECK_SERVICE="${CHECK_SERVICE:-/etc/systemd/system/paranoid-mysterium-check.service}"
CHECK_TIMER="${CHECK_TIMER:-/etc/systemd/system/paranoid-mysterium-check.timer}"
MANAGE_SYSTEMD="${MANAGE_SYSTEMD:-1}"
SYSTEMCTL_BIN="${SYSTEMCTL_BIN:-systemctl}"
DEFAULT_TEST_PORT=10899
MAX_SCRIPT_BACKUPS=10

usage() {
    cat <<'EOF'
Użycie:
  oracle_mysterium_setup.sh keygen
  oracle_mysterium_setup.sh set <plik.conf> --country <ISO> [--test-port 10899] [--key-file /root/mysterium.key] [--no-restart]
  oracle_mysterium_setup.sh status
  oracle_mysterium_setup.sh off [--no-restart]
EOF
}

require_root() {
    if [ "${EUID:-$(id -u)}" -ne 0 ]; then
        echo "[BŁĄD] Uruchom skrypt jako root (sudo)." >&2
        exit 1
    fi
}

cmd_keygen() {
    require_root
    local key_file="${1:-$DEFAULT_KEY_FILE}"
    python3 - "$key_file" <<'PYEOF'
import base64, os, stat, subprocess, sys
from pathlib import Path

os.umask(0o077)
key_path = Path(sys.argv[1])

if key_path.exists():
    print(f"[STOP] Plik {key_path} już istnieje — nie nadpisuję bez Twojej zgody.", file=sys.stderr)
    try:
        from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey
        from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat
        priv_bytes = base64.b64decode(key_path.read_text(encoding="utf-8").strip())
        pub_bytes = X25519PrivateKey.from_private_bytes(priv_bytes).public_key().public_bytes(
            Encoding.Raw, PublicFormat.Raw
        )
        print(f"Istniejący klucz publiczny: {base64.b64encode(pub_bytes).decode('ascii')}")
    except Exception:
        pass
    sys.exit(2)

out = subprocess.check_output(["sing-box", "generate", "wg-keypair"], text=True)
priv = None
pub = None
for line in out.splitlines():
    if ":" in line:
        k, v = line.split(":", 1)
        kl = k.strip().lower()
        if "private" in kl:
            priv = v.strip()
        elif "public" in kl:
            pub = v.strip()

if not priv or not pub:
    print("[BŁĄD] Nieoczekiwany format wyjścia 'sing-box generate wg-keypair'.", file=sys.stderr)
    sys.exit(1)

key_path.parent.mkdir(parents=True, exist_ok=True)
fd = os.open(str(key_path), os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
try:
    os.fchown(fd, 0, 0)
    os.fchmod(fd, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as fh:
        fh.write(priv + "\n")
finally:
    pass

st = key_path.stat()
print(f"[OK] Klucz prywatny zapisany w {key_path} (mode={stat.S_IMODE(st.st_mode):o}, root:root)")
print(f"PUBLIC_KEY={pub}")
PYEOF
}

install_health_monitor() {
    local test_port="$1"
    if [ "$MANAGE_SYSTEMD" != "1" ]; then
        return 0
    fi
    mkdir -p "$STATE_DIR"

    cat <<'CHECK_EOF' > "$CHECK_SCRIPT"
#!/usr/bin/env bash
set -euo pipefail
umask 077

STATE_FILE="/var/lib/paranoid-manager/mysterium-state.json"
HEALTH_FILE="/var/lib/paranoid-manager/mysterium-health.json"
TEST_PORT="${MYSTERIUM_TEST_PORT:-10899}"

if [ -f "$STATE_FILE" ]; then
    PARSED_PORT="$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(int(d.get("test_port") or 10899))' "$STATE_FILE" 2>/dev/null || echo 10899)"
    TEST_PORT="$PARSED_PORT"
fi

NOW_EPOCH="$(date -u +%s)"
NOW_ISO="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
PREV_LAST_OK_EPOCH=0
PREV_LAST_OK_ISO=""
PREV_LAST_OK_IP=""
if [ -f "$HEALTH_FILE" ]; then
    PREV_LAST_OK_EPOCH="$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(int(d.get("last_ok_epoch") or 0))' "$HEALTH_FILE" 2>/dev/null || echo 0)"
    PREV_LAST_OK_ISO="$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(str(d.get("last_ok_at") or ""))' "$HEALTH_FILE" 2>/dev/null || echo "")"
    PREV_LAST_OK_IP="$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(str(d.get("last_ok_ip") or ""))' "$HEALTH_FILE" 2>/dev/null || echo "")"
fi

TRACE_OUT="$(curl -4 -fsS --max-time 12 --socks5-hostname "127.0.0.1:${TEST_PORT}" https://1.1.1.1/cdn-cgi/trace 2>/dev/null || true)"
EXIT_IP="$(printf '%s\n' "$TRACE_OUT" | awk -F= '/^ip=/{print $2; exit}' | tr -d '[:space:]')"
EXIT_LOC="$(printf '%s\n' "$TRACE_OUT" | awk -F= '/^loc=/{print $2; exit}' | tr -d '[:space:]')"

if [ -n "$EXIT_IP" ]; then
    STATUS="ok"
    LAST_OK_EPOCH="$NOW_EPOCH"
    LAST_OK_ISO="$NOW_ISO"
    LAST_OK_IP="$EXIT_IP"
else
    STATUS="fail"
    LAST_OK_EPOCH="$PREV_LAST_OK_EPOCH"
    LAST_OK_ISO="$PREV_LAST_OK_ISO"
    LAST_OK_IP="$PREV_LAST_OK_IP"
fi

python3 - "$HEALTH_FILE" "$STATUS" "$NOW_EPOCH" "$NOW_ISO" "$EXIT_IP" "$EXIT_LOC" "$LAST_OK_EPOCH" "$LAST_OK_ISO" "$LAST_OK_IP" <<'PYEOF'
import json, os, sys
from pathlib import Path

os.umask(0o077)
out = Path(sys.argv[1])
payload = {
    "status": sys.argv[2],
    "checked_epoch": int(sys.argv[3]),
    "checked_at": sys.argv[4],
    "exit_ip": sys.argv[5] or None,
    "exit_loc": sys.argv[6] or None,
    "last_ok_epoch": int(sys.argv[7]),
    "last_ok_at": sys.argv[8] or None,
    "last_ok_ip": sys.argv[9] or None,
}
tmp = out.with_suffix(".tmp")
tmp.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
os.chmod(tmp, 0o600)
os.replace(tmp, out)
PYEOF
CHECK_EOF
    chmod 0750 "$CHECK_SCRIPT"

    cat <<EOF > "$CHECK_SERVICE"
[Unit]
Description=ParanoidTV Mysterium Residential Health Check (no restart)
After=sing-box.service

[Service]
Type=oneshot
Environment=MYSTERIUM_TEST_PORT=${test_port}
ExecStart=${CHECK_SCRIPT}
EOF
    chmod 0644 "$CHECK_SERVICE"

    cat <<'EOF' > "$CHECK_TIMER"
[Unit]
Description=Run ParanoidTV Mysterium Residential Health Check every 5 minutes

[Timer]
OnBootSec=1min
OnUnitActiveSec=5min
Unit=paranoid-mysterium-check.service

[Install]
WantedBy=timers.target
EOF
    chmod 0644 "$CHECK_TIMER"

    "$SYSTEMCTL_BIN" daemon-reload
    "$SYSTEMCTL_BIN" enable --now paranoid-mysterium-check.timer >/dev/null
}

remove_health_monitor() {
    if [ "$MANAGE_SYSTEMD" != "1" ]; then
        return 0
    fi
    "$SYSTEMCTL_BIN" disable --now paranoid-mysterium-check.timer >/dev/null 2>&1 || true
    rm -f "$CHECK_TIMER" "$CHECK_SERVICE" "$CHECK_SCRIPT" "$HEALTH_FILE"
    "$SYSTEMCTL_BIN" daemon-reload >/dev/null 2>&1 || true
}

warn_if_hosting_exit() {
    local expected_country="$1"
    python3 - "$HEALTH_FILE" "$expected_country" <<'PYEOF' || true
import json, sys, urllib.request
from pathlib import Path

health_path = Path(sys.argv[1])
expected_cc = sys.argv[2].strip().upper()
if not health_path.is_file():
    sys.exit(0)
try:
    health = json.loads(health_path.read_text(encoding="utf-8"))
except Exception:
    sys.exit(0)
ip = (health.get("exit_ip") or "").strip()
if not ip:
    print("[UWAGA] Nie udało się odczytać wyjściowego IP po starcie — sprawdź połączenie Mysterium (status).", file=sys.stderr)
    sys.exit(0)

try:
    url = f"http://ip-api.com/json/{ip}?fields=status,countryCode,isp,org,as,asname,hosting,proxy,mobile,query"
    with urllib.request.urlopen(url, timeout=5) as resp:
        info = json.loads(resp.read().decode("utf-8"))
except Exception:
    sys.exit(0)

if info.get("status") != "success":
    sys.exit(0)

is_hosting = bool(info.get("hosting"))
is_proxy = bool(info.get("proxy"))
cc = str(info.get("countryCode") or "").upper()
asn = str(info.get("as") or "")
isp = str(info.get("isp") or "")
org = str(info.get("org") or "")
asname = str(info.get("asname") or "")
haystack = f"{asn} {isp} {org} {asname}".lower()
hosting_keywords = ("hosting", "datacenter", "data center", "cloud", "vps", "server", "hetzner", "ovh", "digitalocean", "m247", "rent ")
keyword_hit = any(kw in haystack for kw in hosting_keywords)

if is_hosting or is_proxy or keyword_hit:
    print(
        f"[UWAGA] Wyjściowe IP {ip} ({asn or isp}) należy do sieci hostingowej/proxy "
        f"(hosting={is_hosting}, proxy={is_proxy}) — to NIE jest łącze domowe (residential). "
        f"Konfiguracja pozostaje aktywna (tylko ostrzeżenie).",
        file=sys.stderr,
    )
if cc and expected_cc and cc != expected_cc:
    print(
        f"[UWAGA] Kraj wyjściowego IP ({cc}) różni się od --country ({expected_cc}).",
        file=sys.stderr,
    )
PYEOF
}

prune_script_backups() {
    python3 - "$BACKUP_DIR" "$MAX_SCRIPT_BACKUPS" <<'PYEOF'
import sys
from pathlib import Path

bdir = Path(sys.argv[1])
keep = int(sys.argv[2])
if not bdir.is_dir():
    sys.exit(0)

for pattern in ("oracle-mysterium-config.*.json", "oracle-mysterium-state.*.json"):
    files = sorted(
        (p for p in bdir.glob(pattern) if p.is_file() and not p.is_symlink()),
        key=lambda p: (p.stat().st_mtime_ns, p.name),
        reverse=True,
    )
    for stale in files[keep:]:
        try:
            stale.unlink()
        except OSError:
            pass
PYEOF
}

backup_singbox_config() {
    mkdir -p "$BACKUP_DIR"
    chmod 700 "$BACKUP_DIR"
    local ts
    ts="$(date -u +%Y%m%d-%H%M%S)"
    local backup_path
    backup_path="$(mktemp "${BACKUP_DIR}/oracle-mysterium-config.${ts}.XXXXXX.json")"
    cp -p "$SINGBOX_CFG" "$backup_path"
    touch "$backup_path"
    chmod 600 "$backup_path"
    chown root:root "$backup_path"
    prune_script_backups
    echo "$backup_path"
}

backup_state_file() {
    if [ ! -f "$STATE_FILE" ]; then
        echo ""
        return 0
    fi
    mkdir -p "$BACKUP_DIR"
    chmod 700 "$BACKUP_DIR"
    local ts
    ts="$(date -u +%Y%m%d-%H%M%S)"
    local backup_path
    backup_path="$(mktemp "${BACKUP_DIR}/oracle-mysterium-state.${ts}.XXXXXX.json")"
    cp -p "$STATE_FILE" "$backup_path"
    touch "$backup_path"
    chmod 600 "$backup_path"
    chown root:root "$backup_path"
    prune_script_backups
    echo "$backup_path"
}

restore_backups() {
    local cfg_backup="$1"
    local cfg_uid="$2"
    local cfg_gid="$3"
    local cfg_mode="$4"
    local state_backup="$5"
    local state_existed="$6"
    local state_uid="${7:-0}"
    local state_gid="${8:-0}"
    local state_mode="${9:-600}"

    if [ -n "$cfg_backup" ] && [ -f "$cfg_backup" ]; then
        local tmp_restore
        tmp_restore="$(mktemp "${SINGBOX_DIR}/.config-restore.XXXXXX")"
        cp -p "$cfg_backup" "$tmp_restore"
        chown "${cfg_uid}:${cfg_gid}" "$tmp_restore"
        chmod "${cfg_mode}" "$tmp_restore"
        mv -f "$tmp_restore" "$SINGBOX_CFG"
        echo "[ROLLBACK] Przywrócono poprzednią konfigurację z ${cfg_backup} (${cfg_uid}:${cfg_gid}, mode=${cfg_mode})." >&2
    fi

    if [ "$state_existed" -eq 1 ] && [ -n "$state_backup" ] && [ -f "$state_backup" ]; then
        mkdir -p "$(dirname "$STATE_FILE")"
        local tmp_st
        tmp_st="$(mktemp "$(dirname "$STATE_FILE")/.state-restore.XXXXXX")"
        cp -p "$state_backup" "$tmp_st"
        chown "${state_uid}:${state_gid}" "$tmp_st"
        chmod "${state_mode}" "$tmp_st"
        mv -f "$tmp_st" "$STATE_FILE"
        echo "[ROLLBACK] Przywrócono poprzedni plik stanu z ${state_backup}." >&2
    elif [ "$state_existed" -eq 0 ] && [ -f "$STATE_FILE" ]; then
        rm -f "$STATE_FILE"
        echo "[ROLLBACK] Usunięto nowo utworzony plik stanu ${STATE_FILE}." >&2
    fi
}

restart_with_rollback() {
    local cfg_backup="$1"
    local cfg_uid="$2"
    local cfg_gid="$3"
    local cfg_mode="$4"
    local state_backup="$5"
    local state_existed="$6"
    local state_uid="${7:-0}"
    local state_gid="${8:-0}"
    local state_mode="${9:-600}"

    if ! "$SYSTEMCTL_BIN" restart sing-box; then
        echo "[BŁĄD] systemctl restart sing-box nie powiódł się — przywracam kopię zapasową." >&2
        restore_backups "$cfg_backup" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        "$SYSTEMCTL_BIN" restart sing-box || true
        exit 1
    fi
    sleep 1
    if ! "$SYSTEMCTL_BIN" is-active --quiet sing-box; then
        echo "[BŁĄD] Usługa sing-box nie jest aktywna po restarcie — przywracam kopię zapasową." >&2
        restore_backups "$cfg_backup" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        "$SYSTEMCTL_BIN" restart sing-box || true
        exit 1
    fi
}

cmd_set() {
    require_root
    local conf_file=""
    local country=""
    local test_port="$DEFAULT_TEST_PORT"
    local key_file="$DEFAULT_KEY_FILE"
    local no_restart=0

    while [ "$#" -gt 0 ]; do
        case "$1" in
            --country)
                if [ "$#" -lt 2 ] || [ -z "${2:-}" ] || [[ "${2:-}" == -* ]]; then
                    echo "[BŁĄD] Opcja --country wymaga wartości: 2-literowego kodu kraju ISO (np. --country PL)." >&2
                    exit 1
                fi
                country="$2"
                shift 2
                ;;
            --test-port)
                if [ "$#" -lt 2 ] || [ -z "${2:-}" ] || [[ "${2:-}" == -* ]]; then
                    echo "[BŁĄD] Opcja --test-port wymaga numeru portu (1024-65535)." >&2
                    exit 1
                fi
                test_port="$2"
                shift 2
                ;;
            --key-file)
                if [ "$#" -lt 2 ] || [ -z "${2:-}" ] || [[ "${2:-}" == -* ]]; then
                    echo "[BŁĄD] Opcja --key-file wymaga ścieżki do pliku klucza." >&2
                    exit 1
                fi
                key_file="$2"
                shift 2
                ;;
            --no-restart)
                no_restart=1
                shift
                ;;
            -h|--help)
                usage
                exit 0
                ;;
            -*)
                echo "[BŁĄD] Nieznana opcja: $1" >&2
                exit 1
                ;;
            *)
                if [ -z "$conf_file" ]; then
                    conf_file="$1"
                    shift
                else
                    echo "[BŁĄD] Nadmiarowy argument: $1" >&2
                    exit 1
                fi
                ;;
        esac
    done

    if [ -z "$conf_file" ] || [ ! -f "$conf_file" ]; then
        echo "[BŁĄD] Podaj istniejący plik konfiguracyjny WireGuard (.conf)." >&2
        exit 1
    fi
    if [ -z "$country" ] || ! [[ "$country" =~ ^[A-Za-z]{2}$ ]]; then
        echo "[BŁĄD] Wymagana flaga --country <2-literowy kod ISO, np. PL lub DE>." >&2
        exit 1
    fi
    if ! [[ "$test_port" =~ ^[0-9]+$ ]] || [ "$test_port" -lt 1024 ] || [ "$test_port" -gt 65535 ]; then
        echo "[BŁĄD] Nieprawidłowy port testowy: ${test_port}" >&2
        exit 1
    fi
    if [ ! -f "$SINGBOX_CFG" ]; then
        echo "[BŁĄD] Nie znaleziono ${SINGBOX_CFG}." >&2
        exit 1
    fi

    local cfg_uid cfg_gid cfg_mode
    cfg_uid="$(stat -c '%u' "$SINGBOX_CFG")"
    cfg_gid="$(stat -c '%g' "$SINGBOX_CFG")"
    cfg_mode="$(stat -c '%a' "$SINGBOX_CFG")"

    local state_existed=0 state_uid=0 state_gid=0 state_mode=600 state_backup=""
    if [ -f "$STATE_FILE" ]; then
        state_existed=1
        state_uid="$(stat -c '%u' "$STATE_FILE")"
        state_gid="$(stat -c '%g' "$STATE_FILE")"
        state_mode="$(stat -c '%a' "$STATE_FILE")"
        state_backup="$(backup_state_file)"
    fi

    local backup_path
    backup_path="$(backup_singbox_config)"

    if ! python3 - "$conf_file" "$key_file" "$country" "$test_port" "$SINGBOX_CFG" "$STATE_FILE" <<'PYEOF'
import base64, ipaddress, json, os, re, sys, uuid
from datetime import datetime, timezone
from pathlib import Path

os.umask(0o077)

conf_path = Path(sys.argv[1])
key_path = Path(sys.argv[2])
country = sys.argv[3].strip().upper()
test_port = int(sys.argv[4])
cfg_path = Path(sys.argv[5])
state_path = Path(sys.argv[6])

COUNTRY_NAMES = {
    "PL": "Polska", "DE": "Niemcy", "NL": "Holandia", "BE": "Belgia",
    "CZ": "Czechy", "LU": "Luksemburg", "CY": "Cypr", "AD": "Andora",
    "CH": "Szwajcaria", "SE": "Szwecja", "NO": "Norwegia", "DK": "Dania",
    "FI": "Finlandia", "FR": "Francja", "GB": "Wielka Brytania", "UK": "Wielka Brytania",
    "IE": "Irlandia", "AT": "Austria", "IT": "Włochy", "ES": "Hiszpania",
    "PT": "Portugalia", "RO": "Rumunia", "BG": "Bułgaria", "HU": "Węgry",
    "SK": "Słowacja", "HR": "Chorwacja", "SI": "Słowenia", "GR": "Grecja",
    "LT": "Litwa", "LV": "Łotwa", "EE": "Estonia", "IS": "Islandia",
    "US": "USA", "CA": "Kanada", "JP": "Japonia", "SG": "Singapur", "AU": "Australia",
}

def parse_wg_conf(path: Path) -> dict:
    section = ""
    iface: dict[str, list[str]] = {}
    peer: dict[str, list[str]] = {}
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.split("#", 1)[0].split(";", 1)[0].strip()
        if not line:
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip().lower()
            continue
        if "=" not in line:
            continue
        k, v = [x.strip() for x in line.split("=", 1)]
        kl = k.lower()
        target = iface if section == "interface" else (peer if section == "peer" else None)
        if target is not None:
            target.setdefault(kl, []).append(v)

    conf_priv_raw = (iface.get("privatekey") or [""])[0].strip()
    placeholder_keys = {
        "",
        "__PRIVATE_KEY__",
        "<PRIVATE_KEY>",
        "<YOUR_PRIVATE_KEY>",
        "YOUR_PRIVATE_KEY",
        "REPLACE_ME",
    }
    conf_priv = "" if conf_priv_raw.upper() in placeholder_keys else conf_priv_raw
    file_priv = key_path.read_text(encoding="utf-8").strip() if key_path.is_file() else ""

    if conf_priv and file_priv and conf_priv != file_priv:
        raise ValueError(
            f"Konflikt klucza prywatnego: PrivateKey w {conf_path} różni się od {key_path} — zatrzymuję bez zmian."
        )
    def validate_wg_key_b64(val: str, label: str) -> str:
        try:
            raw = base64.b64decode(val.encode("ascii"), validate=True)
        except Exception:
            raise ValueError(f"Nieprawidłowy {label}: oczekiwano poprawnego base64 (32 bajty WireGuard).")
        if len(raw) != 32 or not any(b != 0 for b in raw):
            raise ValueError(f"Nieprawidłowy {label}: klucz WireGuard musi mieć dokładnie 32 niezerowe bajty (base64).")
        return val

    private_key = conf_priv or file_priv
    if not private_key:
        raise ValueError(
            f"Brak klucza prywatnego zarówno w {conf_path} (PrivateKey), jak i w {key_path}."
        )
    private_key = validate_wg_key_b64(private_key, "PrivateKey")

    public_key = (peer.get("publickey") or [""])[0].strip()
    if not public_key:
        raise ValueError(f"Brak PublicKey w sekcji [Peer] pliku {conf_path}.")
    public_key = validate_wg_key_b64(public_key, "PublicKey")

    endpoint_raw = (peer.get("endpoint") or [""])[0].strip()
    if not endpoint_raw:
        raise ValueError(f"Brak Endpoint w sekcji [Peer] pliku {conf_path}.")

    if endpoint_raw.startswith("["):
        m = re.match(r"^\[([^\]]+)\]:(\d+)$", endpoint_raw)
        if not m:
            raise ValueError(f"Nieprawidłowy format Endpoint IPv6 w {conf_path}.")
        ep_host, ep_port = m.group(1).strip(), int(m.group(2))
    else:
        if ":" not in endpoint_raw:
            raise ValueError(f"Brak portu w Endpoint w {conf_path}.")
        ep_host, port_s = endpoint_raw.rsplit(":", 1)
        ep_host = ep_host.strip()
        if not port_s.isdigit():
            raise ValueError(f"Nieprawidłowy port w Endpoint w {conf_path}.")
        ep_port = int(port_s)
    if not ep_host or not (1 <= ep_port <= 65535):
        raise ValueError(f"Nieprawidłowy host lub port Endpoint w {conf_path}.")

    raw_addrs: list[str] = []
    for entry in iface.get("address") or []:
        for tok in entry.split(","):
            t = tok.strip()
            if t:
                raw_addrs.append(t)

    addresses: list[str] = []
    for tok in raw_addrs:
        low = tok.lower()
        if low.startswith("fe80:"):
            continue
        if "/" in tok:
            ip_part, prefix = tok.split("/", 1)
            ip_obj = ipaddress.ip_address(ip_part.strip())
            if ip_obj.version == 6:
                continue
            addresses.append(f"{ip_obj}/{int(prefix.strip())}")
        else:
            ip_obj = ipaddress.ip_address(tok)
            if ip_obj.version == 6:
                continue
            addresses.append(f"{ip_obj}/32")

    if not addresses:
        raise ValueError(f"Brak poprawnego adresu IPv4 w polu Address pliku {conf_path}.")

    mtu = 1280
    mtu_vals = iface.get("mtu") or []
    if mtu_vals and mtu_vals[0].strip():
        try:
            parsed_mtu = int(mtu_vals[0].strip())
            if 576 <= parsed_mtu <= 1500:
                mtu = parsed_mtu
        except ValueError:
            raise ValueError(f"Nieprawidłowa wartość MTU w {conf_path}.")

    return {
        "private_key": private_key,
        "public_key": public_key,
        "endpoint_host": ep_host,
        "endpoint_port": ep_port,
        "addresses": addresses,
        "mtu": mtu,
    }

wg = parse_wg_conf(conf_path)
cfg = json.loads(cfg_path.read_text(encoding="utf-8"))

# 1. Zachowaj istniejący UUID użytkownika "residential" (przy zmianie kraju lub ponownym set)
state_prev = {}
if state_path.is_file():
    try:
        state_prev = json.loads(state_path.read_text(encoding="utf-8"))
    except Exception:
        state_prev = {}

vless_in = None
for ib in cfg.get("inbounds") or []:
    if ib.get("type") == "vless":
        vless_in = ib
        break
if vless_in is None:
    raise RuntimeError("Nie znaleziono wejścia VLESS w /etc/sing-box/config.json.")

users = vless_in.setdefault("users", [])
existing_flow = next((u.get("flow") for u in users if u.get("flow")), "xtls-rprx-vision")
res_user = next((u for u in users if u.get("name") == "residential"), None)
res_uuid = (res_user or {}).get("uuid") or state_prev.get("uuid") or str(uuid.uuid4())

if res_user is not None:
    res_user["uuid"] = res_uuid
    res_user["flow"] = existing_flow
else:
    users.append({
        "name": "residential",
        "uuid": res_uuid,
        "flow": existing_flow,
    })

# 2. Wejście testowe "mixed" wyłącznie na 127.0.0.1
inbounds = [ib for ib in (cfg.get("inbounds") or []) if ib.get("tag") != "mixed-mysterium-test"]
inbounds.append({
    "type": "mixed",
    "tag": "mixed-mysterium-test",
    "listen": "127.0.0.1",
    "listen_port": test_port,
})
cfg["inbounds"] = inbounds

# 3. Endpoint WireGuard "mysterium-res" (składnia sing-box 1.14, system: false)
endpoints = [ep for ep in (cfg.get("endpoints") or []) if ep.get("tag") != "mysterium-res"]
endpoints.append({
    "type": "wireguard",
    "tag": "mysterium-res",
    "system": False,
    "mtu": wg["mtu"],
    "address": wg["addresses"],
    "private_key": wg["private_key"],
    "peers": [
        {
            "address": wg["endpoint_host"],
            "port": wg["endpoint_port"],
            "public_key": wg["public_key"],
            "allowed_ips": ["0.0.0.0/0"],
            "persistent_keepalive_interval": 25,
        }
    ],
})
cfg["endpoints"] = endpoints

# 4. DNS: serwer z detour "mysterium-res" + reguły DNS dla "residential" i "mixed-mysterium-test"
dns = cfg.setdefault("dns", {})
dns.setdefault("strategy", "ipv4_only")
dns_servers = [s for s in (dns.get("servers") or []) if s.get("tag") != "dns-mysterium"]
if not any(s.get("tag") == "dns-cf" for s in dns_servers):
    dns_servers.insert(0, {
        "type": "https",
        "tag": "dns-cf",
        "server": "1.1.1.1",
        "tls": {"enabled": True, "server_name": "cloudflare-dns.com"},
    })
dns_servers.append({
    "type": "https",
    "tag": "dns-mysterium",
    "server": "1.1.1.1",
    "detour": "mysterium-res",
    "tls": {"enabled": True, "server_name": "cloudflare-dns.com"},
})
dns["servers"] = dns_servers

def is_mysterium_dns_rule(rule: dict) -> bool:
    if rule.get("server") == "dns-mysterium":
        return True
    if rule.get("auth_user") == ["residential"]:
        return True
    if rule.get("inbound") == ["mixed-mysterium-test"]:
        return True
    return False

other_dns_rules = [r for r in (dns.get("rules") or []) if not is_mysterium_dns_rule(r)]
dns["rules"] = [
    {"auth_user": ["residential"], "action": "route", "server": "dns-mysterium"},
    {"inbound": ["mixed-mysterium-test"], "action": "route", "server": "dns-mysterium"},
] + other_dns_rules

# 5. Reguły route.rules na samym początku w dokładnej kolejności:
#    ip_version 6 -> reject, ip_is_private -> reject, route -> mysterium-res
route = cfg.setdefault("route", {})
route.setdefault("final", "direct")
route.setdefault("default_domain_resolver", "dns-cf")

def is_mysterium_route_rule(rule: dict) -> bool:
    if rule.get("outbound") == "mysterium-res":
        return True
    if rule.get("auth_user") == ["residential"]:
        return True
    if rule.get("inbound") == ["mixed-mysterium-test"]:
        return True
    return False

vless_tag = str(vless_in.get("tag") or "vless-reality-in")

def is_vless_private_guard(rule: dict) -> bool:
    if rule.get("inbound") != [vless_tag]:
        return False
    if rule.get("action") == "resolve" and rule.get("strategy") == "ipv4_only":
        return True
    if rule.get("ip_is_private") is True and rule.get("action") == "reject":
        return True
    return False

def is_direct_route_rule(rule: dict) -> bool:
    return rule.get("outbound") == "direct" and rule.get("action", "route") == "route"

other_route_rules = [
    r for r in (route.get("rules") or [])
    if not is_mysterium_route_rule(r) and not is_vless_private_guard(r)
]
non_direct_rules = [r for r in other_route_rules if not is_direct_route_rule(r)]
direct_rules = [r for r in other_route_rules if is_direct_route_rule(r)]
vless_private_guard_rules = [
    {"inbound": [vless_tag], "action": "resolve", "strategy": "ipv4_only"},
    {"inbound": [vless_tag], "ip_is_private": True, "action": "reject"},
]
mysterium_route_rules = [
    {"auth_user": ["residential"], "ip_version": 6, "action": "reject"},
    {"auth_user": ["residential"], "ip_is_private": True, "action": "reject"},
    {"auth_user": ["residential"], "action": "route", "outbound": "mysterium-res"},
    {"inbound": ["mixed-mysterium-test"], "ip_version": 6, "action": "reject"},
    {"inbound": ["mixed-mysterium-test"], "ip_is_private": True, "action": "reject"},
    {"inbound": ["mixed-mysterium-test"], "action": "route", "outbound": "mysterium-res"},
]
route["rules"] = mysterium_route_rules + non_direct_rules + vless_private_guard_rules + direct_rules

# Zapis atomowy config.json (z zachowaniem uprawnień 640 i właściciela)
st_orig = cfg_path.stat()
tmp_cfg = cfg_path.with_suffix(".json.tmp")
tmp_cfg.write_text(json.dumps(cfg, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
os.chown(tmp_cfg, st_orig.st_uid, st_orig.st_gid)
os.chmod(tmp_cfg, st_orig.st_mode & 0o777)
os.replace(tmp_cfg, cfg_path)

# Zapis metadanych (bez klucza prywatnego!) w /var/lib/paranoid-manager/mysterium-state.json (chmod 600)
state_path.parent.mkdir(parents=True, exist_ok=True)
state_obj = {
    "enabled": True,
    "country_code": country,
    "country_name": COUNTRY_NAMES.get(country, country),
    "uuid": res_uuid,
    "flow": existing_flow,
    "test_port": test_port,
    "endpoint_host": wg["endpoint_host"],
    "endpoint_port": wg["endpoint_port"],
    "mtu": wg["mtu"],
    "updated_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
}
for keep_key in ("owner_bundle_user", "owner_bundle_id"):
    if keep_key in state_prev:
        state_obj[keep_key] = state_prev[keep_key]
tmp_st = state_path.with_suffix(".tmp")
tmp_st.write_text(json.dumps(state_obj, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
os.chmod(tmp_st, 0o600)
os.replace(tmp_st, state_path)

print(
    f"[OK] Zapisano konfigurację Mysterium: kraj={country} ({state_obj['country_name']}), "
    f"mtu={wg['mtu']}, test_port=127.0.0.1:{test_port}"
)
PYEOF
    then
        restore_backups "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        exit 1
    fi

    if ! sing-box check -C "$SINGBOX_DIR"; then
        echo "[BŁĄD] Walidacja 'sing-box check -C ${SINGBOX_DIR}' nie powiodła się." >&2
        restore_backups "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        exit 1
    fi

    if [ "$no_restart" -eq 0 ]; then
        restart_with_rollback "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        install_health_monitor "$test_port"
        # Jednorazowy check po starcie, aby status od razu miał aktualny stan
        sleep 1
        "$CHECK_SCRIPT" || true
        warn_if_hosting_exit "$country"
        echo "[OK] sing-box aktywny z wyjściem Mysterium."
    else
        install_health_monitor "$test_port"
        echo "[OK] Konfiguracja zwalidowana (--no-restart: usługa sing-box nie została zrestartowana)."
    fi
}

cmd_off() {
    require_root
    local no_restart=0
    while [ "$#" -gt 0 ]; do
        case "$1" in
            --no-restart) no_restart=1; shift ;;
            *) echo "[BŁĄD] Nieznana opcja: $1" >&2; exit 1 ;;
        esac
    done

    if [ ! -f "$SINGBOX_CFG" ]; then
        echo "[BŁĄD] Nie znaleziono ${SINGBOX_CFG}." >&2
        exit 1
    fi

    local cfg_uid cfg_gid cfg_mode
    cfg_uid="$(stat -c '%u' "$SINGBOX_CFG")"
    cfg_gid="$(stat -c '%g' "$SINGBOX_CFG")"
    cfg_mode="$(stat -c '%a' "$SINGBOX_CFG")"

    local state_existed=0 state_uid=0 state_gid=0 state_mode=600 state_backup=""
    if [ -f "$STATE_FILE" ]; then
        state_existed=1
        state_uid="$(stat -c '%u' "$STATE_FILE")"
        state_gid="$(stat -c '%g' "$STATE_FILE")"
        state_mode="$(stat -c '%a' "$STATE_FILE")"
        state_backup="$(backup_state_file)"
    fi

    local backup_path
    backup_path="$(backup_singbox_config)"

    if ! python3 - "$SINGBOX_CFG" "$STATE_FILE" <<'PYEOF'
import json, os, sys
from pathlib import Path

os.umask(0o077)
cfg_path = Path(sys.argv[1])
state_path = Path(sys.argv[2])
cfg = json.loads(cfg_path.read_text(encoding="utf-8"))

# 1. Usuń wyłącznie użytkownika "residential" i inbound "mixed-mysterium-test"
new_inbounds = []
for ib in cfg.get("inbounds") or []:
    if ib.get("tag") == "mixed-mysterium-test":
        continue
    if ib.get("type") == "vless" and isinstance(ib.get("users"), list):
        ib["users"] = [u for u in ib["users"] if u.get("name") != "residential"]
    new_inbounds.append(ib)
cfg["inbounds"] = new_inbounds

# 2. Usuń wyłącznie endpoint "mysterium-res"
if isinstance(cfg.get("endpoints"), list):
    cfg["endpoints"] = [ep for ep in cfg["endpoints"] if ep.get("tag") != "mysterium-res"]

# 3. Usuń wyłącznie serwer DNS "dns-mysterium" i reguły DNS Mysterium
dns = cfg.get("dns")
if isinstance(dns, dict):
    if isinstance(dns.get("servers"), list):
        dns["servers"] = [s for s in dns["servers"] if s.get("tag") != "dns-mysterium"]
    if isinstance(dns.get("rules"), list):
        dns["rules"] = [
            r for r in dns["rules"]
            if r.get("server") != "dns-mysterium"
            and r.get("auth_user") != ["residential"]
            and r.get("inbound") != ["mixed-mysterium-test"]
        ]
        if not dns["rules"]:
            dns.pop("rules", None)

# 4. Usuń wyłącznie reguły route.rules należące do Mysterium
route = cfg.get("route")
if isinstance(route, dict) and isinstance(route.get("rules"), list):
    route["rules"] = [
        r for r in route["rules"]
        if r.get("outbound") != "mysterium-res"
        and r.get("auth_user") != ["residential"]
        and r.get("inbound") != ["mixed-mysterium-test"]
    ]

st_orig = cfg_path.stat()
tmp_cfg = cfg_path.with_suffix(".json.tmp")
tmp_cfg.write_text(json.dumps(cfg, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
os.chown(tmp_cfg, st_orig.st_uid, st_orig.st_gid)
os.chmod(tmp_cfg, st_orig.st_mode & 0o777)
os.replace(tmp_cfg, cfg_path)

if state_path.is_file():
    try:
        st_obj = json.loads(state_path.read_text(encoding="utf-8"))
        st_obj["enabled"] = False
        tmp_st = state_path.with_suffix(".tmp")
        tmp_st.write_text(json.dumps(st_obj, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        os.chmod(tmp_st, 0o600)
        os.replace(tmp_st, state_path)
    except Exception:
        pass
print("[OK] Usunięto wyłącznie elementy Mysterium z /etc/sing-box/config.json.")
PYEOF
    then
        restore_backups "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        exit 1
    fi

    if ! sing-box check -C "$SINGBOX_DIR"; then
        echo "[BŁĄD] Walidacja 'sing-box check -C ${SINGBOX_DIR}' nie powiodła się." >&2
        restore_backups "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        exit 1
    fi

    if [ "$no_restart" -eq 0 ]; then
        restart_with_rollback "$backup_path" "$cfg_uid" "$cfg_gid" "$cfg_mode" "$state_backup" "$state_existed" "$state_uid" "$state_gid" "$state_mode"
        # B.5: usuwaj timer dopiero po udanym restarcie sing-box
        remove_health_monitor
        echo "[OK] Wyjście Mysterium wyłączone; pozostałe kraje i użytkownicy działają bez zmian."
    else
        remove_health_monitor
        echo "[OK] Usunięto elementy Mysterium (--no-restart)."
    fi
}

cmd_status() {
    require_root
    python3 - "$SINGBOX_CFG" "$STATE_FILE" "$HEALTH_FILE" <<'PYEOF'
import json, subprocess, sys, time
from pathlib import Path

cfg_path = Path(sys.argv[1])
state_path = Path(sys.argv[2])
health_path = Path(sys.argv[3])

sb_active = subprocess.run(["systemctl", "is-active", "--quiet", "sing-box"]).returncode == 0
tm_active = subprocess.run(["systemctl", "is-active", "--quiet", "paranoid-mysterium-check.timer"]).returncode == 0

configured = False
if cfg_path.is_file():
    cfg = json.loads(cfg_path.read_text(encoding="utf-8"))
    configured = any(ep.get("tag") == "mysterium-res" for ep in (cfg.get("endpoints") or []))

state = json.loads(state_path.read_text(encoding="utf-8")) if state_path.is_file() else {}
health = json.loads(health_path.read_text(encoding="utf-8")) if health_path.is_file() else {}

def fmt_age(epoch: int) -> str:
    if not epoch:
        return "brak udanego testu"
    delta = max(0, int(time.time()) - epoch)
    if delta < 60:
        return f"{delta}s temu"
    if delta < 3600:
        return f"{delta // 60}m {delta % 60}s temu"
    return f"{delta // 3600}h {(delta % 3600) // 60}m temu"

print("=== ParanoidTV Mysterium Residential Status ===")
print(f"Konfiguracja w sing-box: {'AKTYWNA' if configured else 'WYŁĄCZONA'}")
print(f"Usługa sing-box:         {'active' if sb_active else 'inactive'}")
print(f"Timer monitoringu (5m):  {'active' if tm_active else 'inactive'}")
if state:
    print(f"Kraj (--country):        {state.get('country_code', '?')} ({state.get('country_name', '?')})")
    print(f"Port testowy mixed:      127.0.0.1:{state.get('test_port', 10899)}")
    print(f"MTU:                     {state.get('mtu', 1280)}")
if health:
    print(f"Ostatni test:            {health.get('status', 'nieznany')} ({health.get('checked_at', '-')})")
    print(f"IP wyjściowe:            {health.get('exit_ip') or health.get('last_ok_ip') or 'brak'}")
    print(f"Wiek ostatniego OK:      {fmt_age(int(health.get('last_ok_epoch') or 0))}")
else:
    print("Ostatni test:            brak danych (uruchom test lub poczekaj na timer)")
PYEOF
}

ACTION="${1:-}"
[ -n "$ACTION" ] || { usage; exit 1; }
shift

case "$ACTION" in
    keygen) cmd_keygen "$@" ;;
    set)    cmd_set "$@" ;;
    status) cmd_status "$@" ;;
    off)    cmd_off "$@" ;;
    -h|--help) usage ;;
    *) echo "[BŁĄD] Nieznane polecenie: ${ACTION}" >&2; usage; exit 1 ;;
esac
