#!/usr/bin/env python3
"""Prepare Drakengard's local game data and translated sources for Android on Windows."""

import argparse
import hashlib
import os
from pathlib import Path
import sys

ANDROID_DIR = Path(__file__).resolve().parent
PS2RECOMP_DIR = ANDROID_DIR.parent
GAME_ROOT = PS2RECOMP_DIR.parent.parent
BUILD_DIR = ANDROID_DIR / "build"
GAME_BUILD_DIR = BUILD_DIR / "game"
HOST_BUILD_DIR = BUILD_DIR / "host"

# Reuse the disc validation, extraction and pinned Windows toolchain from the parent project.
sys.dont_write_bytecode = True
sys.path.insert(0, str(GAME_ROOT / "tools"))
import generate_recomp_config as config
import pack_recomp_sources as pack
import setup_game as setup


def build_host_tools():
    tools = setup.get_tools()
    env = setup.tool_environment(tools)
    setup.run(
        [
            tools["cmake"], "-S", PS2RECOMP_DIR, "-B", HOST_BUILD_DIR, "-G", "Ninja",
            f"-DCMAKE_MAKE_PROGRAM={Path(tools['ninja']).as_posix()}",
            f"-DCMAKE_C_COMPILER={Path(tools['cc']).as_posix()}",
            f"-DCMAKE_CXX_COMPILER={Path(tools['cxx']).as_posix()}",
            "-DCMAKE_BUILD_TYPE=Release",
            "-DPS2X_BUILD_RECOMP=ON", "-DPS2X_BUILD_ANALYZER=ON",
            "-DPS2X_BUILD_RUNTIME=OFF", "-DPS2X_BUILD_TEST=OFF", "-DPS2X_BUILD_STUDIO=OFF",
        ],
        env=env,
    )
    setup.run(
        [
            tools["cmake"], "--build", HOST_BUILD_DIR,
            "--target", "ps2_recomp", "ps2_analyzer", "--parallel", setup.parallel_jobs(),
        ],
        env=env,
    )
    return env


def prepare(iso):
    BUILD_DIR.mkdir(exist_ok=True)
    setup.LOG_FILE = BUILD_DIR / "prepare-game.log"
    setup.TOOLCHAIN_DIR = BUILD_DIR / "toolchain"
    setup.GAME_DIR = GAME_BUILD_DIR / "iso_extracted"
    prepared = GAME_BUILD_DIR / "prepared"

    files = setup.check_disc(iso)
    prepared.unlink(missing_ok=True)
    setup.extract(iso, files)
    elf = setup.GAME_DIR / setup.ELF_NAME
    if hashlib.sha256(elf.read_bytes()).hexdigest() != setup.ELF_SHA256:
        raise setup.SetupError(f"The extracted ELF is invalid. Remove {elf} and run preparation again.")

    env = build_host_tools()
    recomp = GAME_BUILD_DIR / "recomp"
    vu_sources = GAME_BUILD_DIR / "src"
    recomp.mkdir(exist_ok=True)
    vu_sources.mkdir(exist_ok=True)
    analyzer_toml = recomp / "drakengard_analyzer.toml"
    functions_csv = recomp / "functions.csv"
    recomp_toml = recomp / "drakengard.toml"

    config.run_analyzer(HOST_BUILD_DIR / "ps2xAnalyzer" / "ps2_analyzer.exe", elf, analyzer_toml)
    config.generate_function_map(elf, functions_csv, analyzer_toml)
    config.generate_config(analyzer_toml, GAME_ROOT / "recomp" / "recompile.txt", functions_csv, recomp_toml)
    setup.run(
        [HOST_BUILD_DIR / "ps2xRecomp" / "ps2_recomp.exe", recomp_toml.relative_to(GAME_BUILD_DIR)],
        cwd=GAME_BUILD_DIR,
        env=env,
    )
    pack.pack_sources(recomp / "output", recomp / "batched")
    for unit in ("vu0", "vu1"):
        setup.run_python("vu1_recomp.py", "--unit", unit, "--elf", elf, "--out-dir", vu_sources)
    prepared.write_text(setup.ELF_SHA256 + "\n", encoding="ascii")
    setup.say(f"Android game inputs are ready in {GAME_BUILD_DIR}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--iso", required=True, type=Path, help="Local Drakengard USA ISO")
    args = parser.parse_args()
    if os.name != "nt":
        parser.error("The host recompiler toolchain used by this script requires Windows.")
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    try:
        prepare(args.iso.resolve())
    except (setup.SetupError, OSError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
