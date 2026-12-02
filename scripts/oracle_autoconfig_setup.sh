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

echo "[1/4] Tworzenie katalogu pakietów ${DATA_DIR}..."
mkdir -p "${DATA_DIR}"
chown "${OWNER_USER}:${OWNER_USER}" "${DATA_DIR}"
chmod 755 "${DATA_DIR}"

echo "[2/4] Instalacja minimalistycznego serwera HTTP (bez listowania)..."
cat >"${SERVER_BIN}" <<'PYEOF'
#!/usr/bin/env python3
"""Minimal read-only HTTP server for encrypted ParanoidTV .pconf bundles."""
import http.server
import os
import re
import socketserver
import sys

DATA_DIR = os.environ.get("AUTOCONFIG_DIR", "/var/lib/paranoid-autoconfig")
PORT = int(os.environ.get("AUTOCONFIG_PORT", "8443"))
VALID_SLOT_RE = re.compile(r"^/([a-f0-9]{16}\.pconf)$")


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
        path = self.path.split("?", 1)[0]
        match = VALID_SLOT_RE.match(path)
        if not match:
            self.send_error(404)
            return

        full_path = os.path.join(DATA_DIR, match.group(1))
        if not os.path.isfile(full_path):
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
        path = self.path.split("?", 1)[0]
        match = VALID_SLOT_RE.match(path)
        if not match or not os.path.isfile(os.path.join(DATA_DIR, match.group(1))):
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
