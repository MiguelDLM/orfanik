#!/usr/bin/env python3
"""
BLE client for the `0x80F0` mem-read mod on AC635N (FA02 write / FA03 notify).
Reads arbitrary memory (XIP flash at 0x01e00000, SRAM at 0x00000000, MMIO).
Requires: pip install bleak
"""
import argparse
import asyncio
import struct
from pathlib import Path

from bleak import BleakClient, BleakScanner

UUID_FA02 = "0000fa02-0000-1000-8000-00805f9b34fb"
UUID_FA03 = "0000fa03-0000-1000-8000-00805f9b34fb"


async def run_read(target: str, addr: int, length: int, chunk: int, out: Path | None) -> None:
    device = None
    if ":" in target and len(target) == 17:
        device = await BleakScanner.find_device_by_address(target, timeout=10.0)
    else:
        devices = await BleakScanner.discover(timeout=6.0)
        for d in devices:
            if d.name and target.lower() in d.name.lower():
                device = d
                break

    if not device:
        raise SystemExit(f"Device '{target}' not found")

    print(f"[*] Connecting to {device.name} ({device.address})...")
    async with BleakClient(device) as client:
        try:
            await client._backend._acquire_mtu()
        except Exception:
            pass
        mtu = getattr(client, "mtu_size", 23)
        eff_chunk = min(chunk, max(16, mtu - 7), 240)
        print(f"[*] Connected (MTU={mtu}, chunk={eff_chunk} B)")

        q: asyncio.Queue[bytes] = asyncio.Queue()

        def on_notify(_sender: int, data: bytearray) -> None:
            if len(data) >= 4 and data[2] == 0xF0 and data[3] == 0x80:
                q.put_nowait(bytes(data[4:]))

        await client.start_notify(UUID_FA03, on_notify)

        buf = bytearray()
        cur = addr
        remaining = length
        while remaining > 0:
            n = min(eff_chunk, remaining)
            pkt = struct.pack("<HH", 10, 0x80F0) + struct.pack("<IH", cur, n)
            await client.write_gatt_char(UUID_FA02, pkt, response=False)
            resp = await asyncio.wait_for(q.get(), timeout=5.0)
            buf.extend(resp)
            cur += len(resp)
            remaining -= len(resp)
            if len(buf) % 4096 == 0 or remaining == 0:
                print(f"    read {len(buf)}/{length} B (0x{cur:08x})")

        await client.stop_notify(UUID_FA03)

    if out:
        out.write_bytes(buf)
        print(f"[+] Saved {len(buf)} B to {out}")
    else:
        for off in range(0, len(buf), 16):
            row = buf[off:off + 16]
            hx = " ".join(f"{b:02x}" for b in row)
            asc = "".join(chr(b) if 32 <= b < 127 else "." for b in row)
            print(f"0x{addr + off:08x}: {hx:<47}  {asc}")


def main() -> None:
    ap = argparse.ArgumentParser(description="Read memory from modded AC635N cap over BLE (0x80F0)")
    ap.add_argument("--device", default="LED_BLE_", help="BLE name prefix or MAC address")
    ap.add_argument("--addr", type=lambda s: int(s, 0), required=True, help="Start address (e.g. 0x01e00000)")
    ap.add_argument("--size", type=lambda s: int(s, 0), default=64, help="Bytes to read")
    ap.add_argument("--chunk", type=int, default=128, help="Max bytes per BLE notification (16..240)")
    ap.add_argument("--out", type=Path, help="Optional output file")
    args = ap.parse_args()
    asyncio.run(run_read(args.device, args.addr, args.size, args.chunk, args.out))


if __name__ == "__main__":
    main()
