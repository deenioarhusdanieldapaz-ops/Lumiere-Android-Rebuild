#!/usr/bin/env bash
set -Eeuo pipefail

cd "$(dirname "$0")"
ROOT="$(pwd)"
REPO="deenioarhusdanieldapaz-ops/Lumiere-Android-Rebuild"
BRANCH="fase3-bloco6-etapa1"
WORKFLOW="android-ci.yml"
GRADLE_VERSION="9.5.0"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

fail() {
    echo
    echo "INTERROMPIDO: $1"
    exit 1
}

confirm() {
    local answer
    read -r -p "$1 (s/N): " answer
    [[ "$answer" =~ ^[sS]$ ]] || fail "Operação cancelada."
}

for cmd in git gh python3; do
    command -v "$cmd" >/dev/null || fail "$cmd não está instalado."
done

gh auth status >/dev/null 2>&1 || fail "Autenticação GitHub inválida."
[ "$(git branch --show-current)" = "$BRANCH" ] || fail "Branch incorreta."

REMOTE="$(git remote get-url origin 2>/dev/null || true)"
[ "$REMOTE" = "https://github.com/$REPO.git" ] || fail "Repositório remoto incorreto."

if ! git diff --cached --quiet; then
    fail "O índice contém alterações preparadas manualmente."
fi

git config user.name >/dev/null || fail "Falta configurar git user.name."
git config user.email >/dev/null || fail "Falta configurar git user.email."

gh auth setup-git

publish_commit() {
    local list="$TMP/files"
    local -a files

    python3 scripts/safe_publish.py > "$list" ||
        fail "Verificação de ficheiros suspeitos falhou."

    mapfile -d '' files < "$list"
    [ "${#files[@]}" -gt 0 ] || return 1

    git add -- "${files[@]}"

    python3 scripts/check_staged.py ||
        fail "Verificação do conteúdo preparado falhou."

    git -c core.whitespace=cr-at-eol diff --cached --check ||
        fail "Foram encontrados problemas no diff."

    if git diff --cached --quiet; then
        return 1
    fi

    echo
    echo "Ficheiros preparados:"
    git diff --cached --stat
    confirm "Autorizas este commit e respetivo envio?"

    git commit -m "chore: update Lumiere Android foundation"
}

push_pending() {
    git fetch origin "$BRANCH" >/dev/null 2>&1 || true

    if git show-ref --verify --quiet refs/remotes/origin/"$BRANCH"; then
        git merge-base --is-ancestor "origin/$BRANCH" HEAD ||
            fail "O remoto avançou ou divergiu. Não será feito force push."

        if [ "$(git rev-parse HEAD)" = "$(git rev-parse "origin/$BRANCH")" ]; then
            return 1
        fi
    fi

    confirm "Autorizas publicar o commit $(git rev-parse --short HEAD)?"

    git push -u origin "$BRANCH"
}

wait_run() {
    local sha="$1"
    local id=""

    echo "A aguardar GitHub Actions para $sha..." >&2

    for attempt in $(seq 1 60); do
        id="$(gh run list \
            --repo "$REPO" \
            --workflow "$WORKFLOW" \
            --branch "$BRANCH" \
            --limit 20 \
            --json databaseId,headSha,event \
            --jq ".[] | select(.headSha == \"$sha\" and .event == \"push\") | .databaseId" \
            | head -1)"

        [ -n "$id" ] && break
        sleep 5
    done

    [ -n "$id" ] || fail "Execução correspondente não encontrada."
    echo "$id"
}

show_failure() {
    local id="$1"
    local log="$ROOT/build-logs/run-$id.log"

    mkdir -p "$ROOT/build-logs"
    gh run view "$id" --repo "$REPO" --log-failed > "$log" 2>&1 || true

    echo "A execução falhou. Logs guardados em:"
    echo "$log"
    echo "https://github.com/$REPO/actions/runs/$id"
}

watch_run() {
    local id="$1"
    if gh run watch "$id" --repo "$REPO" --exit-status; then
        return 0
    fi
    return 1
}

download_wrapper() {
    local id="$1"
    local dir="$TMP/wrapper"

    mkdir -p "$dir"

    gh run download "$id" \
        --repo "$REPO" \
        --name gradle-wrapper-bootstrap \
        --dir "$dir" ||
        fail "Wrapper não foi disponibilizado pelo GitHub Actions."

    python3 - "$dir" "$GRADLE_VERSION" <<'PY'
import sys
import zipfile
from pathlib import Path

root = Path(sys.argv[1])
version = sys.argv[2]

expected = {
    "gradlew",
    "gradlew.bat",
    "gradle/wrapper/gradle-wrapper.jar",
    "gradle/wrapper/gradle-wrapper.properties",
}

actual = {p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file()}

if actual != expected:
    raise SystemExit("Artefacto recusado: conteúdo inesperado ou incompleto.")

for name in expected:
    if (root / name).is_symlink():
        raise SystemExit("Artefacto recusado: ligação simbólica.")

jar = root / "gradle/wrapper/gradle-wrapper.jar"

if jar.stat().st_size > 1024 * 1024:
    raise SystemExit("Wrapper JAR demasiado grande.")

try:
    with zipfile.ZipFile(jar) as z:
        if "org/gradle/wrapper/GradleWrapperMain.class" not in z.namelist():
            raise SystemExit("Classe principal do Wrapper ausente.")
        if z.testzip() is not None:
            raise SystemExit("Wrapper JAR corrompido.")
except zipfile.BadZipFile:
    raise SystemExit("Wrapper JAR inválido.")

props = (root / "gradle/wrapper/gradle-wrapper.properties").read_text()
expected_url = f"https\\://services.gradle.org/distributions/gradle-{version}-bin.zip"

if expected_url not in props:
    raise SystemExit("Versão ou origem do Gradle Wrapper inesperada.")

for name in ("gradlew", "gradlew.bat"):
    data = (root / name).read_bytes()
    if not data.startswith(b"#!") and name == "gradlew":
        raise SystemExit("Script gradlew inválido.")
    if b"\0" in data:
        raise SystemExit("Script Wrapper contém dados binários.")

print("Wrapper validado: quatro ficheiros esperados.")
PY

    cp "$dir/gradlew" "$ROOT/gradlew"
    cp "$dir/gradlew.bat" "$ROOT/gradlew.bat"
    mkdir -p "$ROOT/gradle/wrapper"
    cp "$dir/gradle/wrapper/"* "$ROOT/gradle/wrapper/"
    chmod +x "$ROOT/gradlew"
}

download_apk() {
    local id="$1"
    local dest="$HOME/storage/downloads/Lumiere"
    local staging
    local -a apks

    mkdir -p "$dest"
    staging="$(mktemp -d "$dest/.apk-download.XXXXXX")"

    if ! gh run download "$id" \
        --repo "$REPO" \
        --name lumiere-debug-apk \
        --dir "$staging"; then
        rm -rf "$staging"
        fail "Não foi possível descarregar o APK. O APK anterior foi preservado."
    fi

    mapfile -d '' apks < <(
        find "$staging" -type f -name "*.apk" -size +0c -print0
    )

    if [ "${#apks[@]}" -ne 1 ]; then
        rm -rf "$staging"
        fail "O artefacto não contém exatamente um APK válido. O APK anterior foi preservado."
    fi

    if ! mv -f -- "${apks[0]}" "$dest/app-debug.apk"; then
        rm -rf "$staging"
        fail "Não foi possível substituir o APK anterior."
    fi

    rm -rf "$staging"

    [ -s "$dest/app-debug.apk" ] ||
        fail "O APK final não passou na verificação de tamanho."

    echo "APK atualizado com sucesso:"
    ls -lh "$dest/app-debug.apk"
}

echo "LUMIÈRE — ATUALIZAÇÃO CONTROLADA"

if ! git rev-parse --verify HEAD >/dev/null 2>&1; then
    publish_commit || fail "Não existem ficheiros para o primeiro commit."
else
    # Deteta alterações rastreadas e ficheiros novos (untracked).
    if [ -n "$(git status --porcelain --untracked-files=all)" ]; then
        publish_commit || true
    fi
fi

push_pending || {
    echo "Não há commit novo para publicar."
    fail "Nenhum envio novo foi realizado."
}

COMMIT="$(git rev-parse HEAD)"
RUN="$(wait_run "$COMMIT")"

RUN_OK=0
watch_run "$RUN" && RUN_OK=1 || true

echo "A obter Wrapper da primeira execução..."
download_wrapper "$RUN"

if publish_commit; then
    push_pending || fail "Não foi possível publicar o Wrapper."

    COMMIT="$(git rev-parse HEAD)"
    RUN="$(wait_run "$COMMIT")"

    RUN_OK=0
    watch_run "$RUN" && RUN_OK=1 || true
fi

echo
if [ "$RUN_OK" -eq 1 ]; then
    echo "CI aprovado. A descarregar APK..."
    download_apk "$RUN"
    echo "SUCESSO: https://github.com/$REPO/actions/runs/$RUN"
else
    show_failure "$RUN"
    exit 1
fi
