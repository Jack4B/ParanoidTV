#!/usr/bin/env python3
"""Testy wektora kryptograficznego v2 (wspólnego z Kotlinem AutoConfigBundleTest.kt)."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import build_autoconfig_bundle as gen

SHARED_CODE = "9H4K7M2P8Q5R"
SHARED_EXPECTED_SLOT = "e923dba6548665e5.pconf"
SHARED_SALT_HEX = "000102030405060708090a0b0c0d0e0f"
SHARED_IV_HEX = "101112131415161718191a1b"
SHARED_PLAIN = json.dumps({
    "paranoid_bundle": 1,
    "name": "VectorTest",
    "default_mode": "vless_reality",
    "default_doh": "cloudflare",
    "default_mtu": 1280,
    "vps_uri": "vless://11111111-2222-3333-4444-555555555555@203.0.113.10:443?security=reality&sni=www.youtube.com&pbk=TestPubKey&sid=ab12cd34&fp=chrome#Vector",
    "profiles": [],
}, separators=(",", ":"))
SHARED_EXPECTED_CT_B64 = (
    "GL5n35covuj8rClmvR9M49WH/msU0Y+zEhYDl2U5XAXGAiO+abDQTUBZUxteDCmZp2L0iHyacJHm4HCL"
    "iAaIK5vYT3qIX1futEZnk9M+FQOupLpL/qTmcZ6yaF9cmsQ3DWQEEmIoxb2n8PQLqjSc8t0o54hRWZVe"
    "7Pc3NzbtzgSDbaXZv5lmedD6VVT+fqcSXSU9/Clf0xAXllfpNBy/1aFaWL9jlJFi40VF/LSchcCUk79E"
    "Gcr20CNrxzGWtu1i1f2fAdkaieCUWG+4D8pZECMBO5+pbpXZA27/ENf5xBaZOd2mhTs7dRtByFgiGOJx"
    "m/2KjgF8dpy0Ui7r53SM9RFqzMMdgPtWccYWNPOdJlD6Ql19ha7gyhL6u0Sk92W3CBBJSVGpKqMX4zPY"
    "Uq03YA=="
)


class AutoConfigV2VectorTest(unittest.TestCase):
    def test_shared_v2_slot_and_envelope_vector(self):
        self.assertEqual(gen.slot_filename(SHARED_CODE), SHARED_EXPECTED_SLOT)
        self.assertEqual(gen.slot_filename(f"  {SHARED_CODE.lower()}  "), SHARED_EXPECTED_SLOT)

        env_raw = gen.encrypt_envelope(
            SHARED_PLAIN,
            SHARED_CODE,
            salt=bytes.fromhex(SHARED_SALT_HEX),
            iv=bytes.fromhex(SHARED_IV_HEX),
        )
        env = json.loads(env_raw)
        self.assertEqual(env["v"], 2)
        self.assertEqual(env["alg"], "aes-256-gcm")
        self.assertNotIn("iterations", env)
        self.assertEqual(env["ct"], SHARED_EXPECTED_CT_B64)

    def test_generated_code_is_crockford_base32_min_12_chars(self):
        codes = {gen.generate_access_code() for _ in range(20)}
        self.assertEqual(len(codes), 20)
        for code in codes:
            self.assertGreaterEqual(len(code), 12)
            for ch in code:
                self.assertIn(ch, gen.CROCKFORD_BASE32)

    def test_rejects_short_code_length(self):
        with self.assertRaises(ValueError):
            gen.generate_access_code(11)

    def test_cli_builds_vps_nodes_bundle(self):
        import base64
        import hashlib
        import io
        import tempfile
        from contextlib import redirect_stdout
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM

        nodes = [
            {
                "name": "Polska",
                "country_code": "PL",
                "provider": "Proton VPN",
                "uri": "vless://11111111-1111-4111-8111-111111111111@203.0.113.10:443?security=reality&pbk=KEY1&sni=www.youtube.com&type=tcp#Polska",
            },
            {
                "name": "Niemcy",
                "country_code": "DE",
                "provider": "Proton VPN",
                "uri": "vless://22222222-2222-4222-8222-222222222222@203.0.113.10:443?security=reality&pbk=KEY1&sni=www.youtube.com&type=tcp#Niemcy",
            },
        ]
        with tempfile.TemporaryDirectory() as tmp:
            nodes_file = Path(tmp) / "nodes.json"
            nodes_file.write_text(json.dumps(nodes), encoding="utf-8")
            out_dir = Path(tmp) / "out"
            buf = io.StringIO()
            with redirect_stdout(buf):
                rc = gen.main([
                    "--name", "TestNodes",
                    "--mode", "chaining",
                    "--vps-nodes-file", str(nodes_file),
                    "--vps-node", "Belgia|BE|vless://33333333-3333-4333-8333-333333333333@203.0.113.10:443?security=reality&pbk=KEY1&type=tcp#Belgia",
                    "--out-dir", str(out_dir),
                ])
            self.assertEqual(rc, 0)
            summary = json.loads(buf.getvalue())
            self.assertEqual(summary["version"], 2)
            self.assertEqual(summary["vps_nodes_count"], 3)

            env = json.loads(Path(summary["file"]).read_text(encoding="utf-8"))
            key = hashlib.pbkdf2_hmac(
                "sha256",
                summary["code"].encode("utf-8"),
                base64.b64decode(env["salt"]),
                gen.PBKDF2_ITERATIONS_V2,
                dklen=32,
            )
            plain = json.loads(AESGCM(key).decrypt(base64.b64decode(env["iv"]), base64.b64decode(env["ct"]), None))
            self.assertEqual(len(plain["vps_nodes"]), 3)
            self.assertEqual(plain["vps_nodes"][0]["country_code"], "PL")
            self.assertEqual(plain["vps_nodes"][2]["country_code"], "BE")
            # Bez jawnego --mtu pole default_mtu nie powinno być wpisywane, a bundle_id jest losowane
            self.assertNotIn("default_mtu", plain)
            self.assertEqual(summary["bundle_id"], plain["bundle_id"])
            self.assertGreaterEqual(len(plain["bundle_id"]), 16)

            # Z jawnym --mtu 1360 i stałym --bundle-id przy odświeżaniu
            buf2 = io.StringIO()
            with redirect_stdout(buf2):
                rc2 = gen.main([
                    "--name", "TestMtu",
                    "--bundle-id", summary["bundle_id"],
                    "--mode", "chaining",
                    "--mtu", "1360",
                    "--vps-nodes-file", str(nodes_file),
                    "--out-dir", str(out_dir),
                ])
            self.assertEqual(rc2, 0)
            summary2 = json.loads(buf2.getvalue())
            self.assertEqual(summary2["bundle_id"], summary["bundle_id"])
            env2 = json.loads(Path(summary2["file"]).read_text(encoding="utf-8"))
            key2 = hashlib.pbkdf2_hmac(
                "sha256",
                summary2["code"].encode("utf-8"),
                base64.b64decode(env2["salt"]),
                gen.PBKDF2_ITERATIONS_V2,
                dklen=32,
            )
            plain2 = json.loads(AESGCM(key2).decrypt(base64.b64decode(env2["iv"]), base64.b64decode(env2["ct"]), None))
            self.assertEqual(plain2.get("default_mtu"), 1360)
            self.assertEqual(plain2.get("bundle_id"), summary["bundle_id"])

    def test_embedded_autoconfig_server_serves_slot_and_status_and_blocks_traversal(self):
        import re
        import tempfile

        script_text = (Path(__file__).resolve().parent / "oracle_autoconfig_setup.sh").read_text(encoding="utf-8")
        m = re.search(r"cat >\"\$\{SERVER_BIN\}\" <<'PYEOF'\n(.*?)\nPYEOF", script_text, re.DOTALL)
        self.assertIsNotNone(m, "Embedded server script not found in oracle_autoconfig_setup.sh")
        ns = {}
        exec(compile(m.group(1), "paranoid-autoconfig-server.py", "exec"), ns)
        resolve_safe_path = ns["resolve_safe_path"]

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "data"
            status_dir = root / "status"
            status_dir.mkdir(parents=True)
            slot_file = root / "0123456789abcdef.pconf"
            slot_file.write_text('{"v":2}', encoding="utf-8")
            status_file = status_dir / "0123456789abcdef.json"
            status_file.write_text('{"status":"active"}', encoding="utf-8")
            outside = Path(tmp) / "secret.json"
            outside.write_text("SECRET", encoding="utf-8")

            self.assertEqual(
                Path(resolve_safe_path("/0123456789abcdef.pconf", str(root))).resolve(),
                slot_file.resolve(),
            )
            self.assertEqual(
                Path(resolve_safe_path("/status/0123456789abcdef.json", str(root))).resolve(),
                status_file.resolve(),
            )
            self.assertEqual(
                Path(resolve_safe_path("/status/0123456789abcdef.json?ts=123", str(root))).resolve(),
                status_file.resolve(),
            )
            # Traversal and invalid paths rejected
            for bad in [
                "/",
                "/../secret.json",
                "/status/../0123456789abcdef.pconf",
                "/status/../../secret.json",
                "/status/%2e%2e/secret.json",
                "/status/nothex1234567890.json",
                "/0123456789abcdef.json",
                "/status/0123456789abcdef.pconf",
            ]:
                self.assertIsNone(resolve_safe_path(bad, str(root)), f"Expected None for {bad}")


if __name__ == "__main__":
    unittest.main()
