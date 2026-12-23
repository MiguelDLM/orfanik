#!/usr/bin/env python3
"""Unpack, verify, patch data mods, and repack JieLi AC635N (TR2403R005) .ufw firmware.

Tailored for AC635N (`chipkey = 0xDB62`, `RAW_MEMBERS` includes `flash2..4.bin`),
derived from the `TR2403R005_17_06_000110.ufw` container layout.

Commands:
    python3 ac635n_ufw.py unpack <file.ufw> <out_dir> [--key 0xDB62]
    python3 ac635n_ufw.py pack <orig.ufw> <unpacked_dir> <out.ufw> [--key 0xDB62]
    python3 ac635n_ufw.py verify <file.ufw> [--key 0xDB62]
    python3 ac635n_ufw.py replace-gif <orig.ufw> <slot_1_to_6> <new.gif> <out.ufw> [--key 0xDB62]
    python3 ac635n_ufw.py rename-ble <orig.ufw> <prefix_max_8> <out.ufw> [--key 0xDB62]
"""
import argparse
import os
import struct
from functools import lru_cache

DEFAULT_KEY = 0xDB62
RAW_MEMBERS = {"flash.bin", "flash2.bin", "flash3.bin", "flash4.bin", "ota.bin", "tail.bin"}
APP_AREA_FLASH_OFF = 0x2220
APP_AREA_SIZE = 0x2BD80


def crc16(data: bytes, init: int = 0) -> int:
    c = init
    for b in data:
        c ^= b << 8
        for _ in range(8):
            c = ((c << 1) ^ 0x1021) & 0xFFFF if c & 0x8000 else (c << 1) & 0xFFFF
    return c


@lru_cache(maxsize=None)
def keystream(key: int, n: int = 32) -> bytes:
    out = bytearray()
    for _ in range(n):
        out.append(key & 0xFF)
        key = ((key << 1) ^ (0x1021 if key & 0x8000 else 0)) & 0xFFFF
    return bytes(out)


def xor_stream(data: bytes, key: int) -> bytes:
    return bytes(a ^ b for a, b in zip(data, keystream(key, len(data))))


def enc_blocks(data: bytes, chipkey: int, addr: int) -> bytes:
    out = bytearray()
    start = addr - (addr % 32)
    pad = addr % 32
    buf = bytes(pad) + data
    for o in range(0, len(buf), 32):
        a = start + o
        out += xor_stream(buf[o : o + 32], chipkey ^ ((a >> 2) & 0xFFFF))
    return bytes(out[pad : pad + len(data)])


def parse_ufw_table(u: bytes):
    hdr = xor_stream(u[:64], 0xFFFF)
    hcrc, lcrc, total, count = struct.unpack("<HHII", hdr[:12])
    count &= 0xFFFF
    chip = hdr[16:24].split(b"\0")[0].decode("ascii", "replace")
    tbl_raw = u[0x40 : 0x40 + count * 0x50]
    entries = []
    for i in range(count):
        e = xor_stream(tbl_raw[i * 0x50 : (i + 1) * 0x50], 0xFFFF)
        typ, _, idx, dcrc, _, off, ln, padlen = struct.unpack("<BBHHHIII", e[:20])
        name = e[0x40:0x50].split(b"\0")[0].decode("ascii", "replace")
        entries.append((i, typ, idx, dcrc, off, ln, padlen, name, e))
    return chip, total, count, hcrc == crc16(hdr[2:64]), lcrc == crc16(tbl_raw), entries


def find_embedded_gifs(app_area: bytes):
    def gif_end(buf, start):
        p = start + 6
        _, _, packed, _, _ = struct.unpack_from("<HHBBB", buf, p)
        p += 7
        if packed & 0x80:
            p += 3 * (1 << ((packed & 0x07) + 1))
        while p < len(buf):
            b = buf[p]
            p += 1
            if b == 0x3B:
                return p
            elif b == 0x21:
                p += 1
                while p < len(buf):
                    sz = buf[p]
                    p += 1
                    if sz == 0:
                        break
                    p += sz
            elif b == 0x2C:
                _, _, _, _, ip = struct.unpack_from("<HHHHB", buf, p)
                p += 9
                if ip & 0x80:
                    p += 3 * (1 << ((ip & 0x07) + 1))
                p += 1
                while p < len(buf):
                    sz = buf[p]
                    p += 1
                    if sz == 0:
                        break
                    p += sz
            else:
                break
        return p

    gifs = []
    pos = 0
    while True:
        i = app_area.find(b"GIF89a", pos)
        if i < 0:
            break
        end = gif_end(app_area, i)
        gifs.append((i, end))
        pos = end
    return gifs


def _compensate_crc16(buf: bytearray, start: int, end: int, comp_off: int, target_crc: int) -> None:
    """Adjust 2 bytes at `comp_off` inside `buf[start:end]` so crc16(buf[start:end]) == target_crc."""
    buf[comp_off] = 0
    buf[comp_off + 1] = 0
    base = crc16(bytes(buf[start:end]))
    diff = base ^ target_crc
    cols = []
    for b in range(16):
        t = bytearray(buf[start:end])
        t[comp_off - start + (b // 8)] ^= 1 << (b % 8)
        cols.append(crc16(bytes(t)) ^ base)
    pivots = {}
    for bit in range(16):
        eq = sum((1 << b) for b in range(16) if (cols[b] >> bit) & 1)
        rhs = (diff >> bit) & 1
        for p, (peq, prhs) in pivots.items():
            if (eq >> p) & 1:
                eq ^= peq
                rhs ^= prhs
        lsb = (eq & -eq).bit_length() - 1
        pivots[lsb] = (eq, rhs)
    sol = 0
    for p in sorted(pivots.keys(), reverse=True):
        eq, rhs = pivots[p]
        if rhs ^ (((eq ^ (1 << p)) & sol).bit_count() & 1):
            sol |= 1 << p
    buf[comp_off] = sol & 0xFF
    buf[comp_off + 1] = (sol >> 8) & 0xFF


def rebuild_ufw_with_app_area(orig_ufw: bytes, new_app_area: bytes, chipkey: int) -> bytes:
    assert len(new_app_area) == APP_AREA_SIZE, f"Expected {APP_AREA_SIZE}, got {len(new_app_area)}"
    app_buf = bytearray(new_app_area)

    _, _, _, _, _, entries = parse_ufw_table(orig_ufw)
    flash_entry = next(e for e in entries if e[7] == "flash.bin")
    f_idx, _, _, _, f_off, f_len, _, _, f_raw_ent = flash_entry
    orig_flash = orig_ufw[f_off : f_off + f_len]
    orig_app_area = enc_blocks(orig_flash[APP_AREA_FLASH_OFF : APP_AREA_FLASH_OFF + APP_AREA_SIZE], chipkey, 0)

    # Preserve Dual-Bank headers (0x00..0x40) by compensating CRC16 in unused 0xFF tail padding of app.bin.
    # AC635N Dual-Bank OTA verifies Bank 2 against the original app_area_head/app.bin CRCs in 0x7f000..0x7ffff.
    orig_area_dcrc = struct.unpack_from("<H", orig_app_area, 2)[0]
    orig_app_dcrc, app_off, app_len = struct.unpack_from("<HII", orig_app_area, 32 + 2)
    comp_off = app_off + app_len - 4
    if (
        app_buf[0:64] != orig_app_area[0:64]
        or crc16(bytes(app_buf[app_off : app_off + app_len])) != orig_app_dcrc
    ) and app_buf[comp_off : comp_off + 2] == b"\xff\xff" and orig_app_area[comp_off : comp_off + 2] == b"\xff\xff":
        app_buf[0:64] = orig_app_area[0:64]
        _compensate_crc16(app_buf, app_off, app_off + app_len, comp_off, orig_app_dcrc)

    if crc16(bytes(app_buf[app_off : app_off + app_len])) != orig_app_dcrc or crc16(bytes(app_buf[32:])) != orig_area_dcrc:
        # Fallback: update app.bin (dir[1]) and app_area_head (dir[0]) CRCs directly
        _, _, app_off, app_len, _, _, _ = struct.unpack_from("<HHIIBBH", app_buf, 32)
        new_app_dcrc = crc16(app_buf[app_off : app_off + app_len])
        struct.pack_into("<H", app_buf, 32 + 2, new_app_dcrc)
        new_app_hcrc = crc16(app_buf[32 + 2 : 64])
        struct.pack_into("<H", app_buf, 32, new_app_hcrc)

        new_area_dcrc = crc16(app_buf[32:])
        struct.pack_into("<H", app_buf, 2, new_area_dcrc)
        new_area_hcrc = crc16(app_buf[2:32])
        struct.pack_into("<H", app_buf, 0, new_area_hcrc)

    # Re-encrypt app_area into flash.bin
    out = bytearray(orig_ufw)
    flash_buf = bytearray(orig_flash)
    flash_buf[APP_AREA_FLASH_OFF : APP_AREA_FLASH_OFF + APP_AREA_SIZE] = enc_blocks(
        bytes(app_buf), chipkey, 0
    )
    out[f_off : f_off + f_len] = flash_buf

    # Update flash.bin entry CRC & UFW table CRC + header CRC
    new_flash_crc = crc16(flash_buf)
    ent = bytearray(f_raw_ent)
    struct.pack_into("<H", ent, 4, new_flash_crc)
    tbl_entry_off = 0x40 + f_idx * 0x50
    out[tbl_entry_off : tbl_entry_off + 0x50] = xor_stream(bytes(ent), 0xFFFF)

    count = len(entries)
    new_lcrc = crc16(out[0x40 : 0x40 + count * 0x50])
    hdr = bytearray(xor_stream(out[:64], 0xFFFF))
    struct.pack_into("<H", hdr, 2, new_lcrc)
    new_hcrc = crc16(hdr[2:64])
    struct.pack_into("<H", hdr, 0, new_hcrc)
    out[:64] = xor_stream(bytes(hdr), 0xFFFF)
    return bytes(out)


def cmd_verify(path: str, key: int) -> int:
    u = open(path, "rb").read()
    chip, total, count, h_ok, l_ok, entries = parse_ufw_table(u)
    print(f"UFW chip={chip} total={total:#x} entries={count} header_crc={h_ok} list_crc={l_ok}")
    all_ok = h_ok and l_ok
    for i, typ, idx, dcrc, off, ln, padlen, name, _ in entries:
        raw = u[off : off + ln]
        data = raw if name in RAW_MEMBERS else enc_blocks(raw, key, off)
        calc = crc16(data)
        ok = calc == dcrc
        all_ok = all_ok and ok
        print(f"  [{i}] {name:16s} off={off:#08x} len={ln:#08x} crc={'OK' if ok else f'FAIL({calc:#06x}!={dcrc:#06x})'}")
    return 0 if all_ok else 1


def cmd_unpack(path: str, out_dir: str, key: int) -> None:
    u = open(path, "rb").read()
    _, _, _, _, _, entries = parse_ufw_table(u)
    ufw_dir = os.path.join(out_dir, "ufw")
    os.makedirs(ufw_dir, exist_ok=True)
    for _, _, _, _, off, ln, _, name, _ in entries:
        raw = u[off : off + ln]
        data = raw if name in RAW_MEMBERS else enc_blocks(raw, key, off)
        open(os.path.join(ufw_dir, name), "wb").write(data)
        if name == "flash.bin":
            app_area = enc_blocks(data[APP_AREA_FLASH_OFF : APP_AREA_FLASH_OFF + APP_AREA_SIZE], key, 0)
            open(os.path.join(out_dir, "app_area.bin"), "wb").write(app_area)
            _, _, a_off, a_len, _, _, _ = struct.unpack_from("<HHIIBBH", app_area, 32)
            open(os.path.join(out_dir, "app.bin"), "wb").write(app_area[a_off : a_off + a_len])
    print(f"Unpacked {len(entries)} UFW entries + app_area.bin + app.bin -> {out_dir}")


def cmd_pack(orig_path: str, in_dir: str, out_path: str, key: int) -> None:
    orig = open(orig_path, "rb").read()
    app_area = open(os.path.join(in_dir, "app_area.bin"), "rb").read()
    rebuilt = rebuild_ufw_with_app_area(orig, app_area, key)
    open(out_path, "wb").write(rebuilt)
    print(f"Packed {out_path} ({len(rebuilt)} bytes)")


def cmd_replace_gif(orig_path: str, slot: int, gif_path: str, out_path: str, key: int) -> None:
    orig = open(orig_path, "rb").read()
    _, _, _, _, _, entries = parse_ufw_table(orig)
    f_off, f_len = next((e[4], e[5]) for e in entries if e[7] == "flash.bin")
    flash = orig[f_off : f_off + f_len]
    app_area = bytearray(enc_blocks(flash[APP_AREA_FLASH_OFF : APP_AREA_FLASH_OFF + APP_AREA_SIZE], key, 0))
    gifs = find_embedded_gifs(bytes(app_area))
    if not (1 <= slot <= len(gifs)):
        raise SystemExit(f"Slot must be 1..{len(gifs)}")
    s_off, e_off = gifs[slot - 1]
    cap = e_off - s_off
    new_gif = open(gif_path, "rb").read()
    if len(new_gif) > cap:
        raise SystemExit(f"GIF too large ({len(new_gif)}B > max {cap}B for slot {slot})")
    app_area[s_off:e_off] = new_gif + b"\x00" * (cap - len(new_gif))
    rebuilt = rebuild_ufw_with_app_area(orig, bytes(app_area), key)
    open(out_path, "wb").write(rebuilt)
    print(f"Replaced embedded GIF[{slot}] ({len(new_gif)}/{cap}B) -> {out_path}")


def cmd_rename_ble(orig_path: str, new_prefix: str, out_path: str, key: int) -> None:
    raw_new = new_prefix.encode("ascii")
    if len(raw_new) > 8:
        raise SystemExit("BLE prefix must be <= 8 ASCII bytes (matches 'LED_BLE_')")
    padded = raw_new + b"\x00" * (8 - len(raw_new))
    orig = open(orig_path, "rb").read()
    _, _, _, _, _, entries = parse_ufw_table(orig)
    f_off, f_len = next((e[4], e[5]) for e in entries if e[7] == "flash.bin")
    flash = orig[f_off : f_off + f_len]
    app_area = bytearray(enc_blocks(flash[APP_AREA_FLASH_OFF : APP_AREA_FLASH_OFF + APP_AREA_SIZE], key, 0))
    idx = app_area.find(b"LED_BLE_")
    if idx < 0:
        raise SystemExit("'LED_BLE_' not found in app_area.bin")
    app_area[idx : idx + 8] = padded
    rebuilt = rebuild_ufw_with_app_area(orig, bytes(app_area), key)
    open(out_path, "wb").write(rebuilt)
    print(f"Renamed BLE prefix at 0x{idx:x} to {new_prefix!r} -> {out_path}")


def main():
    p = argparse.ArgumentParser(description="AC635N (.ufw) unpack/pack/mod tool")
    sub = p.add_subparsers(dest="cmd", required=True)

    pv = sub.add_parser("verify")
    pv.add_argument("ufw")
    pv.add_argument("--key", type=lambda x: int(x, 0), default=DEFAULT_KEY)

    pu = sub.add_parser("unpack")
    pu.add_argument("ufw")
    pu.add_argument("out_dir")
    pu.add_argument("--key", type=lambda x: int(x, 0), default=DEFAULT_KEY)

    pp = sub.add_parser("pack")
    pp.add_argument("orig_ufw")
    pp.add_argument("in_dir")
    pp.add_argument("out_ufw")
    pp.add_argument("--key", type=lambda x: int(x, 0), default=DEFAULT_KEY)

    pg = sub.add_parser("replace-gif")
    pg.add_argument("orig_ufw")
    pg.add_argument("slot", type=int)
    pg.add_argument("new_gif")
    pg.add_argument("out_ufw")
    pg.add_argument("--key", type=lambda x: int(x, 0), default=DEFAULT_KEY)

    pr = sub.add_parser("rename-ble")
    pr.add_argument("orig_ufw")
    pr.add_argument("prefix")
    pr.add_argument("out_ufw")
    pr.add_argument("--key", type=lambda x: int(x, 0), default=DEFAULT_KEY)

    a = p.parse_args()
    if a.cmd == "verify":
        raise SystemExit(cmd_verify(a.ufw, a.key))
    elif a.cmd == "unpack":
        cmd_unpack(a.ufw, a.out_dir, a.key)
    elif a.cmd == "pack":
        cmd_pack(a.orig_ufw, a.in_dir, a.out_ufw, a.key)
    elif a.cmd == "replace-gif":
        cmd_replace_gif(a.orig_ufw, a.slot, a.new_gif, a.out_ufw, a.key)
    elif a.cmd == "rename-ble":
        cmd_rename_ble(a.orig_ufw, a.prefix, a.out_ufw, a.key)


if __name__ == "__main__":
    main()
