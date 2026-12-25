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


if __name__ == "__main__":
    unittest.main()
