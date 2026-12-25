#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# ParanoidTV / ParanoidVPN — Automatyczne wdrożenie VLESS + Reality na Oracle VPS
# Docelowy system: Ubuntu 24.04 / 22.04 (ARM64 Ampere A1 lub AMD64 Always Free)
#
# Użycie na świeżej instancji Oracle Cloud (po otwarciu portu TCP 443 w OCI):
#   curl -fsSL https://raw.githubusercontent.com/Jack4B/ParanoidTV/main/scripts/oracle_vless_reality_setup.sh | sudo bash
#
# Opcjonalne zmienne:
#   SNI=www.microsoft.com PORT=443 LABEL=Oracle-Reality sudo -E bash oracle_vless_reality_setup.sh
# ==============================================================================

if [ "${EUID:-$(id -u)}" -ne 0 ]; then
    echo "[BŁĄD] Uruchom skrypt jako root (np. przez: curl -fsSL ... | sudo bash)." >&2
    exit 1
fi

SNI="${SNI:-www.microsoft.com}"
PORT="${PORT:-443}"
LABEL="${LABEL:-Oracle-Reality}"
export DEBIAN_FRONTEND=noninteractive

echo "================================================================"
echo " ParanoidTV — Instalator VLESS + Reality (sing-box) dla OCI VPS "
echo " Architektura: $(uname -m) | SNI: ${SNI} | Port: ${PORT}/TCP"
echo "================================================================"

echo "[1/6] Aktualizacja pakietów i instalacja narzędzi..."
apt-get update -qq
# Uwaga: na Ubuntu 24.04 Minimal (OCI) iptables-persistent potrafi kolidować z ufw/nftables,
# dlatego instalujemy czysty zestaw narzędzi bez iptables-persistent.
apt-get install -y curl jq ca-certificates gnupg vnstat qrencode
apt-get install -y ufw || true

echo "[2/6] Optymalizacja sieciowa: TCP BBR + kolejkowanie fq..."
cat <<'EOF' > /etc/sysctl.d/99-paranoid-vpn-tuning.conf
net.core.default_qdisc=fq
net.ipv4.tcp_congestion_control=bbr
net.ipv4.ip_forward=1
net.core.rmem_max=16777216
net.core.wmem_max=16777216
EOF
sysctl --system >/dev/null

echo "[3/6] Czyszczenie domyślnej reguły REJECT Oracle Cloud i otwieranie portów..."
while iptables -D INPUT -j REJECT --reject-with icmp-host-prohibited 2>/dev/null; do :; done
while iptables -D FORWARD -j REJECT --reject-with icmp-host-prohibited 2>/dev/null; do :; done
if [ -f /etc/iptables/rules.v4 ]; then
    sed -i '/--reject-with icmp-host-prohibited/d' /etc/iptables/rules.v4 || true
fi

if command -v ufw >/dev/null 2>&1; then
    ufw allow 22/tcp >/dev/null
    ufw allow "${PORT}/tcp" >/dev/null
    ufw allow "${PORT}/udp" >/dev/null
    ufw --force enable >/dev/null
else
    iptables -C INPUT -p tcp --dport 22 -j ACCEPT 2>/dev/null || iptables -I INPUT -p tcp --dport 22 -j ACCEPT
    iptables -C INPUT -p tcp --dport "${PORT}" -j ACCEPT 2>/dev/null || iptables -I INPUT -p tcp --dport "${PORT}" -j ACCEPT
    iptables -C INPUT -p udp --dport "${PORT}" -j ACCEPT 2>/dev/null || iptables -I INPUT -p udp --dport "${PORT}" -j ACCEPT
    if command -v netfilter-persistent >/dev/null 2>&1; then
        netfilter-persistent save >/dev/null 2>&1 || true
    elif [ -d /etc/iptables ]; then
        iptables-save > /etc/iptables/rules.v4 || true
    fi
fi

echo "[4/6] Instalacja oficjalnego pakietu sing-box (SagerNet APT)..."
mkdir -p /etc/apt/keyrings
curl -fsSL https://sing-box.app/gpg.key | gpg --dearmor --yes -o /etc/apt/keyrings/sagernet.gpg
chmod a+r /etc/apt/keyrings/sagernet.gpg
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/sagernet.gpg] https://deb.sagernet.org/ * *" \
    > /etc/apt/sources.list.d/sagernet.list
apt-get update -qq
apt-get install -y -qq sing-box

echo "[5/6] Generowanie kluczy x25519 Reality, UUID oraz /etc/sing-box/config.json..."
UUID="$(sing-box generate uuid)"
KEYPAIR="$(sing-box generate reality-keypair)"
PRIVATE_KEY="$(printf '%s\n' "${KEYPAIR}" | awk -F': ' '/PrivateKey/{print $2}' | tr -d '\r\n ')"
PUBLIC_KEY="$(printf '%s\n' "${KEYPAIR}" | awk -F': ' '/PublicKey/{print $2}' | tr -d '\r\n ')"
SHORT_ID="$(sing-box generate rand --hex 8)"

if [ -z "${UUID}" ] || [ -z "${PRIVATE_KEY}" ] || [ -z "${PUBLIC_KEY}" ] || [ -z "${SHORT_ID}" ]; then
    echo "[BŁĄD] Nie udało się wygenerować kompletu kluczy Reality." >&2
    exit 1
fi

mkdir -p /etc/sing-box
cat <<EOF > /etc/sing-box/config.json
{
  "log": {
    "level": "warn",
    "timestamp": true
  },
  "inbounds": [
    {
      "type": "vless",
      "tag": "vless-reality-in",
      "listen": "::",
      "listen_port": ${PORT},
      "users": [
        {
          "uuid": "${UUID}",
          "flow": "xtls-rprx-vision"
        }
      ],
      "tls": {
        "enabled": true,
        "server_name": "${SNI}",
        "reality": {
          "enabled": true,
          "handshake": {
            "server": "${SNI}",
            "server_port": 443
          },
          "private_key": "${PRIVATE_KEY}",
          "short_id": [
            "${SHORT_ID}"
          ]
        }
      }
    }
  ],
  "outbounds": [
    {
      "type": "direct",
      "tag": "direct"
    }
  ],
  "dns": {
    "servers": [
      {
        "type": "https",
        "tag": "dns-cf",
        "server": "1.1.1.1",
        "tls": {
          "enabled": true,
          "server_name": "cloudflare-dns.com"
        }
      }
    ],
    "strategy": "ipv4_only"
  },
  "route": {
    "rules": [
      {
        "inbound": [
          "vless-reality-in"
        ],
        "action": "resolve",
        "strategy": "ipv4_only"
      },
      {
        "inbound": [
          "vless-reality-in"
        ],
        "ip_is_private": true,
        "action": "reject"
      }
    ],
    "final": "direct",
    "default_domain_resolver": "dns-cf"
  }
}
EOF
chmod 640 /etc/sing-box/config.json

# Uprawnienia CAP_NET_BIND_SERVICE dla portu 443 oraz wysoki limit deskryptorów
mkdir -p /etc/systemd/system/sing-box.service.d
cat <<'EOF' > /etc/systemd/system/sing-box.service.d/override.conf
[Service]
AmbientCapabilities=CAP_NET_BIND_SERVICE
CapabilityBoundingSet=CAP_NET_BIND_SERVICE
LimitNOFILE=65536
Restart=on-failure
RestartSec=3s
EOF

echo "[6/6] Walidacja konfiguracji i uruchomienie sing-box + vnstat..."
sing-box check -C /etc/sing-box
systemctl daemon-reload
systemctl enable --now sing-box
systemctl enable --now vnstat >/dev/null 2>&1 || true

PUBLIC_IP="$(curl -4 -fsSL --max-time 8 https://api.ipify.org 2>/dev/null || curl -4 -fsSL --max-time 8 https://ifconfig.me 2>/dev/null || echo 'TWOJE_PUBLICZNE_IP_VPS')"
VLESS_URI="vless://${UUID}@${PUBLIC_IP}:${PORT}?encryption=none&flow=xtls-rprx-vision&security=reality&sni=${SNI}&fp=chrome&pbk=${PUBLIC_KEY}&sid=${SHORT_ID}&type=tcp#${LABEL}"

cat <<EOF > /root/paranoid-vless-info.txt
# ParanoidTV / ParanoidVPN — Dane połączenia VLESS + Reality
# Wygenerowano: $(date -u +"%Y-%m-%d %H:%M:%S UTC")

PUBLIC_IP=${PUBLIC_IP}
PORT=${PORT}
UUID=${UUID}
PUBLIC_KEY=${PUBLIC_KEY}
SHORT_ID=${SHORT_ID}
SNI=${SNI}

VLESS_URI:
${VLESS_URI}
EOF
chmod 600 /root/paranoid-vless-info.txt

echo ""
echo "================================================================"
echo " GOTOWE! Serwer sing-box (VLESS + Reality) działa na porcie ${PORT}."
echo "================================================================"
echo ""
echo "Skopiuj poniższy link i wklej w ParanoidVPN (Profile -> Schowek/Wklej)"
echo "lub wyślij do ParanoidTV (Ustawienia -> Własny VPS -> QR 60 s):"
echo ""
echo "${VLESS_URI}"
echo ""
if command -v qrencode >/dev/null 2>&1; then
    qrencode -t ANSIUTF8 -m 2 "${VLESS_URI}" || true
fi
echo ""
echo "Dane zapisano bezpiecznie w: /root/paranoid-vless-info.txt (chmod 600)"
echo "Sprawdzenie portu:  sudo ss -tulpn | grep :${PORT}"
echo "Sprawdzenie BBR:    sysctl net.ipv4.tcp_congestion_control"
echo "Transfer (10 TB):   vnstat -m"
echo "================================================================"
