package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.SlidingDoorBlockEntity;
import java.nio.file.*;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Compare the same rendered frame before/after lensing with a real spindle and opaque occluders. */
@EventBusSubscriber(modid=Singulo.MODID,value=Dist.CLIENT)
public final class OcclusionReviewHarness {
    private static final BlockPos C=new BlockPos(0,100,0);
    private static final net.minecraft.client.GraphicsStatus[] MODES = {
        net.minecraft.client.GraphicsStatus.FANCY, net.minecraft.client.GraphicsStatus.FABULOUS,
        net.minecraft.client.GraphicsStatus.FANCY
    };
    private static int ticks,stage,wait;
    private static volatile boolean prepared;
    private static boolean requested,captured;
    /** Fast/Fancy lenses run after the translucent terrain, not before it. */
    private static boolean awaitingTerrain;
    private static NativeImage before;
    private static VertexConsumer pendingGlint;
    private static RenderType doorLayer;
    private static VertexConsumer pendingDoor;
    private static int previousRead, probeTarget;
    private static boolean opaqueOnMain;
    private static final RenderType OPAQUE_TARGET_PROBE = new RenderType("singulo_review_opaque_target",
            DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 256, false, false, () -> {}, () -> {}) {
        @Override public void draw(MeshData mesh) {
            try (mesh) {
                var main = Minecraft.getInstance().getMainRenderTarget();
                int[] viewport = new int[4];
                GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
                opaqueOnMain = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)==main.frameBufferId
                        && Arrays.equals(viewport, new int[]{0, 0, main.viewWidth, main.viewHeight});
            }
        }
    };
    private static FramebufferBindings previousBindings;
    private static final GlStateBackup previousState = new GlStateBackup();
    private static ShaderInstance previousShader;
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        var mc=Minecraft.getInstance();
        if (++ticks>4000) throw new AssertionError("Occlusion timed out "+stage);
        if (mc.level==null||mc.player==null||mc.getOverlay()!=null) return;
        if (!requested) {
            requested=true;prepared=false;
            if (stage%3==0) {
                mc.options.graphicsMode().set(MODES[stage/3]);
                mc.levelRenderer.allChanged();
            }
            mc.getSingleplayerServer().execute(()->prepare(mc));return;
        }
        if (!prepared)return;
        mc.setScreen(null);mc.options.hideGui=true;
        mc.player.setYRot(90);mc.player.setXRot(0);
        mc.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        wait++;
    }
    private static void prepare(Minecraft mc) {
        var level=mc.getSingleplayerServer().overworld();
        level.setDayTime(6000);level.setWeatherParameters(6000,0,false,false);
        if(stage%3==0){
            Blueprints.layout(Blueprints.Kind.TIDAL_SPINDLE,C,Direction.SOUTH,7).forEach((p,s)->level.setBlockAndUpdate(p,s));
            var be=(CosmicChamberBlockEntity)level.getBlockEntity(C);var tag=be.saveWithoutMetadata(level.registryAccess());
            tag.putBoolean("core",true);tag.putLong("stored",10000000000L);be.loadWithComponents(tag,level.registryAccess());be.ready();
            level.sendBlockUpdated(C,be.getBlockState(),be.getBlockState(),3);
        }
        for(int z=-4;z<=11;z++)for(int y=98;y<=112;y++){
            boolean solid=stage%3==0 || stage%3==1&&z<=3;
            level.setBlockAndUpdate(new BlockPos(4,y,z),solid?((z+y)%2==0?Blocks.GOLD_BLOCK:Blocks.DIAMOND_BLOCK).defaultBlockState():Blocks.AIR.defaultBlockState());
        }
        var player=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        player.setGameMode(GameType.SPECTATOR);player.teleportTo(level,10.5,103,3.5,90,0);
        prepared=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void queueForeignBatch(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||!prepared||wait<100||captured)return;
        var mc = Minecraft.getInstance();
        var shared = mc.renderBuffers().bufferSource();
        pendingGlint = shared.getBuffer(RenderType.glint());
        if ((stage & 1) == 0) {
            // Make an actual textured door the last nonfixed batch, outside the screenshot.
            var door = new SlidingDoorBlockEntity(C, SinguloBlocks.LAB_DOOR.get().defaultBlockState());
            var pose = new PoseStack();
            pose.translate(0, -10000, 0);
            mc.getBlockEntityRenderDispatcher().getRenderer(door).render(door, 0, pose, type -> {
                doorLayer = type;
                pendingDoor = shared.getBuffer(type);
                return pendingDoor;
            }, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } else {
            opaqueOnMain = false;
            var vertices = GlowDepth.opaque(shared, OPAQUE_TARGET_PROBE);
            vertices.addVertex(0, 0, 0);
            vertices.addVertex(1, 0, 0);
            vertices.addVertex(1, 1, 0);
            vertices.addVertex(0, 1, 0);
        }
        previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        previousBindings = new FramebufferBindings();
        probeTarget = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, probeTarget);
        RenderSystem.viewport(41, 23, 47, 31);
    }
    @SubscribeEvent(priority=EventPriority.NORMAL) public static void before(RenderLevelStageEvent e)throws Exception{
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||!prepared||wait<100||captured)return;
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=probeTarget
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=probeTarget
                || !Arrays.equals(viewport, new int[]{41, 23, 47, 31}))
            throw new AssertionError("World depth capture lost the previous framebuffer bindings or viewport");
        previousBindings.close();
        if(Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(RenderType.glint())!=pendingGlint)
            throw new AssertionError("World effect submitted another renderer's pending batch");
        if((stage & 1)==0 && Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(doorLayer)==pendingDoor)
            throw new AssertionError("World depth captured before the sliding door batch");
        if((stage & 1)!=0 && !opaqueOnMain)
            throw new AssertionError("Opaque effect geometry was not submitted to the main target and viewport");
        boolean hasLens=GravitationalLensing.hasSources();
        if(!hasLens)throw new AssertionError("Spindle lens source not registered");
        if ((Minecraft.getInstance().levelRenderer.getTranslucentTarget()!=null) != (MODES[stage/3]==net.minecraft.client.GraphicsStatus.FABULOUS)) {
            throw new AssertionError("Requested graphics pipeline not active");
        }
        before=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget());
        previousBindings = new FramebufferBindings();
        GlStateManager._backupGlState(previousState);
        previousShader = RenderSystem.getShader();
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, probeTarget);
        RenderSystem.viewport(7, 9, 11, 13);
        disturbState();
    }
    private static void disturbState() {
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.depthFunc(GL11.GL_GREATER);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void after(RenderLevelStageEvent e)throws Exception{
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES||before==null)return;
        try {
            int[] viewport = new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            if(GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)!=previousRead
                    || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=probeTarget
                    || !Arrays.equals(viewport, new int[]{7, 9, 11, 13}))
                throw new AssertionError("Lens pass changed the caller's framebuffer bindings or viewport");
            checkState();
        } finally {
            previousBindings.close();
            GlStateManager._restoreGlState(previousState);
            RenderSystem.setShader(()->previousShader);
            GlStateManager._glDeleteFramebuffers(probeTarget);
        }
        if(Minecraft.useShaderTransparency())compare();else awaitingTerrain=true;
    }
    private static void checkState() {
        if(!GL11.glIsEnabled(GL11.GL_BLEND) || GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
                || GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK) || GL11.glGetInteger(GL11.GL_DEPTH_FUNC)!=GL11.GL_GREATER
                || RenderSystem.getShader()!=GameRenderer.getPositionColorShader())
            throw new AssertionError("Lens pass changed the caller's blend, depth or shader state");
    }
    @SubscribeEvent(priority=EventPriority.HIGH) public static void beforeTerrain(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||!awaitingTerrain)return;
        GlStateManager._backupGlState(previousState);
        previousShader = RenderSystem.getShader();
        disturbState();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void afterTerrain(RenderLevelStageEvent e)throws Exception{
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||!awaitingTerrain)return;
        awaitingTerrain=false;
        try {
            checkState();
            if(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=Minecraft.getInstance().getMainRenderTarget().frameBufferId)
                throw new AssertionError("Terrain and lens pass did not return to the main target");
        } finally {
            GlStateManager._restoreGlState(previousState);
            RenderSystem.setShader(()->previousShader);
        }
        compare();
    }
    private static void compare() throws Exception {
        var mc=Minecraft.getInstance();var out=Path.of(System.getProperty("singulo.occlusionOutput"));Files.createDirectories(out);
        try(var after=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            before.writeToFile(out.resolve("occlusion-"+stage+"-before.png"));after.writeToFile(out.resolve("occlusion-"+stage+"-after.png"));
            int changed=0,max=0,left=0,right=0;
            for(int y=0;y<after.getHeight();y++)for(int x=0;x<after.getWidth();x++){
                int a=before.getPixelRGBA(x,y),b=after.getPixelRGBA(x,y);int d=Math.max(Math.abs((a&255)-(b&255)),Math.max(Math.abs((a>>8&255)-(b>>8&255)),Math.abs((a>>16&255)-(b>>16&255))));
                if(d>2){changed++;if(x<620)left++;if(x>660)right++;}max=Math.max(max,d);
            }
            Singulo.LOGGER.info("SINGULO_OCCLUSION_RESULT mode={} stage={} changed={} left={} right={} max={}",mc.options.graphicsMode().get(),stage,changed,left,right,max);
            if(stage%3==0&&changed>0)throw new AssertionError("Opaque wall distorted: "+changed);
            if(stage%3==1&&right>0)throw new AssertionError("Partial foreground wall distorted: "+right);
            if(stage%3!=0&&changed<100)throw new AssertionError("Visible positive control not lensed");
        }finally{before.close();before=null;captured=true;}
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e){
        if(!captured)return;
        if(++stage==MODES.length*3){Singulo.LOGGER.info("SINGULO_OCCLUSION_COMPLETE 9");Minecraft.getInstance().stop();return;}
        wait=0;requested=false;captured=false;prepared=false;
    }
}
