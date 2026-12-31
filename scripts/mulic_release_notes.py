#!/usr/bin/env python3
"""Generate clean plain-English, platform-grouped release notes for Mulic."""

import re
import subprocess
import sys


def main() -> None:
    prev_tag = sys.argv[1] if len(sys.argv) > 1 else ""
    args = ["git", "log", "--no-merges", "--pretty=format:%H%x1f%s"]
    if prev_tag:
        args.append(f"{prev_tag}..HEAD")
    else:
        args.extend(["-n", "10"])

    raw = subprocess.check_output(args, text=True).strip()
    skip_prefix = re.compile(r"^(docs|chore|ci|style|test|build)(\([^)]*\))?:\s*", re.I)
    conv_prefix = re.compile(r"^(feat|fix|perf|refactor)(\([^)]*\))?:\s*", re.I)

    both, android, windows = [], [], []
    seen = set()

    for line in raw.splitlines():
        if "\x1f" not in line:
            continue
        sha, subject = line.split("\x1f", 1)
        subject = subject.strip()
        if skip_prefix.match(subject):
            continue
        files = subprocess.check_output(
            ["git", "diff-tree", "--no-commit-id", "--name-only", "-r", sha],
            text=True,
        ).splitlines()
        has_android = any(f.startswith("androidApp/") for f in files)
        has_desktop = any(
            f.startswith("desktopApp/") or f == "scripts/mulic-installer.iss"
            for f in files
        )
        has_shared = any(f.startswith("shared/") for f in files)
        if not (has_android or has_desktop or has_shared):
            continue

        clean = conv_prefix.sub("", subject).strip()
        clean = re.sub(r"\s*\(#\d+\)\s*$", "", clean).strip()
        if not clean:
            continue
        clean = clean[0].upper() + clean[1:]
        if clean.lower() in seen:
            continue
        seen.add(clean.lower())

        if has_shared or (has_android and has_desktop):
            both.append(f"- {clean}")
        elif has_android:
            android.append(f"- {clean}")
        elif has_desktop:
            windows.append(f"- {clean}")

    if both or android or windows:
        if both:
            print("### Both\n")
            print("\n".join(both))
            print()
        if android:
            print("### Android\n")
            print("\n".join(android))
            print()
        if windows:
            print("### Windows\n")
            print("\n".join(windows))
    else:
        print("Maintenance and stability improvements.")


if __name__ == "__main__":
    main()
