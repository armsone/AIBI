#!/usr/bin/env python3
"""Check or update the marked aibiGate copies of packages/runtime/aibi-gate.js.

--check (default) only reads. --apply needs --from-sha256, the normalized hash of
the old copy, and writes nothing if any target fails the preflight.
"""

from __future__ import annotations

import argparse
import hashlib
import os
from pathlib import Path
import re
import stat
import sys
import tempfile
import textwrap
from typing import NamedTuple

from aibi_sync import SyncError, inside


PROJECT = Path(os.path.abspath(__file__)).parents[1]
CANONICAL = "packages/runtime/aibi-gate.js"
# Carries its own copy and looks the function up through JSContext; may be absent.
QA_TEST = ("Stargram", "StargramQA/Tests/StargramQATests.swift")
# Fixed allowlist of (sibling repository, path inside it). None is this project.
TARGETS = (
    (None, "packages/runtime/aibi-browser-runtime.js"),
    (None, "profiles/imanager/distribution/ios/ExternalAIBrowserView.swift"),
    (None, "profiles/imanager/distribution/android/ExternalAIScripts.kt"),
    (None, "profiles/mailtranslator/distribution/macos/aibi-browser-runtime.js"),
    ("HanTool", "Resources/aibi-browser-runtime.js"),
    ("HanTool", "BrowserModule/Sources/AssistantWebSession.swift"),
    ("Stargram", "iManagerAI/Features/Composer/ExternalAIBrowserView.swift"),
    ("Stargram-Android", "app/src/main/java/com/armsone/imanagerai/ui/externalai/ExternalAIScripts.kt"),
    QA_TEST,
)

# A marker is alone on its line. The line ending is never part of the match.
MARKER = re.compile(r"^[ \t]*// AIBI_GATE_(BEGIN|END)[ \t]*(?=\r?$)", re.MULTILINE)
COMMENT = re.compile(r"(?<!\S)(?://[^\n]*|/\*.*?\*/)", re.DOTALL)
DEFINITION = re.compile(r"\bfunction\s+aibiGate\b|\baibiGate\s*=(?!=)")
CALL = re.compile(r"\baibiGate\s*\(")
QA_CALL = re.compile(r'\baibiGate\s*\(|\bobjectForKeyedSubscript\(\s*"aibiGate"\s*\)')
FAILURES = (SyncError, OSError, UnicodeError, RuntimeError)


class Copy(NamedTuple):
    repo: str | None
    relative: str
    path: Path
    data: bytes
    mode: int
    start: int  # character offsets of the lines between the two marker lines
    end: int
    digest: str


def label(repo: str | None, relative: str) -> str:
    return f"../{repo}/{relative}" if repo else relative


def normalize(source: str) -> str:
    lines = [line.rstrip() for line in source.replace("\r\n", "\n").split("\n")]
    return textwrap.dedent("\n".join(lines)).strip("\n")


def digest_of(source: str) -> str:
    return hashlib.sha256(source.encode("utf-8")).hexdigest()


def safe_path(project: Path, repo: str | None, relative: str) -> Path:
    """Return the allowlisted path, refusing a symlink anywhere from the repository root down."""
    workspace = project.parent.resolve()
    root = workspace / (repo or project.name)
    if inside(root, relative, "target") != root / relative:
        raise SyncError("symlink or alias in path")
    return root / relative


def read_regular(path: Path) -> tuple[bytes, int]:
    info = path.lstat()
    if not stat.S_ISREG(info.st_mode) or info.st_nlink != 1:
        raise SyncError("not a regular file with a single link")
    return path.read_bytes(), stat.S_IMODE(info.st_mode)


def load_canonical(project: Path) -> str:
    data, _ = read_regular(safe_path(project, None, CANONICAL))
    source = normalize(data.decode("utf-8"))
    # Quotes, backslashes and dollars of these kinds would be reinterpreted by a host string literal.
    if (
        not source.startswith("function aibiGate(")
        or not source.endswith("}")
        or len(DEFINITION.findall(source)) != 1
        or any(token in source for token in ('"""', "\\", "$", "AIBI_GATE_"))
    ):
        raise SyncError("canonical file must hold only an embeddable aibiGate function")
    return source


def inspect(project: Path, repo: str | None, relative: str) -> Copy | None:
    """Validate one target. Returns None only when the optional QA copy does not exist."""
    optional = (repo, relative) == QA_TEST
    path = safe_path(project, repo, relative)
    if not path.exists():
        if optional:
            return None
        raise SyncError("missing file")
    data, mode = read_regular(path)
    text = data.decode("utf-8")
    if optional and not re.search(r"aibiGate|AIBI_GATE_|testAIBIGateOffline", text):
        return None

    markers = list(MARKER.finditer(text))
    if [marker[1] for marker in markers] != ["BEGIN", "END"]:
        raise SyncError("expected one standalone BEGIN/END marker pair")
    begin, finish = markers
    start = text.index("\n", begin.end()) + 1
    end = finish.start()
    block = text[start:end]
    outside = COMMENT.sub("", text[: begin.start()] + "\n" + text[finish.end() :])
    if len(DEFINITION.findall(COMMENT.sub("", block))) != 1 or DEFINITION.search(outside):
        raise SyncError("aibiGate must be defined exactly once, between the markers")
    if not (QA_CALL if optional else CALL).search(outside):
        raise SyncError("no aibiGate call outside the markers")
    return Copy(repo, relative, path, data, mode, start, end, digest_of(normalize(block)))


def render(copy: Copy, canonical: str) -> bytes:
    """Replace only the lines between the markers, keeping their indentation and line ending."""
    text = copy.data.decode("utf-8")
    old = text[copy.start : copy.end]
    eol = "\r\n" if old.endswith("\r\n") else "\n"
    indent = os.path.commonprefix(
        [re.match(r"[ \t]*", line)[0] for line in old.split("\n") if line.strip()]
    )
    new = "".join((indent + line if line else "") + eol for line in canonical.split("\n"))
    return (text[: copy.start] + new + text[copy.end :]).encode("utf-8")


def confirm_unchanged(project: Path, copy: Copy) -> None:
    if read_regular(safe_path(project, copy.repo, copy.relative)) != (copy.data, copy.mode):
        raise SyncError(f"changed since preflight: {label(copy.repo, copy.relative)}")


def replace_all(project: Path, copies: list[Copy], canonical: str) -> None:
    staged: list[tuple[Copy, Path]] = []
    try:
        for copy in copies:
            descriptor, name = tempfile.mkstemp(prefix=".gate-sync-", dir=copy.path.parent)
            staged.append((copy, Path(name)))
            with os.fdopen(descriptor, "wb") as handle:
                handle.write(render(copy, canonical))
                handle.flush()
                os.fchmod(handle.fileno(), copy.mode)
                os.fsync(handle.fileno())
        for copy, _ in staged:
            confirm_unchanged(project, copy)
        for copy, temporary in staged:
            confirm_unchanged(project, copy)
            os.replace(temporary, copy.path)
            print(f"{label(copy.repo, copy.relative)}: UPDATED")
    finally:
        for _, temporary in staged:
            temporary.unlink(missing_ok=True)


def main(argv: list[str] | None = None, project: Path = PROJECT) -> int:
    """`project` exists for tests only; the command line accepts no paths."""
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--check", action="store_true", help="read-only check (default)")
    action.add_argument("--apply", action="store_true", help="replace outdated copies")
    parser.add_argument("--from-sha256", metavar="HASH", help="normalized hash of the old copy")
    arguments = parser.parse_args(argv)
    old_digest = (arguments.from_sha256 or "").lower()
    if arguments.apply != (arguments.from_sha256 is not None):
        parser.error("--apply and --from-sha256 must be used together")
    if arguments.apply and not re.fullmatch(r"[0-9a-f]{64}", old_digest):
        parser.error("--from-sha256 must be 64 hexadecimal characters")

    try:
        canonical = load_canonical(project)
    except FAILURES as error:
        print(f"gate-sync: {CANONICAL}: {error}", file=sys.stderr)
        return 2
    wanted = digest_of(canonical)
    print(f"{CANONICAL}: CANONICAL sha256={wanted}")

    failed = False
    outdated: list[Copy] = []
    for repo, relative in TARGETS:
        name = label(repo, relative)
        try:
            copy = inspect(project, repo, relative)
        except FAILURES as error:
            failed = True
            print(f"{name}: ERROR {error}")
            continue
        if copy is None:
            print(f"{name}: SKIP optional QA copy not present")
        elif copy.digest == wanted:
            print(f"{name}: OK sha256={copy.digest}")
        else:
            outdated.append(copy)
            print(f"{name}: OUTDATED sha256={copy.digest}")

    if not arguments.apply:
        return 1 if failed or outdated else 0
    if failed or any(copy.digest != old_digest for copy in outdated):
        print("gate-sync: refused; nothing written (target error or unexpected old hash)", file=sys.stderr)
        return 1
    try:
        replace_all(project, outdated, canonical)
    except FAILURES as error:
        print(f"gate-sync: stopped; only files listed as UPDATED were written: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
