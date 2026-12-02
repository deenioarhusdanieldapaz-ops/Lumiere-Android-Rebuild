#!/usr/bin/env python3
import os
import io
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path.cwd()

DENIED_DIRS = {
    ".git", ".gradle", ".idea", "__pycache__", "build",
    "downloads", "build-logs", ".config"
}
DENIED_NAMES = {
    "local.properties", "secrets.properties",
    ".env"
}
DENIED_SUFFIXES = {
    ".jks", ".keystore", ".pem", ".p12", ".pfx",
    ".key", ".mobileprovision", ".apk", ".aab",
    ".dex", ".class", ".jar", ".zip", ".log", ".pyc", ".pyo",
    ".sqlite", ".db", ".realm", ".bak", ".backup"
}

SECRET_PATTERNS = [
    ("credencial atribuída", re.compile(
        rb"""(?i)\b(password|passwd|pwd|secret|token|api[_-]?key|client[_-]?secret|private[_-]?key)\b\s*[:=]\s*["']?[A-Za-z0-9_./+=-]{8,}"""
    )),
    ("token GitHub", re.compile(rb"\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|ghp_[A-Za-z0-9]{20,})\b")),
    ("chave AWS", re.compile(rb"\bAKIA[0-9A-Z]{16}\b")),
    ("chave privada", re.compile(rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----")),
    ("token Bearer", re.compile(rb"(?i)\bBearer\s+[A-Za-z0-9._~+/-]{16,}")),
    ("credenciais em URL", re.compile(rb"https?://[^/\s:@]+:[^/\s@]+@")),
    ("token JWT", re.compile(rb"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{8,}\b")),
    ("chave Google", re.compile(rb"\bAIza[0-9A-Za-z_-]{30,}\b")),
    ("token Slack", re.compile(rb"\bxox[baprs]-[A-Za-z0-9-]{10,}\b")),
]

result = subprocess.run(
    ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z"],
    stdout=subprocess.PIPE, check=True
)

candidates = sorted(set(
    item.decode("utf-8", "surrogateescape")
    for item in result.stdout.split(b"\0") if item
))

approved = []
blocked = []

for name in candidates:
    path = Path(name)
    lower_name = path.name.lower()
    parts = {part.lower() for part in path.parts}

    denied = (
        bool(parts & DENIED_DIRS)
        or lower_name in DENIED_NAMES
        or lower_name.startswith(".env.")
        or (path.suffix.lower() in DENIED_SUFFIXES and name != "gradle/wrapper/gradle-wrapper.jar")
        or bool(re.search(
            r"(^|[._-])(secret|secrets|credential|credentials|password|passwd|token)([._-]|$)",
            lower_name
        ))
    )

    if denied:
        print(f"EXCLUÍDO: {name}", file=sys.stderr)
        continue

    if path.is_symlink():
        blocked.append((name, "ligação simbólica não autorizada"))
        continue

    if not path.exists():
        approved.append(name)
        continue

    if not path.is_file():
        continue

    try:
        data = path.read_bytes()
    except Exception:
        blocked.append((name, "não foi possível ler o ficheiro"))
        continue

    if len(data) > 2 * 1024 * 1024:
        blocked.append((name, "ficheiro maior que 2 MB; exige revisão"))
        continue

    if name == "gradle/wrapper/gradle-wrapper.jar":
        valid_wrapper = False
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                entries = archive.infolist()
                valid_wrapper = (
                    len(data) <= 1024 * 1024
                    and len(entries) <= 200
                    and sum(item.file_size for item in entries) <= 8 * 1024 * 1024
                    and "org/gradle/wrapper/GradleWrapperMain.class" in archive.namelist()
                    and archive.testzip() is None
                )
        except (zipfile.BadZipFile, OSError):
            valid_wrapper = False

        if not valid_wrapper:
            blocked.append((name, "Gradle Wrapper JAR inválido"))
            continue
        continue

    if b"\0" in data:
        blocked.append((name, "conteúdo binário não autorizado"))
        continue

    for description, pattern in SECRET_PATTERNS:
        match = pattern.search(data)
        if match:
            line = data[:match.start()].count(b"\n") + 1
            blocked.append((name, f"{description}, linha {line}"))
            break
    else:
        approved.append(name)

if blocked:
    print("\nENVIO BLOQUEADO — foram encontrados itens que exigem revisão:", file=sys.stderr)
    for name, reason in blocked:
        print(f"  {name}: {reason}", file=sys.stderr)
    sys.exit(2)

for name in approved:
    sys.stdout.buffer.write(os.fsencode(name) + b"\0")
