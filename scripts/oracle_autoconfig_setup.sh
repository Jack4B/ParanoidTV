#!/usr/bin/env bash
# ==============================================================================
# ParanoidTV / ParanoidVPN — Instalator lekkiego serwera Auto-Config (.pconf)
# ==============================================================================
# Serwuje WYŁĄCZNIE zaszyfrowane pakiety AES-256-GCM (<16-hex>.pconf) z katalogu
# /var/lib/paranoid-autoconfig na porcie 8443/TCP.
# - Zero listowania katalogów (GET / zwraca 404)
# - Zero logów na dysk (StandardOutput=null)
# - Zużycie RAM: ~10 MB (Python 3 stdlib, zero zależności)
# ==============================================================================
set -euo pipefail

PORT="${AUTOCONFIG_PORT:-8443}"
DATA_DIR="/var/lib/paranoid-autoconfig"
SERVER_BIN="/usr/local/bin/paranoid-autoconfig-server.py"
SERVICE_FILE="/etc/systemd/system/paranoid-autoconfig.service"
OWNER_USER="${SUDO_USER:-ubuntu}"

if [[ "${EUID}" -ne 0 ]]; then
  echo "[BŁĄD] Uruchom skrypt jako root (sudo bash)."
  exit 1
fi

if ! id -u "${OWNER_USER}" >/dev/null 2>&1; then
  OWNER_USER="root"
fi

echo "================================================================"
echo " ParanoidTV — Serwer Auto-Config (.pconf) na porcie ${PORT}/TCP"
echo "================================================================"

echo "[1/4] Tworzenie katalogu pakietów ${DATA_DIR} (wraz z podkatalogiem status/)..."
mkdir -p "${DATA_DIR}/status"
chown -R "${OWNER_USER}:${OWNER_USER}" "${DATA_DIR}"
chmod 755 "${DATA_DIR}" "${DATA_DIR}/status"

echo "[2/4] Instalacja minimalistycznego serwera HTTP (bez listowania i bez wyjścia poza katalog)..."
cat >"${SERVER_BIN}" <<'PYEOF'
#!/usr/bin/env python3
"""Minimal read-only HTTP server for encrypted ParanoidTV .pconf bundles and /status/<16hex>.json."""
import http.server
import os
import re
import socketserver

DATA_DIR = os.environ.get("AUTOCONFIG_DIR", "/var/lib/paranoid-autoconfig")
PORT = int(os.environ.get("AUTOCONFIG_PORT", "8443"))
VALID_SLOT_RE = re.compile(r"^/([a-f0-9]{16}\.pconf)$")
VALID_STATUS_RE = re.compile(r"^/status/([a-f0-9]{16}\.json)$")


def resolve_safe_path(request_path: str, data_dir: str = DATA_DIR) -> str | None:
    """Resolve ONLY /<16hex>.pconf or /status/<16hex>.json strictly inside data_dir."""
    path = request_path.split("?", 1)[0]
    if ".." in path or "\\" in path or "%" in path or "\x00" in path:
        return None

    slot_match = VALID_SLOT_RE.match(path)
    if slot_match:
        base_dir = data_dir
        filename = slot_match.group(1)
    else:
        status_match = VALID_STATUS_RE.match(path)
        if not status_match:
            return None
        base_dir = os.path.join(data_dir, "status")
        filename = status_match.group(1)

    candidate = os.path.join(base_dir, filename)
    if os.path.islink(candidate):
        return None
    base_real = os.path.realpath(base_dir)
    target_real = os.path.realpath(candidate)
    try:
        if os.path.commonpath([base_real, target_real]) != base_real:
            return None
    except ValueError:
        return None
    if not os.path.isfile(target_real):
        return None
    return target_real


class ThreadedHTTPServer(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


class AutoConfigHandler(http.server.BaseHTTPRequestHandler):
    server_version = "nginx"
    sys_version = ""

    def log_message(self, format, *args):
        # Privacy-first: zero request logs
        return

    def do_GET(self):
        full_path = resolve_safe_path(self.path)
        if not full_path:
            self.send_error(404)
            return

        try:
            with open(full_path, "rb") as fh:
                payload = fh.read(512 * 1024)
        except OSError:
            self.send_error(500)
            return

        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(payload)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(payload)

    def do_HEAD(self):
        full_path = resolve_safe_path(self.path)
        if not full_path:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.end_headers()


if __name__ == "__main__":
    httpd = ThreadedHTTPServer(("0.0.0.0", PORT), AutoConfigHandler)
    httpd.serve_forever()
PYEOF
chmod 755 "${SERVER_BIN}"

echo "[3/4] Konfiguracja usługi systemd (${SERVICE_FILE})..."
cat >"${SERVICE_FILE}" <<EOF
[Unit]
Description=ParanoidTV Encrypted Auto-Config Bundle Server
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=${OWNER_USER}
Group=${OWNER_USER}
Environment=AUTOCONFIG_DIR=${DATA_DIR}
Environment=AUTOCONFIG_PORT=${PORT}
ExecStart=/usr/bin/python3 ${SERVER_BIN}
Restart=on-failure
RestartSec=3s
StandardOutput=null
StandardError=journal
NoNewPrivileges=true
ProtectSystem=strict
ReadOnlyPaths=${DATA_DIR}
PrivateTmp=true

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now paranoid-autoconfig.service
systemctl restart paranoid-autoconfig.service

echo "[4/4] Otwieranie portu ${PORT}/TCP w firewallu lokalnym..."
if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
  ufw allow "${PORT}/tcp" comment 'ParanoidTV Auto-Config' >/dev/null
elif command -v iptables >/dev/null 2>&1; then
  iptables -C INPUT -p tcp --dport "${PORT}" -j ACCEPT 2>/dev/null || \
    iptables -I INPUT -p tcp --dport "${PORT}" -j ACCEPT
fi

echo ""
echo "[OK] Serwer Auto-Config działa na porcie ${PORT}/TCP!"
echo "     Katalog pakietów: ${DATA_DIR} (właściciel: ${OWNER_USER})"
echo "     Status:           sudo systemctl is-active paranoid-autoconfig"
echo "     PAMIĘTAJ: otwórz TCP ${PORT} w OCI Security List (0.0.0.0/0 -> ${PORT})."
