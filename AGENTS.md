# Singulo agent guide

Singulo is a Minecraft tech mod: black hole reactors, multiblock machines, androids and drones, bosses. People run it in long-lived survival worlds and on servers, so a change is good when it plays well, keeps every existing save intact and costs little server time.

This branch line is MC 1.21.1 / Fabric / Java 21. New content is made on `1.21.1` (NeoForge) and ported here on `port/<version>-fabric-1.21.1`; `1.20.1` and `26.1.2` are other ports. The mod is in [fabric/](fabric/README.md): a build converts the NeoForge sources of one pinned commit and applies `fabric/src/rc2/patches`. Keep behaviour, IDs and texts equal to `1.21.1`, and do not edit the root `src/`, `tools/` generators or `gradle.properties` here, because the Fabric build does not read them.

This file holds what the code cannot tell you. Look up the rest: [docs/README.md](docs/README.md) (per-version notes; "開発中" is the current one), [development guide](docs/development/README.md) (which source file generates what), [testing](docs/development/testing.md), [releasing](docs/development/releasing.md), [issue.md](issue.md). When code and docs disagree, trust the code and fix the doc.

## How to work

- Within the limits below, decide and carry the task through: implement, regenerate, test, fix what you broke. Ask only when the answer changes the design or crosses a limit.
- Fix causes, not symptoms. For a bug, reproduce it first, then add a test that fails without the fix. Say which parts are proven and which are inferred.
- Done means: the behaviour works, the checks below pass, all five languages and the handbook match, and your report names anything you did not verify (usually the look in game).
- Match the surrounding code: comments and docs in Japanese, commit subjects in English, imperative and specific. One commit per feature.
- Durable lessons go here as one line; version notes go in `docs/<version>/README.md`.

## Limits: only when the user asks

- Change versions, merge, tag, push or publish. JARs go to CurseForge, never to GitHub Releases.
- Commit to `1.21.1-fabric`, `1.21.1`, `1.20.1`, `26.1.2` or `main`: they take PRs only. New branches track their own remote.
- Break saves: registry IDs, NBT/component meaning, slot order (append new slots) and config values already written in worlds.
- Commit visual work. The user approves it in game first: give a short checklist instead of a screenshot loop.
- Add player gear or dimensions (gear belongs to the Singulo Arsenal add-on).

Claude Code and Codex share this checkout. Look at `git status` and `git log -1` before large edits, commit another agent's work separately, and never discard changes you did not make. For experiments and before/after comparisons, use a worktree under `.worktrees/`.

## Design rules

- Items, fluids and energy are never lost or duplicated: check that every output fits before consuming input, never drop overflow on the ground, and survive a reload at any tick.
- A saved item can come back empty when its mod was removed: skip it on load and keep its neighbours. Saving an empty stack throws, and the block or entity is then dropped from the save.
- When saved data changes meaning, raise `WorldRecord.FORMAT` and convert in `WorldRecord.open`. That number covers the whole world, not each chunk: blocks and entities in unvisited chunks stay old, so they need their own version or shape check.
- Never load chunks to search. Caches need an invalidation rule and a size limit.
- Machine recipes are shaped, and the placement means something.
- Player-owned androids are アンドロイド / android. Use 護衛 / guard / escort only while they protect someone.
- Sound volume above 1 is not louder, it only stretches the fade: play at 1 or less and set the distance in `SOUNDS` (`tools/gen_data.py`).
- GUI: header, content, groove, centred player inventory (widths 176/212/248), rail outside the frame. Support the standard, cosmic and android skins. Keep text minimal with details in tooltips; popups are draggable and leave the screen usable.

## Generated files

`src/generated/` is output. Edit `tools/`, then run `tools/gen_data.py`; if it fails after validation, the folder is left incomplete, so fix the error and rerun.

- New `en_us` strings need entries with an identical `source` in `tools/locales/{ko_kr,zh_cn,zh_tw}.json`. Text pairs in `gen_data.py` are single-quoted: avoid apostrophes in English.
- Append recipes at the end of `tools/recipes.py`; inserting renumbers the recipe images.
- Model elements stay within 0..16 because UVs come from positions. Item art fits the central 14×14.
- Revert `structure/lab/freight_lift.nbt` when only its compression changed.

## Checks for Fabric

CI runs these on every pull request to `1.21.1-fabric`. Run the Gradle ones inside `fabric/`; on Windows add `-PportPython=<path to a real python.exe>`.

```sh
$PY -m unittest discover -s tools -p 'test_*.py'
bash ./gradlew validateAccessWidener build runGameTest
bash ./gradlew runParity                          # all portable NeoForge GameTests; -PtestClasses=A,B while iterating
bash ./gradlew runClientProbe                     # opens every screen in a real client; also -PwithSodium -PwithJei, -PprobeCamera
```

- Edit `fabric/build/generated/rc2/java`, then save it with `fabric/tools/rc2/stage.py save`; the next build overwrites unsaved edits. New classes go in `fabric/src/rc2/java`.
- Changing entity data, menu slots or a payload needs a new `ConfigFiles.CHANNEL`. `syncedLayoutMatchesTheJoinChannel` catches entity data only.

## Checks of the NeoForge source (on `1.21.1`)

CI runs all of these there; the Python ones take seconds and can run in parallel. `PY` is defined under Windows.

```sh
$PY tools/localization.py --check
$PY tools/check_gameplay_text.py
$PY tools/check_models.py
$PY tools/check_advancements.py
$PY tools/check_supporters.py
$PY tools/check_gametests.py --check-manifest      # --write-manifest after adding or removing tests
$PY -m unittest discover -s tools -p 'test_*.py'
bash ./gradlew build runGameTestServer             # about 3 minutes; required before a PR
```

- While iterating: `bash ./gradlew runGameTestServer -PtestClasses=A,B`. Only the listed classes compile, so include the ones they call (`RaidGameTests` needs `AstroGameTests`, `OpenPitGameTests` needs `ConstructionWorkerGameTests`).
- Judge a run by Gradle's exit code and the test count. Piping through `tail` or `grep` hides a failed build. Failures print to the console; everything else is in `build/gametest/logs/latest.log`.
- GameTests run side by side at a random origin: stay in `helper.getBounds()` and fix positions and randomness. One run per worktree at a time.
- Black hole bombs and micro black holes ignore `kill` and `discard`, so they outlive their test and eat the next arena: tests that throw one use their own batch and start with `TestScope.clearBlackHoles(helper)`.
- A rare failure is a real bug until explained. Do not add retries or longer timeouts. To measure it, generate many copies of the test in their own batches (the server ignores `attempts`).
- By eye: `bash ./gradlew -I tools/review/showcase.gradle runClient`. Each new exhibit gets its own marker file.

## Rendering traps

- Transparent world effects seen against the sky, or fading out: `FxDraw.lateGlow(buffers)` or `GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW)`, which draw after clouds. `FxDraw.glow` is only for bright light in front of blocks. A translucent body that must keep its order with solids and glass (Last Archivist wings) uses `GlowDepth.sky(buffers)`, which draws the clouds first. Do not add direct `entityTranslucentEmissive` world effects: clouds paint over them.
- Volumetric plasma: `GlowDepth.group(center).volume(PlasmaVolume.Cloud…)`, drawn after that group's lens. Keep a mesh fallback for `!PlasmaVolume.available()` (shader packs).
- Iris shader packs: the main depth texture is readable, and compositing is finished at `AFTER_LEVEL`, where lenses and `GlowDepth.group` light are drawn. Other glow stays in the pack's pipeline. Project world positions with `event.getModelViewMatrix()`, never with a matrix built from the camera angles: Iris moves view bobbing there.
- JOML 1.10.5 `Quaternionf.getEulerAnglesZYX` returns wrong angles for most rotations; use `ScytheRig.angles` to set a `ModelPart` from a quaternion.
- `FxDraw.billboard` inside a rotated pose (a boss turned by `yBodyRot`) needs `FxDraw.cameraWithin(rotation, camera)`; the plain camera turns the glow edge-on.
- Draw glow and android gear with `FxDraw` parts (`ring`, `billboard`, `beam`, `box`, `rod`, `sphere`): `FxBatch` shapes them on the GPU, and `EntityBatches` merges mod entities by render type. Hand-built quads cost render-thread time. Change the CPU fallback together with the shader ([gpu-effects](docs/development/gpu-effects.md)).
- Android poses (`AndroidModel`): a raised right arm opens away from the head with negative `zRot`, the left with positive. `hips` and each leg are separate children of `root`, and `plantFeet` puts the lowest foot on the floor after blending.
- One `VertexConsumer` at a time: another `getBuffer` call can close the previous one ("Not building!" crash).
- Moving block parts are standalone models (`ModelEvent.RegisterAdditional`) drawn by the block entity renderer; the item keeps the full model.

## Windows

- `python` and `python3` are Store stubs that do nothing. Set `PYTHONUTF8=1` and `PY="uv run --no-project --python 3.12 --with-requirements tools/review/requirements.txt python"`. If `uv` is missing, make a venv outside the repo from a `python.exe` in `%APPDATA%\uv\python\cpython-3.12*`, install those requirements and point `PY` at it. Read `python3 …` in the docs as `$PY …`.
- Leave the JDK 21/25 setup alone. Do not run Gradle while a dev client (`java.exe` with `fml.modFolders`) is open: its textures turn pink.
- Search in `src/`, `tools/` or `docs/`; `run/`, `build/` and `.worktrees/` make repo-wide searches time out. Filter long output.
- Files mix LF and CRLF: scripts that patch text read with `newline=''` and keep the original endings. Heredocs mangle `\r` and `\n` escapes, so write such scripts to a file.
