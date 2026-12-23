#!/usr/bin/env python3
"""
Pixel Cap Custom Pack for TR2403R005_17_06_000110.ufw (AC635N):
  - BLE command suite: 0x80F0 mem_read, 0x81F0 mem_write, 0x82F0 mod_info + VBAT, 0x83F0 MCU FX
  - Physical button short-click cycles saved slots 1..5 + Clock (0x1ac7a)
  - Optional BLE name override without MAC suffix (0x2b8ea, 0x15c18, 0x1a7d0)
  - Custom 0x8005 version: MCU v20.26 / BLE v2.00
  - Lowest boot brightness: 15% instead of 100% (0x16d0c), preserving charging GIF at 0x24f78
"""
import argparse
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOOLS_DIR = HERE.parent.parent / "tools"
MEMREAD_DIR = HERE.parent / "mem_read"
sys.path.insert(0, str(TOOLS_DIR))
sys.path.insert(0, str(MEMREAD_DIR))

import ac635n_ufw as u
import patch_ufw as memread_patch

GIF0_OFF = 0x1FF1C
GIF0_CAP = 4138
DEFAULT_BLE_NAME = b"PixelCap"


def build_custom_hook(tc_bin: Path, tmp_dir: Path) -> bytes:
    clang = tc_bin / "clang"
    ld = tc_bin / "ld"
    objcopy = tc_bin / "objcopy"
    if not (clang.exists() and ld.exists() and objcopy.exists()):
        print("[!] Toolchain not found, falling back to 0x80F0-only hook.")
        return memread_patch.FALLBACK_HOOK_BIN

    tramp_o = tmp_dir / "trampoline.o"
    cmds_o = tmp_dir / "custom_cmds.o"
    elf = tmp_dir / "hook.elf"
    bin_f = tmp_dir / "hook.bin"

    subprocess.run([str(clang), "-target", "pi32v2", "-c", str(HERE / "trampoline.s"), "-o", str(tramp_o)], check=True)
    subprocess.run([str(clang), "-target", "pi32v2", "-Os", "-c", str(HERE / "custom_cmds.c"), "-o", str(cmds_o)], check=True)
    subprocess.run([
        str(ld), "-T", str(HERE / "link.ld"),
        "--defsym", "target_f004=0x01e177f2",
        "--defsym", "target_f005=0x01e17444",
        "--defsym", "target_exit=0x01e172ca",
        "--defsym", "target_btn_exit=0x01e1ac8c",
        str(tramp_o), str(cmds_o), "-o", str(elf),
    ], check=True)
    subprocess.run([str(objcopy), "-O", "binary", "-j", ".text", str(elf), str(bin_f)], check=True)
    return bin_f.read_bytes()


def apply_custom_mods(app: bytearray, ble_name: bytes, gif_bytes: bytes | None, toolchain: Path) -> None:
    if gif_bytes is not None:
        if len(gif_bytes) > GIF0_CAP or not gif_bytes.startswith(b"GIF89a"):
            raise SystemExit(f"Invalid logo GIF (len={len(gif_bytes)}, max={GIF0_CAP})")
        if app[GIF0_OFF : GIF0_OFF + 6] != b"GIF89a":
            raise SystemExit("Expected GIF89a at 0x1ff1c not found!")
        app[GIF0_OFF : GIF0_OFF + len(gif_bytes)] = gif_bytes
        if len(gif_bytes) < GIF0_CAP:
            app[GIF0_OFF + len(gif_bytes) : GIF0_OFF + GIF0_CAP] = b"\xff" * (GIF0_CAP - len(gif_bytes))

    # BLE name (exact, no MAC suffix)
    if app[0x2B8EA : 0x2B8EA + 8] != b"LED_BLE_":
        raise SystemExit("Expected LED_BLE_ at 0x2b8ea not found!")
    app[0x2B8EA : 0x2B90A] = ble_name + b"\x00" * (32 - len(ble_name))
    if app[0x15C18 : 0x15C1A] != bytes.fromhex("2140"):
        raise SystemExit("Unexpected bytes at 0x15c18")
    app[0x15C18 : 0x15C1A] = bytes.fromhex("2480")
    if app[0x1A7D0 : 0x1A7D4] != bytes.fromhex("00fc8a3a"):
        raise SystemExit("Unexpected bytes at 0x1a7d0")
    app[0x1A7D0 : 0x1A7D4] = bytes.fromhex("c0ea8a00")

    # Custom 0x8005 version: MCU v20.26, BLE v2.00
    for off, exp, new in [
        (0x1768A, "4031", "4034"),
        (0x17690, "4026", "403a"),
        (0x17696, "4021", "4022"),
        (0x1769C, "402a", "4020"),
    ]:
        if app[off : off + 2] != bytes.fromhex(exp):
            raise SystemExit(f"Unexpected version bytes at 0x{off:x}")
        app[off : off + 2] = bytes.fromhex(new)

    # Gentle boot brightness (15% so charging animation & boot remain visible without glaring)
    if app[0x16D0C : 0x16D0E] != bytes.fromhex("5924"):
        raise SystemExit("Unexpected boot brightness bytes at 0x16d0c")
    app[0x16D0C : 0x16D0E] = bytes.fromhex("412f")

    # Preserve original 13-frame charging GIF at 0x24f78 by stripping its 1134-byte XMP block (0x24fb0..0x2541e),
    # freeing 0x25120..0x25584 (1124 bytes) for the custom BLE/button hook without losing charging animation!
    if app[0x24F78 : 0x24F7E] != b"GIF89a" or app[0x24FB3 : 0x24FBE] != b"XMP DataXMP":
        raise SystemExit("Expected stock charging GIF + XMP block at 0x24f78 not found!")
    clean_charge_gif = bytes(app[0x24F78:0x24FB0] + app[0x2541E:0x25584])
    if len(clean_charge_gif) != 414:
        raise SystemExit(f"Unexpected clean charging GIF size: {len(clean_charge_gif)}")

    # BLE command suite hook (0x80F0/0x81F0/0x82F0/0x83F0) at 0x25120
    if app[0x17432 : 0x17432 + len(memread_patch.ORIG_17432)] != memread_patch.ORIG_17432:
        raise SystemExit("Unexpected bytes at 0x17432")
    with tempfile.TemporaryDirectory() as td:
        hook = build_custom_hook(toolchain, Path(td))
    if len(hook) > 1124:
        raise SystemExit(f"Hook too large ({len(hook)} > 1124 bytes)")
    print(f"[+] Compiled Custom BLE hook: {len(hook)} / 1124 B (charging GIF preserved: {len(clean_charge_gif)} B)")
    app[0x24F78 : 0x24F78 + len(clean_charge_gif)] = clean_charge_gif
    app[0x24F78 + len(clean_charge_gif) : 0x25120] = b"\xff" * (0x25120 - (0x24F78 + len(clean_charge_gif)))
    app[0x25120 : 0x25120 + len(hook)] = hook
    if 0x25120 + len(hook) < 0x25584:
        app[0x25120 + len(hook) : 0x25584] = b"\xff" * (0x25584 - (0x25120 + len(hook)))
    patch_17432 = bytes.fromhex("c0ea756e" + "0000" * 7)
    app[0x17432 : 0x17432 + len(patch_17432)] = patch_17432

    # Physical button short-click -> cycle saved slots 1..5 + clock (0x01e25124)
    orig_1ac7a = bytes.fromhex("68490042402004814021e8494020bfea8eb6")
    patch_1ac7a = bytes.fromhex("c0ea5352" + "0000" * 7)
    if app[0x1AC7A : 0x1AC7A + len(orig_1ac7a)] != orig_1ac7a:
        raise SystemExit("Unexpected bytes at 0x1ac7a")
    app[0x1AC7A : 0x1AC7A + len(patch_1ac7a)] = patch_1ac7a


def main() -> None:
    ap = argparse.ArgumentParser(description="Build Pixel Cap Custom Pack .ufw")
    ap.add_argument("orig_ufw", type=Path)
    ap.add_argument("out_ufw", type=Path)
    ap.add_argument("--ble-name", default="PixelCap")
    ap.add_argument("--logo", type=Path, default=None)
    ap.add_argument("--toolchain", type=Path, default=memread_patch.DEFAULT_TC)
    args = ap.parse_args()

    orig = args.orig_ufw.read_bytes()
    _, _, _, _, _, entries = u.parse_ufw_table(orig)
    f_off, f_len = next((e[4], e[5]) for e in entries if e[7] == "flash.bin")
    flash = orig[f_off : f_off + f_len]
    app = bytearray(u.enc_blocks(flash[u.APP_AREA_FLASH_OFF : u.APP_AREA_FLASH_OFF + u.APP_AREA_SIZE], u.DEFAULT_KEY, 0))

    gif_bytes = args.logo.read_bytes() if args.logo else None
    apply_custom_mods(app, args.ble_name.encode("ascii")[:20], gif_bytes, args.toolchain)
    rebuilt = u.rebuild_ufw_with_app_area(orig, bytes(app), u.DEFAULT_KEY)
    args.out_ufw.write_bytes(rebuilt)
    print(f"[+] Built Pixel Cap Custom Pack -> {args.out_ufw} ({len(rebuilt)} B)")
    raise SystemExit(u.cmd_verify(str(args.out_ufw), u.DEFAULT_KEY))


if __name__ == "__main__":
    main()
