# Singulo agent rules

MC 26.1.2 / NeoForge / Java 25 mod. Branch `port/<version>-26.1.2`; `mod_version` lags until release. Index: [docs/README.md](docs/README.md) (per-version notes; newest "開発中" = current). Dev guide: [docs/development/README.md](docs/development/README.md), tests: [testing.md](docs/development/testing.md), open issues: [issue.md](issue.md). Put version notes in `docs/<version>/README.md`, not here.

## Never without being asked

- Change versions, merge, tag, publish or push. JARs go to CurseForge, never GitHub Releases.
- Commit to `1.21.1`, `main` or `1.20.1` (PR only). New branches track their own remote.
- Break IDs, NBT/components, slot order (append new slots) or existing world config values.
- Add Forge back to the 1.21.1 line (NeoForge-only since 0.9.0; 1.20.1 keeps Forge and NeoForge).

## Always

- Preserve inventories and energy: check outputs fit before consuming; no ground drops, duplication or loss on reload.
- Machine recipes are shaped with meaningful placement.
- `src/generated/` is output: edit `tools/` and regenerate. Keep 5 languages in sync (ja, en, ko, zh_cn, zh_tw).
- Player-owned androids are アンドロイド / androids in every text. Use 護衛 / guard / escort only where they protect someone (follow and escort, base defense, escorts in a boss fight).
- Visual work is committed only after the user approves it in game; give a short checklist, no screenshot loops.
- One commit per feature; another agent's work goes in separate commits. Claude Code and Codex share this worktree: check `git status`/`git log -1`/mtimes before multi-step tree rewrites; never `reset --hard` over others' work.
- Keep command output short: filter logs, and when listing files print each directory once, then only the names.

## Windows environment

- `python`/`python3` are stubs that silently do nothing. Use `uv run --no-project --python 3.12 [--with pillow] python …` (docs' `python3 …` too) with `PYTHONUTF8=1`.
- Gradle: `bash ./gradlew` (Git Bash) or `./gradlew.bat`. Do not touch the JDK 25/21 setup.
- Do not run Gradle while a dev client (`java.exe` with `fml.modFolders`) is open: textures turn pink.
- Search inside `src/`, `tools/` or `docs/`; `run/`, `build/` and `.worktrees/` make repo-wide searches time out.
- Files mix LF/CRLF: patch scripts read with `newline=''` and match both. Heredocs mangle `\r`/`\n` escapes; write the script to a file.

## Generate and check


```sh
uv run --no-project --python 3.12 --with pillow python tools/gen_data.py   # on error it empties src/generated: rerun
uv run --no-project --python 3.12 python tools/check_models.py
uv run --no-project --python 3.12 python tools/check_gametests.py --check-manifest   # --write-manifest after adding/removing tests
uv run --no-project --python 3.12 --with-requirements tools/review/requirements.txt python -m unittest discover -s tools -p 'test_*.py'
```

- Revert the spurious diff of `structure/lab/freight_lift.nbt`.
- New `en_us` strings need `tools/locales/{ko_kr,zh_cn,zh_tw}.json` entries with an identical `source`. The `gen_data.py` pairs use single quotes: no apostrophes in English.
- Append recipes at the end of `tools/recipes.py` (otherwise images renumber).
- Model elements stay within 0..16 (UVs come from positions). Item art fits the central 14×14.

## Tests

- Quick: `bash ./gradlew runGameTestServer -PtestClasses=A,B`. Only the listed classes compile, so list the classes they call (`RaidGameTests` needs `AstroGameTests`). Run everything before a PR. The console shows only failures, warnings and the result; the rest is in `build/gametest/logs/latest.log`.
- GameTests run side by side: stay in `helper.getBounds()`, fix randomness, and treat failures as real (no extra retries or timeouts).
- Manual check: showcase world (`-I tools/review/showcase.gradle runClient`). Each new exhibit gets its own marker file.

## Rendering

- Transparent world effects seen against the sky or fading out: `FxDraw.lateGlow(buffers)` or `GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW)`. They draw after clouds against solid and cloud depth. `FxDraw.glow` is for bright light in front of blocks only. Never use `entityTranslucentEmissive` directly: clouds paint over it.
- Volumetric plasma: `GlowDepth.group(center).volume(PlasmaVolume.Cloud…)`, drawn after that group's lens. Always keep a mesh fallback for `!PlasmaVolume.available()` (shader packs).
- Moving block parts are standalone models (`ModelEvent.RegisterAdditional`) drawn by the block entity renderer; the item keeps the full model.
- GUI: header → content → groove → centred player inventory (widths 176/212/248); the rail sits outside the frame; standard, cosmic and android skins; minimal text with details in tooltips; popups are draggable and keep the screen usable.
