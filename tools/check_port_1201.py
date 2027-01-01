"""Check Minecraft 1.20.1 data layout, loader metadata and Java 17 artifacts."""
import argparse
import json
import re
import struct
import tomllib
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODERN_DIRECTORIES = {'recipe', 'loot_table', 'advancement', 'structure'}
MODERN_TAG_DIRECTORIES = {'item', 'block', 'fluid', 'entity_type', 'game_event'}


def check_layout(names):
    for name in names:
        parts = name.split('/')
        if len(parts) > 3 and parts[0] == 'data':
            assert parts[2] not in MODERN_DIRECTORIES, f'1.21 data directory: {name}'
            if parts[2] == 'tags' and len(parts) > 4:
                assert parts[3] not in MODERN_TAG_DIRECTORIES, f'1.21 tag directory: {name}'


def check_model(name, model):
    if "/models/" in name and name.endswith(".json"):
        loader = model.get("loader", "")
        assert not loader.startswith("neoforge:"), f"Unsupported 1.21 model loader: {name}: {loader}"


def unfinished_vertices(text):
    """1.21 finishes a vertex by itself; 1.20.1 needs endVertex(), or the buffer overflows and the client crashes."""
    chains = re.finditer(r'\w\.vertex\((?:[^;{}])*?;', text)
    return [text.count('\n', 0, m.start()) + 1 for m in chains
            if re.search(r'\)\s*\.(?:color|uv)\(', m[0]) and 'endVertex()' not in m[0]]


def undimmed_screen(text):
    """1.21 draws a screen's background by itself; on 1.20.1 each base screen must do it first, and only once."""
    base = re.search(r'\bclass \w+(?:<[^{]*?>)? extends (\w+)', text)
    if not base or not base[1].endswith('Screen'):
        return False
    starts = re.search(r'\bvoid render\(GuiGraphics (\w+)[^{]*\{\s*renderBackground\(\1\);', text)
    if base[1] in ('Screen', 'AbstractContainerScreen'):
        return starts is None
    return starts is not None


def raw_camera_axes(text):
    """The 1.20.1 camera quaternion has +X left and +Z away; FxDraw.screen turns it into the 1.21.1 axes."""
    views = re.finditer(r'\b(?:getCamera\(\)|getMainCamera\(\)|camera)\.rotation\(\)', text)
    letters = re.finditer(r'mulPose\((?!FxDraw\.screen\()[^;]*cameraOrientation\(\)\);(?:(?!popPose|pushPose)[\s\S])*?drawInBatch', text)
    # A view of our own goes the other way: renderers expect the 1.20.1 axes back.
    given = re.finditer(r'overrideCameraOrientation\((?!FxDraw\.screen\(|oldOrientation\))', text)
    return sorted(text.count('\n', 0, m.start()) + 1 for m in (*views, *letters, *given)
                  if not re.search(r'FxDraw\.screen\([^;]*$', text[:m.start()]))


def dead_render_bounds(text):
    """1.21 asks the renderer for its bounds; 1.20.1 only asks the block entity, and culls everything outside one block."""
    return [text.count('\n', 0, m.start()) + 1 for m in re.finditer(r'\bAABB getRenderBoundingBox\(\s*[\w.]+ \w+\)', text)]


def silent_bosses(source):
    """A boss with an ambient sound needs its voice in BossSounds: nothing else plays it."""
    sounds = json.loads((source / 'src/generated/resources/assets/singulo/sounds.json').read_text(encoding='utf-8'))
    voices = (source / 'src/main/java/io/github/genichimaruo/singulo/client/BossSounds.java').read_text(encoding='utf-8')
    bosses = [key.removesuffix('.ambient') for key, sound in sounds.items() if key.endswith('.ambient')
              and any((s if isinstance(s, str) else s['name']).startswith('singulo:boss/') for s in sound['sounds'])]
    assert bosses, 'No boss ambient sounds found'
    return [boss for boss in bosses if f'new Voice("{boss}"' not in voices]


# These turn it by themselves, or only draw round glows with it.
CAMERA_AXES_HANDLED = {'JetForgeRenderer.java', 'NineTailsLight.java', 'SkyGalaxyRenderer.java'}


def validate_source(source=ROOT):
    for root in (source / 'src/main/resources', source / 'src/generated/resources'):
        check_layout([p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()])
        for path in (root / 'assets').rglob('*.json'):
            if 'models' in path.parts:
                check_model(path.relative_to(root).as_posix(), json.loads(path.read_text()))
    silent = silent_bosses(source)
    assert not silent, f'Boss ambient sounds without a Voice in BossSounds: {silent}'
    for path in (source / 'src/main/java').rglob('*.java'):
        text = path.read_text(encoding='utf-8')
        dead = dead_render_bounds(text)
        assert not dead, f'1.20.1 never calls this, override BlockEntity.getRenderBoundingBox(): {path.relative_to(source)} lines {dead}'
        for unsupported in ('net.neoforged.', 'RegistryFriendlyByteBuf', 'net.minecraft.core.component.',
                            'SynchedEntityData.Builder', 'ResourceLocation.withDefaultNamespace'):
            assert unsupported not in text, f'1.21 API {unsupported}: {path.relative_to(source)}'
        assert not undimmed_screen(text), f'Screen background missing or drawn twice: {path.relative_to(source)}'
        raw = [] if path.name in CAMERA_AXES_HANDLED else raw_camera_axes(text)
        assert not raw, f'1.21 camera axes, use FxDraw.screen or GravitationalLensing.view: {path.relative_to(source)} lines {raw}'
        unfinished = unfinished_vertices(text)
        assert not unfinished, f'Vertex without endVertex(): {path.relative_to(source)} lines {unfinished}'


def validate_jar(path, source=ROOT):
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        check_layout(names)
        assert 'MixinConfigs: singulo.mixins.json' in archive.read('META-INF/MANIFEST.MF').decode(), 'Production mixins not registered'
        mixins = json.loads(archive.read('singulo.mixins.json'))
        assert mixins['compatibilityLevel'] == 'JAVA_17', 'Incorrect mixin Java version'
        refmap = json.loads(archive.read(mixins['refmap']))
        assert refmap.get('mappings'), 'Production mixin refmap is empty'
        metadata = tomllib.loads(archive.read('META-INF/mods.toml').decode())
        mod = next(m for m in metadata['mods'] if m['modId'] == 'singulo')
        version = next(line.split('=', 1)[1].strip() for line in (source / 'gradle.properties').read_text().splitlines() if line.startswith('mod_version='))
        assert mod['version'] == version, 'Incorrect mod version'
        dependencies = {d['modId']: d for d in metadata['dependencies']['singulo']}
        assert dependencies['minecraft']['versionRange'] == '[1.20.1]', 'Incorrect Minecraft dependency'
        assert 'forge' in dependencies, 'Missing 1.20.1 loader dependency'
        suffix = path.stem[-1]
        loader_version = '47.4.26' if suffix == 'F' else '47.1.106'
        assert suffix in ('F', 'N') and loader_version in dependencies['forge']['versionRange'], 'Wrong loader version or filename'
        assert 'META-INF/accesstransformer.cfg' in names, 'Missing access transformer'
        assert 'assets/singulo/supporters.json' in names, 'Missing supporter roster'
        assert not any(name.startswith(('data/singulo_', 'data/singulo/structures/empty.nbt', 'data/singulo/structures/huge.nbt', 'data/singulo/structures/tall.nbt')) for name in names), 'Diagnostic resources shipped'
        for feature in ('android/AndroidStationBlockEntity', 'genesis/GenesisCoreBlockEntity',
                        'client/SupporterPlaque', 'network/RenameAndroidPayload',
                        'android/AndroidWorkGoal', 'android/work/WorkConsoleBlockEntity',
                        'android/work/RecipeData', 'android/AndroidAccessoryItem',
                        'android/AxeAndroid', 'android/BitAndroid', 'android/AndroidPatrol', 'android/AndroidLife',
                        'ruin/FoundryOverseer', 'ruin/lab/LabStructure', 'android/work/AreaCardItem',
                        'registry/PendingMilestones', 'item/FluidCanisterItem', 'machine/GeneratorSlotsMenu',
                        'machine/HydrogenFuelCellBlockEntity', 'machine/MuonFusionReactorBlockEntity', 'compat/mekanism/MekanismChemicals'):
            assert f'io/github/genichimaruo/singulo/{feature}.class' in names, f'Missing feature: {feature}'
        count = 0
        for name in names:
            if '/models/' in name and name.endswith('.json'):
                check_model(name, json.loads(archive.read(name)))
            if name.endswith('.class'):
                header = archive.read(name)[:8]
                assert header[:4] == b'\xca\xfe\xba\xbe' and struct.unpack('>H', header[6:8])[0] <= 61, f'Not Java 17: {name}'
                assert not name.endswith('Review.class') and 'GameTests' not in name and '/test/harness/' not in name and not name.endswith('/TestBuild.class') and 'GuiReviewHarness' not in name and 'Stage6ReviewHarness' not in name and 'PreviewHarness' not in name and 'ReviewTests' not in name and 'PortDiagnosticTests' not in name and 'DiagnosticTests' not in name, f'Preview code shipped: {name}'
                count += 1
            if name.endswith('pack.mcmeta'):
                assert json.loads(archive.read(name))['pack']['pack_format'] == 15, f'Wrong pack format: {name}'
        print(f'{path.name}: {count} Java 17 classes, 1.20.1 layout and loader {loader_version} validated')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--jar', type=Path)
    parser.add_argument('--source', type=Path, default=ROOT, help='Verified tagged source to read; its Python is never executed')
    args = parser.parse_args()
    validate_source(args.source)
    if args.jar:
        validate_jar(args.jar, args.source)
    else:
        print('Minecraft 1.20.1 source APIs and resource layout validated')
