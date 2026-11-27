#!/usr/bin/env python3
"""Fetch the pinned official models at build time, never on the phone."""
import hashlib
from pathlib import Path
import urllib.request

ROOT = Path(__file__).resolve().parents[1] / "app/src/main/assets"
MODELS = [
    (
        "https://alphacephei.com/vosk/models/vosk-model-small-nl-0.22.zip",
        "039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a",
        ROOT / "vosk-model-small-nl-0.22.zip",
    ),
    (
        "https://alphacephei.com/vosk/models/vosk-model-spk-0.4.zip",
        "a74d8f51144484813e16af689bb0f916b7a111e2347f467c4933c1166097b5a7",
        ROOT / "vosk-model-spk-0.4.zip",
    ),
]


def ensure_model(url: str, sha256: str, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists() and hashlib.sha256(dest.read_bytes()).hexdigest() == sha256:
        print(f"Verified {dest} ({dest.stat().st_size} bytes)")
        return
    temporary = dest.with_suffix(".download")
    try:
        urllib.request.urlretrieve(url, temporary)
        if hashlib.sha256(temporary.read_bytes()).hexdigest() != sha256:
            raise RuntimeError(f"Official model checksum differs for {dest.name}; refusing to bundle")
        temporary.replace(dest)
        print(f"Downloaded and verified {dest} ({dest.stat().st_size} bytes)")
    finally:
        temporary.unlink(missing_ok=True)


def main():
    for url, sha256, dest in MODELS:
        ensure_model(url, sha256, dest)


if __name__ == "__main__":
    main()
