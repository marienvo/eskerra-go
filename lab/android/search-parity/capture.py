#!/usr/bin/env python3
"""Generate the desktop reference and decode Android instrumentation reports."""
import argparse
import base64
import gzip
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
FIXTURE = ROOT / "app/src/androidTest/assets/search-parity.json"


def create_vault(vault, fixture):
    def write(path, body):
        file = vault / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(body)

    (vault / ".eskerra").mkdir(parents=True)
    for path, body in fixture["notes"].items():
        write(path, body.encode("utf-8"))
    write(fixture["oversizePath"], b"x" * fixture["oversizeBytes"])
    write(fixture["invalidUtf8Path"], b"\xff\xfe")
    bulk = fixture["bulk"]
    body = (bulk["firstLine"] + bulk["line"] * bulk["repetitions"]).encode("utf-8")
    for index in range(bulk["count"]):
        write(f"Bulk/Note {index:03}.md", body)


def capture_desktop(binary):
    fixture = json.loads(FIXTURE.read_text())
    with tempfile.TemporaryDirectory(prefix="eskerra-search-parity-") as temp:
        vault = Path(temp) / "vault"
        create_vault(vault, fixture)
        env = dict(os.environ, XDG_DATA_HOME=str(Path(temp) / "data"))
        subprocess.run([binary, "rebuild", "--vault", vault], env=env, check=True, capture_output=True)
        results = {}
        for key, query in fixture["queries"].items():
            process = subprocess.run(
                [binary, "query", "--vault", vault, "--q", query, "--limit", "200"],
                env=env, capture_output=True, text=True,
            )
            response = json.loads(process.stdout)
            if response.get("ok"):
                results[key] = response["notes"]
            elif "syntax" in response.get("error", {}).get("message", "").lower():
                # The desktop Tauri command maps query-parser errors to an empty list.
                results[key] = []
            else:
                raise RuntimeError(response)
        return {"engine": "desktop", "results": results}


def decode_android(path):
    pattern = r"^INSTRUMENTATION_STATUS: searchParity=(\d+)/(\d+):([\w+/=]+)$"
    chunks = re.findall(pattern, path.read_text(), flags=re.MULTILINE)
    indices = [int(index) for index, _, _ in chunks]
    if not chunks or indices != list(range(len(chunks))) or any(int(total) != len(chunks) for _, total, _ in chunks):
        raise ValueError(f"Missing or incomplete parity report in {path}")
    return json.loads(gzip.decompress(base64.b64decode("".join(chunk for _, _, chunk in chunks))))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    choices = parser.add_subparsers(dest="command", required=True)
    choices.add_parser("desktop").add_argument("binary", type=Path)
    choices.add_parser("android").add_argument("instrumentation", type=Path)
    args = parser.parse_args()
    if args.command == "desktop":
        report = capture_desktop(args.binary.resolve())
    else:
        report = decode_android(args.instrumentation)
    print(json.dumps(report, ensure_ascii=False))


if __name__ == "__main__":
    main()
