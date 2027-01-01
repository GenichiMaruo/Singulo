"""Guard legacy ShaderInstance blend metadata against opaque beam regressions."""
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parent.parent


class LegacyRenderingTests(unittest.TestCase):
    def test_jet_beam_shader_keeps_render_type_additive_blending(self):
        shader = json.loads((ROOT / 'src/main/resources/assets/singulo/shaders/core/jet_beam.json').read_text())
        render_type = (ROOT / 'src/main/java/io/github/genichimaruo/singulo/client/JetForgeRenderTypes.java').read_text(encoding='utf-8')
        beam = render_type.split('static final RenderType BEAM_TYPE =', 1)[1].split('private JetForgeRenderTypes', 1)[0]
        self.assertIn('create("singulo_jet_forge_beam"', beam)
        self.assertIn('.setTransparencyState(LIGHTNING_TRANSPARENCY)', beam)
        # 1.20.1 ShaderInstance.apply applies its own blend after the RenderType state.
        # LIGHTNING_TRANSPARENCY uses SRC_ALPHA, ONE for both RGB and alpha.
        self.assertEqual(shader.get('blend'), {'func': 'add', 'srcrgb': 'srcalpha', 'dstrgb': '1'})

    def test_vertices_without_an_end_are_found(self):
        from check_port_1201 import unfinished_vertices
        self.assertEqual(unfinished_vertices("a();\nvc.vertex(p, x, y, z)\n  .color(r, g, b, a);"), [2])
        self.assertEqual(unfinished_vertices("vc.vertex(p, x, y, z).color(r, g, b, a).endVertex();"), [])
        self.assertEqual(unfinished_vertices("inner.vertex(x, y, z);\nvc.color(r, g, b, a);"), [])

    def test_screens_draw_their_background_once(self):
        from check_port_1201 import undimmed_screen
        draw = "{ @Override public void render(GuiGraphics g, int x, int y, float t) {\n renderBackground(g);\n super.render(g, x, y, t); } }"
        plain = "{ public void render(GuiGraphics g, int x, int y, float t) { super.render(g, x, y, t); } }"
        framed = "abstract class FramedScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> "
        for head, body, bad in (("class A extends Screen ", draw, False), ("class A extends Screen ", plain, True),
                                ("class A extends Screen ", "{}", True), (framed, draw, False), (framed, plain, True),
                                ("class B extends FramedScreen<M> ", plain, False), ("class B extends FramedScreen<M> ", draw, True)):
            self.assertEqual(undimmed_screen(head + body), bad, head + body)

    def test_camera_axes_are_turned_for_1201(self):
        from check_port_1201 import raw_camera_axes
        for line, bad in (('view.rotation(event.getCamera().rotation().conjugate(new Quaternionf()));', True),
                          ('var orientation = camera.rotation();', True),
                          ('var orientation = FxDraw.screen(camera.rotation());', False),
                          ('Matrix4f view = GravitationalLensing.view();', False),
                          ('pose.mulPose(dispatcher.cameraOrientation());\nmc.font.drawInBatch("Z");', True),
                          ('pose.mulPose(FxDraw.screen(dispatcher.cameraOrientation()));\nmc.font.drawInBatch("Z");', False),
                          ('dispatcher.overrideCameraOrientation(rotation);', True),
                          ('dispatcher.overrideCameraOrientation(FxDraw.screen(rotation));', False),
                          ('dispatcher.overrideCameraOrientation(oldOrientation);', False),
                          ('pose.mulPose(dispatcher.cameraOrientation());\ndisc(pose);\npose.popPose();\nmc.font.drawInBatch("Z");', False)):
            self.assertEqual(raw_camera_axes(line), [1] if bad else [], line)

    def test_render_bounds_live_on_the_block_entity(self):
        from check_port_1201 import dead_render_bounds
        self.assertEqual(dead_render_bounds("x\npublic AABB getRenderBoundingBox(JetForgeBlockEntity be) {"), [2])
        self.assertEqual(dead_render_bounds("public AABB getRenderBoundingBox() {\nreturn be.getRenderBoundingBox();"), [])

    def test_every_boss_with_an_ambient_sound_has_a_voice(self):
        from check_port_1201 import silent_bosses
        self.assertEqual(silent_bosses(ROOT), [])


if __name__ == '__main__':
    unittest.main()
