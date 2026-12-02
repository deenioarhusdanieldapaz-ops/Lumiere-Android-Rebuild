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

def main():
    print("Verificando documentação de engenharia...")

    for relative in REQUIRED_FILES:
        path = DOCS / relative

        if not path.is_file():
            fail(f"Ficheiro obrigatório ausente: {relative}")

        if not path.read_text(encoding="utf-8").strip():
            fail(f"Ficheiro vazio: {relative}")

        print(f"[OK] {relative}")

    catalog_path = DOCS / "DEPENDENCY_CATALOG.md"
    catalog = catalog_path.read_text(encoding="utf-8")

    versions_path = ROOT / "gradle" / "libs.versions.toml"

    if not versions_path.is_file():
        fail("gradle/libs.versions.toml não encontrado")

    with versions_path.open("rb") as file:
        gradle_catalog = tomllib.load(file)

    versions = gradle_catalog.get("versions", {})

    for display_name, version_key in VERSION_ROWS.items():
        actual = versions.get(version_key)

        if actual is None:
            fail(f"Versão '{version_key}' ausente no catálogo Gradle")

        pattern = (
            r"\|\s*" + re.escape(display_name)
            + r"\s*\|\s*" + re.escape(str(actual)) + r"\s*\|"
        )

        if not re.search(pattern, catalog):
            fail(
                f"Versão documental incorreta ou ausente: "
                f"{display_name} = {actual}"
            )

        print(f"[OK] {display_name}: {actual}")

    wrapper_path = ROOT / "gradle" / "wrapper" / "gradle-wrapper.properties"

    if not wrapper_path.is_file():
        fail("Gradle Wrapper properties não encontrado")

    wrapper = wrapper_path.read_text(encoding="utf-8")
    match = re.search(r"gradle-([0-9.]+)-(?:bin|all)\.zip", wrapper)

    if not match:
        fail("Não foi possível identificar a versão do Gradle Wrapper")

    wrapper_version = match.group(1)

    if not re.search(
        r"\|\s*Gradle Wrapper\s*\|\s*"
        + re.escape(wrapper_version) + r"\s*\|",
        catalog,
    ):
        fail(f"Gradle Wrapper documental não corresponde: {wrapper_version}")

    print(f"[OK] Gradle Wrapper: {wrapper_version}")
    print("SUCESSO: documentação obrigatória e versões verificadas.")

if __name__ == "__main__":
    main()
