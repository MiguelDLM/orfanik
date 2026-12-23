#!/usr/bin/env python3
"""
Patch TR2403R005_17_06_000110.ufw (AC635N) to add the BLE `0x80F0` mem-read
diagnostic command on FA02/FA03 without modifying AE00/JLOTA recovery.
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
AC635N_TOOL = HERE.parent.parent / "tools" / "ac635n_ufw.py"
DEFAULT_TC = Path(os.environ.get("JIELI_TOOLCHAIN_BIN", "/opt/jieli-toolchain/pi32v2/bin"))

# 0x01e17432: original 18 bytes (0xF004 / 0xF005 check in FA02 dispatcher)
ORIG_17432 = bytes.fromhex("c1ff04f0000040ff0021da01c12181e84321")
# 0x01e17432: goto 0x01e24fa4 (c0 ea b7 6d) + 7x nop (00 00)
PATCH_17432 = bytes.fromhex("c0eab76d" + "0000" * 7)

# Minimal valid 32x16 1-frame transparent GIF89a (43 bytes) + 1 byte pad -> 44 bytes (0x24f78..0x24fa3)
MIN_GIF_32X16 = bytes.fromhex(
    "474946383961"      # GIF89a
    "20001000"          # 32x16
    "800000"            # GCT 2 colors
    "000000" "000000"   # black, black
    "2c00000000"        # image descriptor
    "2000100000"        # 32x16
    "02"                # LZW min code size = 2
    "07"                # 7 bytes sub-block
    "8c8f99cb8c0f00"    # compressed clear+all-zero+EOI
    "00"                # block terminator
    "3b"                # GIF trailer ';'
    "00000000"          # pad to 44 bytes (0x24fa4)
)

# Pre-assembled verified PI32v2 machine code for 0x01e24fa4 (142 bytes)
FALLBACK_HOOK_BIN = bytes.fromhex(
    "c1ff04f0000040ff00212194198140ff00214692c1fff080000041ff002183910116b016"
    "80ea0200ffea7d91780481f92d14c0240a450944a1e1202442210141121648e0f00032e9"
    "f0007a3029840d430e420f410b40894c94a8a3f120748c4d52ee0e806420a3f120688c4f"
    "a3e1205c0c90c02c4520d8ee3065d8ee4165c52182e9f951c2ff64b6e101c2005804"
)


def build_hook(tc_bin: Path, tmp_dir: Path) -> bytes:
    clang = tc_bin / "clang"
    ld = tc_bin / "ld"
    objcopy = tc_bin / "objcopy"
    if not (clang.exists() and ld.exists() and objcopy.exists()):
        print("[!] Toolchain not found, using verified pre-assembled hook bytes.")
        return FALLBACK_HOOK_BIN

    tramp_o = tmp_dir / "trampoline.o"
    mem_o = tmp_dir / "mem_read.o"
    elf = tmp_dir / "hook.elf"
    bin_f = tmp_dir / "hook.bin"

    subprocess.run([str(clang), "-target", "pi32v2", "-c", str(HERE / "trampoline.s"), "-o", str(tramp_o)], check=True)
    subprocess.run([str(clang), "-target", "pi32v2", "-Os", "-c", str(HERE / "mem_read.c"), "-o", str(mem_o)], check=True)
    subprocess.run([
        str(ld), "-T", str(HERE / "link.ld"),
        "--defsym", "target_f004=0x01e177f2",
        "--defsym", "target_f005=0x01e17444",
        "--defsym", "target_exit=0x01e172ca",
        str(tramp_o), str(mem_o), "-o", str(elf),
    ], check=True)
    subprocess.run([str(objcopy), "-O", "binary", "-j", ".text", str(elf), str(bin_f)], check=True)
    return bin_f.read_bytes()


def main() -> None:
    ap = argparse.ArgumentParser(description="Patch TR2403R005 .ufw with 0x80F0 mem-read mod")
    ap.add_argument("orig_ufw", type=Path)
    ap.add_argument("out_ufw", type=Path)
    ap.add_argument("--toolchain", type=Path, default=DEFAULT_TC)
    args = ap.parse_args()

    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td)
        unpack_dir = tmp / "unpacked"
        subprocess.run([sys.executable, str(AC635N_TOOL), "unpack", str(args.orig_ufw), str(unpack_dir)], check=True)

        app_area_path = unpack_dir / "app_area.bin"
        app = bytearray(app_area_path.read_bytes())

        if app[0x17432:0x17432 + len(ORIG_17432)] != ORIG_17432:
            raise SystemExit("Unexpected bytes at 0x17432; wrong firmware version?")
        if app[0x24f78:0x24f78 + 6] != b"GIF89a":
            raise SystemExit("Expected GIF89a at 0x24f78 not found!")

        hook = build_hook(args.toolchain, tmp)
        if len(hook) > 1084:
            raise SystemExit(f"Hook too large ({len(hook)} > 1084 bytes)")

        assert len(MIN_GIF_32X16) == 44  # 0x24f78 + 44 = 0x24fa4
        app[0x24f78:0x24fa4] = MIN_GIF_32X16
        app[0x24fa4:0x24fa4 + len(hook)] = hook
        app[0x17432:0x17432 + len(PATCH_17432)] = PATCH_17432

        app_area_path.write_bytes(app)
        subprocess.run([
            sys.executable, str(AC635N_TOOL), "pack",
            str(args.orig_ufw), str(unpack_dir), str(args.out_ufw),
        ], check=True)
        subprocess.run([
            sys.executable, str(AC635N_TOOL), "verify", str(args.out_ufw),
        ], check=True)
        print(f"[+] Patched {args.out_ufw} successfully (hook={len(hook)} B at 0x01e24fa4)")


if __name__ == "__main__":
    main()
