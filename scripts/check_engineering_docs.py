#!/usr/bin/env python3

from pathlib import Path
import re
import sys
import tomllib

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs" / "engineering"

REQUIRED_FILES = [
    "README.md",
    "CODE_STANDARDS.md",
    "DEPENDENCY_POLICY.md",
    "DEPENDENCY_CATALOG.md",
    "templates/ADR_TEMPLATE.md",
    "templates/MODULE_TEMPLATE.md",
    "templates/SESSION_HANDOFF_TEMPLATE.md",
    "ADR-001-arquitetura-fundamental.md",
    "SESSION_HANDOFF_2026-12-02.md",
]

VERSION_ROWS = {
    "Android Gradle Plugin": "agp",
    "Kotlin": "kotlin",
    "Compose BOM": "composeBom",
    "Navigation Compose": "navigation",
    "Room": "room",
    "KSP": "ksp",
    "Activity Compose": "activityCompose",
    "Lifecycle": "lifecycle",
    "JUnit": "junit",
}

def fail(message):
    print(f"ERRO: {message}")
    sys.exit(1)

def read(path):
    if not path.is_file():
        fail(f"Ficheiro não encontrado: {path.relative_to(ROOT)}")
    return path.read_text(encoding="utf-8")

def extract(pattern, content, description):
    match = re.search(pattern, content, re.MULTILINE)
    if not match:
        fail(f"Não foi possível verificar: {description}")
    return match.group(1)

def main():
    print("Verificando documentação de engenharia...")

    for relative in REQUIRED_FILES:
        path = DOCS / relative

        if not path.is_file():
            fail(f"Documento obrigatório ausente: {relative}")

        if not path.read_text(encoding="utf-8").strip():
            fail(f"Documento vazio: {relative}")

        print(f"[OK] Documento: {relative}")

    catalog = read(DOCS / "DEPENDENCY_CATALOG.md")

    versions_path = ROOT / "gradle" / "libs.versions.toml"

    with versions_path.open("rb") as file:
        gradle_catalog = tomllib.load(file)

    versions = gradle_catalog.get("versions", {})

    for display_name, version_key in VERSION_ROWS.items():
        actual = versions.get(version_key)

        if actual is None:
            fail(f"Versão ausente no Gradle: {version_key}")

        pattern = (
            r"\|\s*" + re.escape(display_name)
            + r"\s*\|\s*" + re.escape(str(actual)) + r"\s*\|"
        )

        if not re.search(pattern, catalog):
            fail(f"Versão documental incorreta: {display_name} = {actual}")

        print(f"[OK] {display_name}: {actual}")

    kotlin_version = versions.get("kotlin")

    compiler_pattern = (
        r"\|\s*Compose Compiler Plugin\s*\|\s*"
        + re.escape(str(kotlin_version)) + r"\s*\|"
    )

    if not re.search(compiler_pattern, catalog):
        fail("Compose Compiler Plugin não corresponde à versão Kotlin")

    print(f"[OK] Compose Compiler Plugin: {kotlin_version}")

    workflow = read(ROOT / ".github/workflows/android-ci.yml")

    jdk_version = extract(
        r"java-version:\s*['\"]?([^'\"\s]+)",
        workflow,
        "versão JDK no workflow",
    )

    if not re.search(r"\|\s*JDK\s*\|\s*" + re.escape(jdk_version) + r"\s*\|", catalog):
        fail(f"JDK documental não corresponde: {jdk_version}")

    print(f"[OK] JDK: {jdk_version}")

    wrapper = read(ROOT / "gradle/wrapper/gradle-wrapper.properties")

    wrapper_version = extract(
        r"gradle-([0-9.]+)-(?:bin|all)\.zip",
        wrapper,
        "versão Gradle Wrapper",
    )

    if not re.search(
        r"\|\s*Gradle Wrapper\s*\|\s*"
        + re.escape(wrapper_version) + r"\s*\|",
        catalog,
    ):
        fail(f"Gradle Wrapper documental não corresponde: {wrapper_version}")

    print(f"[OK] Gradle Wrapper: {wrapper_version}")

    app_gradle = ROOT / "app" / "build.gradle.kts"
    app_config = read(app_gradle)

    config_checks = {
        "Application ID": (
            r'applicationId\s*=\s*"([^"]+)"',
            r"\|\s*Application ID\s*\|\s*([^|]+)\|",
        ),
        "minSdk": (
            r"minSdk\s*=\s*(\d+)",
            r"\|\s*minSdk\s*\|\s*(\d+)\s*\|",
        ),
        "compileSdk": (
            r"compileSdk\s*=\s*(\d+)",
            r"\|\s*compileSdk\s*\|\s*(\d+)\s*\|",
        ),
        "targetSdk": (
            r"targetSdk\s*=\s*(\d+)",
            r"\|\s*targetSdk\s*\|\s*(\d+)\s*\|",
        ),
    }

    for name, (source_pattern, catalog_pattern) in config_checks.items():
        actual = extract(source_pattern, app_config, name + " no Gradle")
        documented = extract(catalog_pattern, catalog, name + " no catálogo")

        if actual.strip() != documented.strip():
            fail(
                f"{name} divergente: Gradle={actual}, "
                f"catálogo={documented}"
            )

        print(f"[OK] {name}: {actual}")

    rows = [
        line for line in catalog.splitlines()
        if line.startswith("|") and "Aprovada" in line
    ]

    for row in rows:
        cells = [cell.strip() for cell in row.strip("|").split("|")]

        if len(cells) < 5:
            fail(f"Linha incompleta no catálogo: {row}")

        if not cells[3] or not cells[4]:
            fail(f"Finalidade ou data de revisão ausente: {cells[0]}")

    if not rows:
        fail("Nenhuma tecnologia aprovada foi encontrada no catálogo")

    print(f"[OK] Finalidade e revisão: {len(rows)} tecnologias")

    print("SUCESSO: documentação, versões e configuração verificadas.")

if __name__ == "__main__":
    main()
