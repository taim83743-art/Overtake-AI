#!/usr/bin/env python3
"""
Inspects a failed Gradle build log, records exact error diagnostics into
build-diagnostics/repair-history.md, and applies safe, targeted repairs before
the next CI build attempt (bounded to 3 total attempts).
"""
import base64
import json
import os
import re
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

DIAG_DIR = Path("build-diagnostics")
DIAG_DIR.mkdir(parents=True, exist_ok=True)
HISTORY_FILE = DIAG_DIR / "repair-history.md"


def append_history(text: str) -> None:
    with HISTORY_FILE.open("a", encoding="utf-8") as fh:
        fh.write(text.rstrip() + "\n")


def extract_error_lines(log_text: str, limit: int = 80) -> list[str]:
    patterns = (
        r"^e: ",
        r"FAILURE:",
        r"ERROR:",
        r"Exception",
        r"Could not resolve",
        r"Could not find",
        r"Unresolved reference",
        r"Keystore file",
        r"SDK location not found",
        r"Failed to install the following Android SDK",
        r"Licence for package",
        r"License for package",
        r"OutOfMemoryError",
        r"Java heap space",
        r"Unsupported class file major version",
        r"requires Android Gradle plugin",
        r"minSdkVersion|compileSdk|checkDebugAarMetadata",
        r"Permission denied",
        r"google-services\.json",
    )
    compiled = re.compile("|".join(patterns))
    hits = [line.strip() for line in log_text.splitlines() if compiled.search(line)]
    # Deduplicate while preserving order
    seen = set()
    unique = []
    for h in hits:
        if h not in seen:
            seen.add(h)
            unique.append(h)
        if len(unique) >= limit:
            break
    return unique


def run_cmd(cmd: list[str]) -> bool:
    try:
        res = subprocess.run(cmd, check=False, capture_output=True, text=True, timeout=300)
        return res.returncode == 0
    except Exception:
        return False


def ensure_debug_keystore() -> str | None:
    keystore = Path("debug.keystore")
    if keystore.exists() and keystore.stat().st_size > 100:
        return None
    b64_path = Path("debug.keystore.base64")
    if b64_path.exists():
        raw = b64_path.read_text(encoding="utf-8").strip()
        if raw:
            try:
                keystore.write_bytes(base64.b64decode(raw))
                return "Decoded `debug.keystore.base64` into `debug.keystore`."
            except Exception as exc:
                append_history(f"- Warning: failed decoding debug.keystore.base64 ({exc})")
    if shutil.which("keytool"):
        ok = run_cmd([
            "keytool", "-genkeypair", "-v",
            "-keystore", "debug.keystore",
            "-storepass", "android",
            "-alias", "androiddebugkey",
            "-keypass", "android",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "10000",
            "-dname", "CN=Android Debug,O=Android,C=US",
        ])
        if ok:
            return "Generated missing `debug.keystore` with standard Android debug credentials."
    return None


def install_missing_sdk_package(log_text: str) -> str | None:
    sdk_root = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    if not sdk_root:
        return None
    sdkmanager = shutil.which("sdkmanager") or str(Path(sdk_root) / "cmdline-tools" / "latest" / "bin" / "sdkmanager")
    if not Path(sdkmanager).exists():
        return None

    # Accept all licenses automatically
    subprocess.run(f"yes | '{sdkmanager}' --licenses >/dev/null 2>&1 || true", shell=True, check=False)

    # Detect specific missing platform or build-tools from Gradle logs
    pkgs = set(re.findall(r"(platforms;android-[0-9A-Za-z._-]+|build-tools;[0-9.]+)", log_text))
    if not pkgs:
        # Check compileSdk mismatch wording
        m = re.search(r"android-(\d+)", log_text)
        if m:
            pkgs.add(f"platforms;android-{m.group(1)}")

    if not pkgs:
        return None

    installed = []
    for pkg in sorted(pkgs):
        if run_cmd([sdkmanager, pkg]):
            installed.append(pkg)
    if installed:
        return f"Installed missing Android SDK component(s): {', '.join(installed)}."
    return None


def bump_gradle_memory() -> str | None:
    props = Path("gradle.properties")
    if not props.exists():
        return None
    content = props.read_text(encoding="utf-8")
    if "Xmx4096m" in content or "Xmx5120m" in content:
        return None
    if "org.gradle.jvmargs=" in content:
        updated = re.sub(
            r"org\.gradle\.jvmargs=.*",
            "org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8",
            content,
        )
    else:
        updated = content.rstrip() + "\norg.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8\n"
    props.write_text(updated, encoding="utf-8")
    return "Increased Gradle JVM heap to `-Xmx4096m` and metaspace to `1024m`."


def write_local_properties() -> str | None:
    sdk_root = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or ""
    if not sdk_root:
        return None
    lp = Path("local.properties")
    lp.write_text(f"sdk.dir={sdk_root}\n", encoding="utf-8")
    return f"Created CI `local.properties` pointing to `{sdk_root}`."


def call_optional_ai_diagnosis(attempt: int, errors: list[str]) -> str | None:
    api_key = os.environ.get("REPAIR_API_KEY", "").strip()
    api_url = os.environ.get("REPAIR_API_URL", "").strip()
    if not api_key or not api_url:
        return None
    payload = json.dumps({"attempt": attempt, "errors": "\n".join(errors)[:6000]}).encode("utf-8")
    req = urllib.request.Request(
        api_url,
        data=payload,
        headers={
            "Authorization": f"Bearer {api_key}",
            "Content-Type": "application/json",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            body = resp.read().decode("utf-8", errors="replace")
        out_path = DIAG_DIR / f"attempt-{attempt}-ai-diagnosis.json"
        out_path.write_text(body, encoding="utf-8")
        return f"Saved optional AI diagnosis to `{out_path}`."
    except Exception as exc:
        return f"Optional AI diagnosis call failed ({exc})."


def main() -> int:
    if len(sys.argv) < 3:
        print("Usage: diagnose_and_repair.py <attempt> <log_file>")
        return 1

    attempt = int(sys.argv[1])
    log_path = Path(sys.argv[2])
    log_text = log_path.read_text(encoding="utf-8", errors="replace") if log_path.exists() else ""

    errors = extract_error_lines(log_text)
    (DIAG_DIR / f"attempt-{attempt}-errors.txt").write_text(
        "\n".join(errors) + "\n", encoding="utf-8"
    )

    append_history(f"\n### Attempt {attempt} Failure Diagnostics")
    if errors:
        for line in errors[:15]:
            append_history(f"- `{line[:200]}`")
    else:
        append_history("- No structured error signature matched; inspect full log artifact.")

    actions: list[str] = []
    extra_gradle_flags: list[str] = []

    if "Permission denied" in log_text and Path("gradlew").exists():
        Path("gradlew").chmod(0o755)
        actions.append("Made `./gradlew` executable (`chmod +x`).")

    if "Keystore file" in log_text or "debug.keystore" in log_text:
        res = ensure_debug_keystore()
        if res:
            actions.append(res)

    if "SDK location not found" in log_text or "ANDROID_HOME" in log_text:
        res = write_local_properties()
        if res:
            actions.append(res)

    if any(k in log_text for k in ("Failed to install", "License for package", "Licence for package", "Could not determine the dependencies", "platforms;android-")):
        res = install_missing_sdk_package(log_text)
        if res:
            actions.append(res)

    if "OutOfMemoryError" in log_text or "Java heap space" in log_text or "GC overhead" in log_text:
        res = bump_gradle_memory()
        if res:
            actions.append(res)
            extra_gradle_flags.append("--no-daemon")

    if any(k in log_text for k in ("Could not resolve", "Could not GET", "Read timed out", "Connection reset", "corrupted", "transform")):
        extra_gradle_flags.append("--refresh-dependencies")
        actions.append("Scheduled next attempt with `--refresh-dependencies` to clear stale dependency cache.")

    if not actions:
        # Proactively verify keystore & SDK path on first repair pass anyway
        ks = ensure_debug_keystore()
        if ks:
            actions.append(ks)
        ai_note = call_optional_ai_diagnosis(attempt, errors)
        if ai_note:
            actions.append(ai_note)

    if actions:
        append_history("\n**Applied Repairs:**")
        for act in actions:
            append_history(f"- {act}")
    else:
        append_history("\n**Applied Repairs:** None matched safely. Manual review of compiler error log is needed (or set `REPAIR_API_KEY` + `REPAIR_API_URL` secrets).")

    # Write extra flags for next Gradle attempt
    (DIAG_DIR / "next-flags.txt").write_text(" ".join(extra_gradle_flags), encoding="utf-8")

    print("\n".join(actions) if actions else "No deterministic repair matched.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
