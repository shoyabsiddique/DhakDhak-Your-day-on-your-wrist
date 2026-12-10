"""NOT WORKING YET: the watch asks for the first block and then stops.

Send a raw RGB565 picture (240x240, then its 140x140 thumbnail) to the watch as the photo face's background.

    python upload_background.py <watch address> sunset.bin

Needs bleak. Close any phone app that is connected to the watch first.
"""
import asyncio, struct, sys
from types import SimpleNamespace
from bleak import BleakClient
from bleak.backends.device import BLEDevice

CHUNK = 244
START = bytes.fromhex("feea20096e")  # 0x6E: background transfer
uuid = lambda s: f"0000{s}-0000-1000-8000-00805f9b34fb"


def crc16(data, crc=0xFEEA):
    for byte in data:
        crc ^= byte << 8
        for _ in range(8):
            crc = ((crc << 1) ^ 0x1021 if crc & 0x8000 else crc << 1) & 0xFFFF
    return crc


async def main(address, path):
    data = open(path, "rb").read()
    assert len(data) == (240 * 240 + 140 * 140) * 2, "need the 240x240 picture followed by its 140x140 thumbnail"
    adv = SimpleNamespace(bluetooth_address=int(address.replace(":", ""), 16), bluetooth_address_type=0)
    device = BLEDevice(address, "watch", SimpleNamespace(adv=adv, scan=None))
    queue = asyncio.Queue()
    async with BleakClient(device, winrt={"use_cached_services": False}) as client:
        if not client.services.get_characteristic(uuid("fee6")):
            sys.exit("file characteristic not available, nothing sent")
        await client.start_notify(uuid("fee3"), lambda _, d: queue.put_nowait(bytes(d)))
        await asyncio.sleep(2)  # let the link settle on its packet size
        if client.mtu_size < CHUNK + 3:
            sys.exit(f"packet size too small ({client.mtu_size}), nothing sent")
        send = lambda b: client.write_gatt_char(uuid("fee2"), b, response=False)
        cancel = START + b"\xff\xff\xff\xff"
        await send(START + struct.pack(">I", len(data)))
        sent = 0
        while True:
            try:
                d = await asyncio.wait_for(queue.get(), 20)
            except asyncio.TimeoutError:
                await send(cancel)
                sys.exit(f"stalled after {sent} blocks; transfer cancelled")
            if d[:5] == bytes.fromhex("feea20076e"):
                n = int.from_bytes(d[5:7], "big")
                await client.write_gatt_char(uuid("fee6"), data[n * CHUNK:(n + 1) * CHUNK], response=False)
                sent += 1
                if n % 50 == 0:
                    print("block", n, flush=True)
            elif d[:7] == START + b"\xff\xff":
                theirs, ours = int.from_bytes(d[7:9], "big"), crc16(data)
                if theirs != ours:
                    await send(cancel)
                    sys.exit(f"checksum mismatch: watch {theirs:04x}, ours {ours:04x}")
                await send(START + bytes(4))  # accept
                print(f"done: {sent} blocks, checksum {ours:04x} matches")
                break
            else:
                print("other", d.hex())
        await asyncio.sleep(2)
        await send(bytes.fromhex("feea100529"))  # which face is showing
        try:
            while True:
                print("after", (await asyncio.wait_for(queue.get(), 4)).hex())
        except asyncio.TimeoutError:
            pass


asyncio.run(main(sys.argv[1], sys.argv[2]))
