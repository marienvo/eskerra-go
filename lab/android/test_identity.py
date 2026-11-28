import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time
import unittest

from identity import owned_listener, transport_id


class TransportTests(unittest.TestCase):
    def test_selects_only_the_exact_online_lab_serial(self):
        listing = ("List of devices attached\n"
                   "phone-123 device transport_id:1\n"
                   "emulator-5554 device transport_id:2\n"
                   "emulator-5580 device transport_id:3\n")
        self.assertEqual(transport_id(listing, "emulator-5580"), "3")

    def test_rejects_missing_offline_unauthorized_and_duplicate_lab(self):
        other = "phone-123 device transport_id:1\nemulator-5554 device transport_id:2\n"
        for entry in ("", "emulator-5580 offline transport_id:3",
                      "emulator-5580 unauthorized transport_id:3", "emulator-5580 device",
                      "emulator-5580 device transport_id:3\nemulator-5580 device transport_id:4"):
            with self.subTest(entry=entry), self.assertRaises(RuntimeError):
                transport_id(other + entry, "emulator-5580")

    def test_rejects_physical_serial_even_when_requested(self):
        with self.assertRaises(RuntimeError):
            transport_id("phone-123 device transport_id:1", "phone-123")


class HostIdentityTests(unittest.TestCase):
    def test_requires_exact_console_owner_disk_and_port(self):
        with tempfile.TemporaryDirectory() as directory, socket.socket() as listener:
            disk = Path(directory)
            listener.bind(("127.0.0.1", 0))
            listener.listen()
            port = listener.getsockname()[1]
            process = subprocess.Popen(["qemu-system-test", "-c", "import time; time.sleep(60)",
                                        "-datadir", str(disk)], executable=sys.executable,
                                       pass_fds=[listener.fileno()])
            try:
                # Wait for exec to replace the forked process's command line.
                for _ in range(50):
                    if owned_listener(process.pid, port, disk):
                        break
                    time.sleep(0.01)
                self.assertTrue(owned_listener(process.pid, port, disk))
                self.assertFalse(owned_listener(process.pid, port, disk / "another-avd"))
                self.assertFalse(owned_listener(os.getpid(), port, disk))
            finally:
                process.terminate()
                process.wait()
