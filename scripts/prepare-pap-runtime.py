#!/usr/bin/env python3
"""Fetch the pinned official Android runtime; never invoked implicitly by Gradle."""
import hashlib
from pathlib import Path
import urllib.request

URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar"
SHA256 = "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"
SIZE = 52411426

def main():
    target = Path(__file__).resolve().parents[1] / "app/libs/sherpa-onnx-2.0.3.aar"
    target.parent.mkdir(parents=True, exist_ok=True)
    stage = target.with_suffix(".download")
    try:
        digest = hashlib.sha256()
        count = 0
        with urllib.request.urlopen(URL, timeout=60) as response, stage.open("wb") as output:
            if not response.url.startswith("https://"):
                raise RuntimeError("HTTPS required")
            while chunk := response.read(65536):
                count += len(chunk)
                if count > SIZE:
                    raise RuntimeError("Runtime exceeds pinned size")
                digest.update(chunk)
                output.write(chunk)
        if count != SIZE or digest.hexdigest() != SHA256:
            raise RuntimeError("Runtime checksum mismatch")
        stage.replace(target)
        print(f"Verified {target}: {count} bytes, SHA-256 {SHA256}")
    finally:
        stage.unlink(missing_ok=True)

if __name__ == "__main__":
    main()
