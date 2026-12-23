#!/usr/bin/env python3
"""
Build the unified AC635N Firmware Store (`store/firmware/`) style Fogg:
  - Pixel Cap Custom (all-in-one custom firmware with 0x80F0 backup/diagnostics)
  - Official Stock v17.06 (factory restore)
Every generated .ufw is verified with ac635n_ufw.py, hashed (SHA-256), and
indexed into `store/firmware/index.json`.
"""
import argparse
import hashlib
import json
import shutil
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
AC635N_TOOL = REPO_ROOT / "firmware" / "tools" / "ac635n_ufw.py"
CUSTOM_PACK = REPO_ROOT / "firmware" / "mods" / "custom_pack" / "patch_ufw.py"

DEFAULT_BASE_UFW = REPO_ROOT / "store" / "firmware" / "packages" / "TR2403R005_17_06_000110_stock.ufw"
DEFAULT_OUT_DIR = REPO_ROOT / "store" / "firmware"
BASE_URL = "https://raw.githubusercontent.com/MiguelDLM/orfanik/main/store/firmware/"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_ufw(path: Path) -> None:
    subprocess.run([sys.executable, str(AC635N_TOOL), "verify", str(path)], check=True)


def main() -> None:
    ap = argparse.ArgumentParser(description="Build unified AC635N Firmware Store")
    ap.add_argument("--base-ufw", type=Path, default=DEFAULT_BASE_UFW)
    ap.add_argument("--out-dir", type=Path, default=DEFAULT_OUT_DIR)
    args = ap.parse_args()

    if not args.base_ufw.exists():
        raise SystemExit(f"Base UFW not found: {args.base_ufw}")

    pkg_dir = args.out_dir / "packages"
    pkg_dir.mkdir(parents=True, exist_ok=True)

    # Remove old fragmented packages if present
    for old_name in (
        "TR2403R005_17_06_000110_memread.ufw",
        "TR2403R005_17_06_000110_ble_pixel.ufw",
    ):
        old_p = pkg_dir / old_name
        if old_p.exists():
            old_p.unlink()

    # 1. Pixel Cap Custom (all-in-one)
    custom_path = pkg_dir / "TR2403R005_17_06_000110_custom.ufw"
    subprocess.run([sys.executable, str(CUSTOM_PACK), str(args.base_ufw), str(custom_path)], check=True)

    # 2. Official Stock v17.06
    stock_path = pkg_dir / "TR2403R005_17_06_000110_stock.ufw"
    if args.base_ufw.resolve() != stock_path.resolve():
        shutil.copy2(args.base_ufw, stock_path)
    verify_ufw(stock_path)

    specs = [
        {
            "id": "pixel_cap_custom_v1706",
            "name": "Pixel Cap Custom (Completo)",
            "version": "20.26-c3",
            "chip": "AC635N",
            "model": "TR2403R005",
            "type": "custom",
            "badge": "⚡",
            "description": "Firmware modular: batería real (VBAT), botón multi-ranura, efectos MCU, brillo configurable y nombre BLE personalizable.",
            "file": "packages/" + custom_path.name,
            "path": custom_path,
        },
        {
            "id": "stock_tr2403r005_1706",
            "name": "Firmware Oficial Stock",
            "version": "17.06",
            "chip": "AC635N",
            "model": "TR2403R005",
            "type": "stock",
            "badge": "🛡️",
            "description": "Firmware original de fábrica (MCU v17.06 / BLE v1.10) para restaurar la gorra en cualquier momento.",
            "file": "packages/" + stock_path.name,
            "path": stock_path,
        },
    ]

    items = []
    for s in specs:
        p = s["path"]
        items.append({
            "id": s["id"],
            "name": s["name"],
            "version": s["version"],
            "chip": s["chip"],
            "model": s["model"],
            "type": s["type"],
            "badge": s["badge"],
            "description": s["description"],
            "path": s["file"],
            "size": p.stat().st_size,
            "sha256": sha256_file(p),
        })

    index = {
        "format": 1,
        "baseUrl": BASE_URL,
        "items": items,
    }
    index_path = args.out_dir / "index.json"
    index_path.write_text(json.dumps(index, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"[+] Wrote {index_path} with {len(items)} unified firmware packages.")


if __name__ == "__main__":
    main()
