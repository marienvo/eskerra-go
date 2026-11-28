"""Linux host and ADB identity checks for the dedicated emulator."""
from pathlib import Path


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def owned_listener(pid, port, datadir):
    """Match the exact console listener to the recorded QEMU process and disk."""
    process = Path(f"/proc/{pid}")
    try:
        args = (process / "cmdline").read_bytes().decode().split("\0")
        if not Path(args[0]).name.startswith("qemu-system-"):
            return False
        index = args.index("-datadir")
        if args[index + 1] != str(datadir):
            return False
        sockets = set()
        for fd in (process / "fd").iterdir():
            try:
                sockets.add(fd.readlink().name)
            except FileNotFoundError:
                continue
        address = f"0100007F:{port:04X}"
        for line in Path("/proc/net/tcp").read_text().splitlines()[1:]:
            fields = line.split()
            if fields[1] == address and fields[3] == "0A" and f"socket:[{fields[9]}]" in sockets:
                return True
    except (OSError, ValueError, IndexError):
        pass
    return False


def transport_id(listing, serial):
    require(serial.startswith("emulator-"), "Expected an emulator serial")
    matches = [line.split() for line in listing.splitlines() if line.split()[:1] == [serial]]
    require(len(matches) == 1 and matches[0][1:2] == ["device"], f"{serial} is not online")
    ids = [item.removeprefix("transport_id:") for item in matches[0] if item.startswith("transport_id:")]
    require(len(ids) == 1 and ids[0].isascii() and ids[0].isdigit(), "Missing ADB transport ID")
    return ids[0]
