#!/usr/bin/env python3
"""
Universal Android Project Inspector for Mr TK GitHub Auto Build System.
Detects Android application modules, AGP/Gradle/Kotlin versions, SDK levels,
applicationId, namespace, versionCode, versionName, and build types.
"""

import json
import os
import re
import sys
from pathlib import Path


def read_text(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return ""


def parse_version_catalog(root: Path) -> dict:
    toml = root / "gradle" / "libs.versions.toml"
    versions = {}
    if not toml.exists():
        return versions
    in_versions = False
    for line in read_text(toml).splitlines():
        s = line.strip()
        if s.startswith("["):
            in_versions = s == "[versions]"
            continue
        if in_versions and "=" in s and not s.startswith("#"):
            k, v = s.split("=", 1)
            versions[k.strip()] = v.strip().strip('"').strip("'")
    return versions


def find_modules(root: Path) -> list[str]:
    modules = []
    for fname in ("settings.gradle.kts", "settings.gradle"):
        sf = root / fname
        if not sf.exists():
            continue
        text = read_text(sf)
        for m in re.finditer(r'include\s*\(([^)]+)\)|include\s+([^\r\n]+)', text):
            chunk = m.group(1) or m.group(2) or ""
            for mod in re.findall(r'["\'](:[^"\']+)["\']', chunk):
                if mod not in modules:
                    modules.append(mod)
        break
    if not modules and ((root / "app" / "build.gradle.kts").exists() or (root / "app" / "build.gradle").exists()):
        modules.append(":app")
    return modules


def is_app_module(build_text: str) -> bool:
    return bool(
        re.search(r'id\s*\(\s*["\']com\.android\.application["\']\s*\)', build_text)
        or re.search(r'id\s+["\']com\.android\.application["\']', build_text)
        or re.search(r'apply\s+plugin\s*:\s*["\']com\.android\.application["\']', build_text)
        or re.search(r'alias\s*\(\s*libs\.plugins\.android\.application\s*\)', build_text)
    )


def first_match(pattern: str, text: str, default: str = "unknown") -> str:
    m = re.search(pattern, text)
    if not m:
        return default
    for grp in m.groups():
        if grp is not None and grp.strip():
            return grp.strip()
    return default


def inspect(root: Path) -> dict:
    versions = parse_version_catalog(root)
    gradle_props = read_text(root / "gradle" / "wrapper" / "gradle-wrapper.properties")
    gradle_ver = first_match(r"gradle-([0-9.]+)-", gradle_props, "unknown")

    app_modules = []
    for mod in find_modules(root):
        mod_dir = root / mod.lstrip(":").replace(":", "/")
        build_file = None
        for cand in ("build.gradle.kts", "build.gradle"):
            if (mod_dir / cand).exists():
                build_file = mod_dir / cand
                break
        if not build_file:
            continue
        text = read_text(build_file)
        if not is_app_module(text):
            continue

        compile_sdk = first_match(
            r"compileSdk(?:Version)?\s*(?:=\s*|\s+)([0-9]+)|release\(([0-9]+)\)",
            text,
            "unknown",
        )

        build_types = []
        if re.search(r'\bdebug\s*\{', text):
            build_types.append("debug")
        if re.search(r'\brelease\s*\{', text):
            build_types.append("release")
        if not build_types:
            build_types = ["debug", "release"]

        app_modules.append(
            {
                "module": mod,
                "gradlePath": str(build_file.relative_to(root)),
                "namespace": first_match(r'namespace\s*(?:=\s*|\s+)["\']([^"\']+)["\']', text),
                "applicationId": first_match(r'applicationId\s*(?:=\s*|\s+)["\']([^"\']+)["\']', text),
                "versionCode": first_match(r'versionCode\s*(?:=\s*|\s+)([0-9]+)', text),
                "versionName": first_match(r'versionName\s*(?:=\s*|\s+)["\']([^"\']+)["\']', text),
                "minSdk": first_match(r'minSdk(?:Version)?\s*(?:=\s*|\s+)([0-9]+)', text),
                "targetSdk": first_match(r'targetSdk(?:Version)?\s*(?:=\s*|\s+)([0-9]+)', text),
                "compileSdk": compile_sdk,
                "buildTypes": build_types,
            }
        )

    agp_ver = versions.get("agp", "unknown")
    java_major = 21 if (agp_ver.startswith(("9.", "8.")) or gradle_ver.startswith(("9.", "8."))) else 17

    project_name = "Android-App"
    for fname in ("settings.gradle.kts", "settings.gradle"):
        sf = root / fname
        if sf.exists():
            raw_name = first_match(r'rootProject\.name\s*=\s*["\']([^"\']+)["\']', read_text(sf), "")
            if raw_name:
                project_name = raw_name
                break
    project_slug = re.sub(r"[^A-Za-z0-9._-]+", "-", project_name).strip("-") or "Android-App"

    return {
        "projectName": project_name,
        "projectSlug": project_slug,
        "gradleVersion": gradle_ver,
        "agpVersion": agp_ver,
        "kotlinVersion": versions.get("kotlin", "unknown"),
        "recommendedJdk": java_major,
        "appModules": app_modules,
    }


def main():
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    info = inspect(root)
    print(json.dumps(info, indent=2))

    gh_out = os.environ.get("GITHUB_OUTPUT")
    if gh_out:
        modules = info["appModules"]
        primary = modules[0] if modules else {}
        with open(gh_out, "a", encoding="utf-8") as fh:
            fh.write(f"project_slug={info['projectSlug']}\n")
            fh.write(f"gradle_version={info['gradleVersion']}\n")
            fh.write(f"agp_version={info['agpVersion']}\n")
            fh.write(f"kotlin_version={info['kotlinVersion']}\n")
            fh.write(f"recommended_jdk={info['recommendedJdk']}\n")
            fh.write(f"modules_json={json.dumps([m['module'] for m in modules])}\n")
            fh.write(f"module_count={len(modules)}\n")
            fh.write(f"primary_module={primary.get('module', ':app')}\n")
            fh.write(f"app_id={primary.get('applicationId', 'unknown')}\n")
            fh.write(f"version_name={primary.get('versionName', '0.0.0')}\n")
            fh.write(f"version_code={primary.get('versionCode', '0')}\n")
            fh.write(f"min_sdk={primary.get('minSdk', '24')}\n")
            fh.write(f"compile_sdk={primary.get('compileSdk', '36')}\n")

    if not info["appModules"]:
        print("ERROR: No Android application module (com.android.application) detected!", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
