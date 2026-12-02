import io
import re
import subprocess
import sys
import zipfile
from pathlib import PurePosixPath

DENIED_NAMES = {
    "local.properties", "secrets.properties", ".env"
}
DENIED_SUFFIXES = {
    ".jks", ".keystore", ".pem", ".p12", ".pfx",
    ".key", ".mobileprovision", ".apk", ".aab",
    ".dex", ".class", ".jar", ".zip", ".log",
    ".pyc", ".pyo", ".sqlite", ".db", ".realm",
    ".bak", ".backup"
}
SECRET_PATTERNS = [
    ("credencial atribuída", rb"""(?i)\b(password|passwd|pwd|secret|token|api[_-]?key|client[_-]?secret|private[_-]?key)\b\s*[:=]\s*["']?[A-Za-z0-9_./+=-]{8,}"""),
    ("token GitHub", rb"\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})\b"),
    ("chave AWS", rb"\bAKIA[0-9A-Z]{16}\b"),
    ("chave privada", rb"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----"),
    ("token Bearer", rb"(?i)\bBearer\s+[A-Za-z0-9._~+/-]{16,}"),
    ("credenciais em URL", rb"https?://[^/\s:@]+:[^/\s@]+@"),
    ("token JWT", rb"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{8,}\b"),
    ("chave Google", rb"\bAIza[0-9A-Za-z_-]{30,}\b"),
    ("token Slack", rb"\bxox[baprs]-[A-Za-z0-9-]{10,}\b"),
]

result = subprocess.run(
    ["git", "ls-files", "--stage", "-z"],
    stdout=subprocess.PIPE, check=True
)

blocked = []

for entry in result.stdout.split(b"\0"):
    if not entry:
        continue

    header, raw_path = entry.split(b"\t", 1)
    mode, oid, stage = header.decode().split()
    name = raw_path.decode("utf-8", "surrogateescape")
    path = PurePosixPath(name)
    lower = path.name.lower()

    if stage != "0":
        blocked.append((name, "entrada Git em conflito"))
        continue

    if mode == "120000":
        blocked.append((name, "ligação simbólica"))
        continue

    if mode not in {"100644", "100755"}:
        blocked.append((name, "tipo de ficheiro não autorizado"))
        continue

    if (
        lower in DENIED_NAMES
        or lower.startswith(".env.")
        or (path.suffix.lower() in DENIED_SUFFIXES and name != "gradle/wrapper/gradle-wrapper.jar")
        or re.search(
            r"(^|[._-])(secret|secrets|credential|credentials|password|passwd|token)([._-]|$)",
            lower
        )
        or any(part.lower() in {
            ".ssh", ".config", ".gradle", "build", "downloads"
        } for part in path.parts)
    ):
        blocked.append((name, "nome ou localização privada"))
        continue

    data = subprocess.run(
        ["git", "cat-file", "blob", oid],
        stdout=subprocess.PIPE, check=True
    ).stdout

    if len(data) > 2 * 1024 * 1024:
        blocked.append((name, "ficheiro superior a 2 MB"))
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

    for description, expression in SECRET_PATTERNS:
        match = re.search(expression, data)
        if match:
            line = data[:match.start()].count(b"\n") + 1
            blocked.append((name, f"{description}, linha {line}"))
            break

if blocked:
    print("ENVIO BLOQUEADO — revisão necessária:")
    for name, reason in blocked:
        print(f"  {name}: {reason}")
    sys.exit(2)

print("ÍNDICE DO GIT: verificação aprovada.")
