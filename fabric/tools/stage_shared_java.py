"""Reuse the upstream 1.21.1 UI without including its NeoForge entrypoint."""
import re
import sys
from pathlib import Path

root, out = map(Path, sys.argv[1:3])
package = Path("io/github/genichimaruo/singulo")


def upstream(name):
    return (root / package / name).read_text(encoding="utf-8")


def write(name, text):
    dst = out / package / name
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_text(text, encoding="utf-8", newline="\n")


for name in ("machine/GuiFrame.java", "machine/SyncedInts.java", "energy/EnergyText.java",
             "client/GuiSkin.java", "client/Popup.java", "item/UsesData.java"):
    write(name, upstream(name))

for name in ("client/Panel.java", "client/FramedScreen.java"):
    write(name, upstream(name)
          .replace("AndroidStationScreen.fit", "SharedGuiText.fit")
          .replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
          .replace("io.github.genichimaruo.singulo.Singulo.id",
                   "io.github.genichimaruo.singulo.fabric.SinguloFabric.id"))

# The kiln uses the original animated gas gauge with the registered oxygen RGB.
write("client/FluidGauge.java", upstream("client/FluidGauge.java")
      .replace("import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;\n", "")
      .replace("import net.minecraft.world.level.material.Fluid;\n", "")
      .replace("double fraction, Fluid fluid", "double fraction, int rgb, boolean gaseous")
      .replace("        int rgb = IClientFluidTypeExtensions.of(fluid).getTintColor() & 0xFFFFFF;\n", "")
      .replace("fluid.getFluidType().getDensity() < 0", "gaseous"))

# Upstream puts these two otherwise independent helpers inside an android screen.
# Fail the build if their signatures or method boundaries move rather than dropping a helper.
text = upstream("client/AndroidStationScreen.java")
methods = [re.search(rf"(?ms)^    static void {method}\(.*?^    \}}$", text)
           for method in ("fit", "fitCentered")]
if any(method is None for method in methods):
    raise SystemExit("Update SharedGuiText staging: upstream text helpers moved")
write("client/SharedGuiText.java", """package io.github.genichimaruo.singulo.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class SharedGuiText {
""" + "\n\n".join(method.group(0) for method in methods) + "\n}\n")

write("client/ThermoelectricGeneratorScreen.java", upstream("client/ThermoelectricGeneratorScreen.java")
      .replace("io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorBlockEntity",
               "io.github.genichimaruo.singulo.fabric.ThermoelectricGenerator")
      .replace("io.github.genichimaruo.singulo.machine.ThermoelectricGeneratorMenu",
               "io.github.genichimaruo.singulo.fabric.ThermoelectricGeneratorMenu")
      .replace("ThermoelectricGeneratorBlockEntity.", "ThermoelectricGenerator."))

write("client/SmesScreen.java", upstream("client/SmesScreen.java")
      .replace("io.github.genichimaruo.singulo.machine.SmesMenu",
               "io.github.genichimaruo.singulo.fabric.SmesMenu")
      .replace("io.github.genichimaruo.singulo.energy.ItemCharging.fraction",
               "io.github.genichimaruo.singulo.fabric.SmesStorage.chargeFraction")
      .replace("io.github.genichimaruo.singulo.registry.SinguloItems.NEUTRINO_SCANNER.get()",
               'net.minecraft.core.registries.BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id("neutrino_scanner"))'))

# Keep the original scanner lines, fade, camera transform and expiry. Use the matching Fabric event.
overlay = upstream("client/NeutrinoOverlay.java")
write("client/NeutrinoOverlay.java", overlay
      .replace("net.neoforged.neoforge.client.event.RenderLevelStageEvent",
               "net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext")
      .replace("static void onRenderStage(RenderLevelStageEvent event)", "public static void onRenderStage(WorldRenderContext event)")
      .replace("event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ", "")
      .replace("event.getPoseStack()", "event.matrixStack()")
      .replace("event.getCamera()", "event.camera()"))


# The cable collision profiles are loader-neutral and must stay in sync with the original art.
write("cable/CableProfile.java", upstream("cable/CableProfile.java"))
write("pipe/PipeProfile.java", upstream("pipe/PipeProfile.java"))

# Retain the original safeguards for JSON quantities and component-bearing stacks.
numbers = upstream("recipe/RecipeNumbers.java")
start, stop = numbers.index("    static final Codec<Integer> NONNEGATIVE"), numbers.index("    static final Codec<FluidStack> FLUID")
write("recipe/PortRecipeNumbers.java", numbers[:start]
      .replace("import net.neoforged.neoforge.fluids.FluidStack;\n", "")
      .replace("import io.github.genichimaruo.singulo.generated.ServerConfig;\n", "")
      .replace("class RecipeNumbers", "class PortRecipeNumbers")
      + numbers[start:stop].replace("    static final Codec<", "    public static final Codec<")
      + "    private PortRecipeNumbers() {}\n}\n")

# Original terrain grading and structure codec; replace only the loader registry reference.
write("ruin/GradedStructure.java", upstream("ruin/GradedStructure.java")
      .replace("import io.github.genichimaruo.singulo.registry.SinguloWorldgen;",
               "import io.github.genichimaruo.singulo.fabric.RuinBuilding;")
      .replace("SinguloWorldgen.GRADED.get()", "RuinBuilding.GRADED"))

# Keep the original random draws, terrain checks, bounding box, piece NBT and cache assignment.
for name in ("ruin/OrbitalDropPodStructure.java", "ruin/OrbitalDropPodPiece.java"):
    text = (upstream(name)
            .replace("import io.github.genichimaruo.singulo.registry.SinguloBlocks;\n", "")
            .replace("io.github.genichimaruo.singulo.registry.SinguloWorldgen",
                     "io.github.genichimaruo.singulo.fabric.OrbitalRuins")
            .replace("SinguloWorldgen.ORBITAL_DROP_POD_PIECE.get()", "OrbitalRuins.PIECE")
            .replace("SinguloWorldgen.ORBITAL_DROP_POD.get()", "OrbitalRuins.TYPE")
            .replace("SinguloBlocks.RUIN_GLASS.get()", 'OrbitalRuins.block("broken_ruin_glass")'))
    text = re.sub(r"SinguloBlocks\.([A-Z_]+)\.get\(\)",
                  lambda m: f'OrbitalRuins.block("{m[1].lower()}")', text)
    write(name, text)

# The loot table writes real program source. Preserve the component limit, parser,
# title, line count and errors. The client editor and station execution are separate ports.
for unit in ("Builtins", "Code", "Compiler", "Lexer", "Library", "Program", "ProgramCardItem",
             "ProgramError", "ProgramMemoryPool", "Values", "Vm"):
    name = f"android/program/{unit}.java"
    text = upstream(name).replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
    if unit == "ProgramCardItem":
        start = text.index("    @Override\n    public InteractionResultHolder")
        end = text.index("    @Override\n    public void appendHoverText", start)
        text = (text[:start] + text[end:]).replace(
            "io.github.genichimaruo.singulo.registry.SinguloComponents",
            "io.github.genichimaruo.singulo.fabric.OrbitalRuins").replace("SinguloComponents.PROGRAM.get()", "OrbitalRuins.PROGRAM")
    write(name, text)

# Vanilla keeps ShapedRecipe.pattern package-private. Keep the original recipe for
# codec round-trips and expose the same grid to its Fabric subclass via public getters.
write("recipe/ProgramCardCopyRecipe.java", upstream("recipe/ProgramCardCopyRecipe.java")
      .replace("io.github.genichimaruo.singulo.registry.SinguloRecipes",
               "io.github.genichimaruo.singulo.fabric.OrbitalRuins")
      .replace("SinguloRecipes.PROGRAM_CARD_COPY.get()", "OrbitalRuins.CARD_COPY")
      .replace("    private ProgramCardCopyRecipe(", "    private final ShapedRecipe original;\n\n    private ProgramCardCopyRecipe(")
      .replace("recipe.pattern", "new net.minecraft.world.item.crafting.ShapedRecipePattern("
               "recipe.getWidth(), recipe.getHeight(), recipe.getIngredients(), java.util.Optional.empty())")
      .replace("recipe.showNotification());", "recipe.showNotification());\n        original = recipe;")
      .replace("ProgramCardCopyRecipe::new, r -> r)", "ProgramCardCopyRecipe::new, r -> r.original)"))

write("monitor/StatusLampBlock.java", upstream("monitor/StatusLampBlock.java")
      .replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
      .replace("import io.github.genichimaruo.singulo.monitor.StatusProbe.Status;",
               "import io.github.genichimaruo.singulo.fabric.StatusProbe;\n"
               "import io.github.genichimaruo.singulo.fabric.StatusProbe.Status;\n"
               "import io.github.genichimaruo.singulo.fabric.ShieldTower;")
      .replace("Status.of(StatusProbe.read(level, target(pos, state)))", "StatusProbe.read(level, target(pos, state))")
      .replace("!HoloSignBlock.allowed(server, pos, sp)",
               "sp.isSpectator() || !sp.isAlive() || !server.mayInteract(sp, pos) || ShieldTower.locked(server, pos, sp)"))

# Original cache gameplay. Only the loader hooks and unsupported balancing
# overrides differ. Guarded sites are not staged until their guards and loot exist.
for name in ("ruin/RuinCacheBlock.java", "ruin/RuinCacheBlockEntity.java", "item/SinguloItem.java"):
    text = (upstream(name)
            .replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
            .replace("import io.github.genichimaruo.singulo.Singulo;", "import io.github.genichimaruo.singulo.fabric.SinguloFabric;")
            .replace("import io.github.genichimaruo.singulo.generated.GeneratedContent;\n", "")
            .replace("import io.github.genichimaruo.singulo.generated.ServerConfig;\n", "")
            .replace("import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;",
                     "import io.github.genichimaruo.singulo.fabric.RuinCaches;")
            .replace("SinguloBlockEntities.RUIN_CACHE.get()", "RuinCaches.CACHE_TYPE")
            .replace("Singulo.id(path)", "SinguloFabric.id(path)"))
    if name.endswith("RuinCacheBlockEntity.java"):
        # Only isolated real guardian cores use this lazy identity. Ordinary caches keep their established save format.
        text = text.replace("    private int reconstructionRevision;", """    private int reconstructionRevision;
    private java.util.UUID fabricGuardianVault, fabricGuardianOwner;

    public java.util.UUID bindGuardianVault(java.util.UUID owner) {
        if (placedByPlayer || fabricGuardianOwner != null && !fabricGuardianOwner.equals(owner)) return null;
        if (fabricGuardianVault == null) fabricGuardianVault = java.util.UUID.randomUUID();
        fabricGuardianOwner = owner;
        setChanged();
        return fabricGuardianVault;
    }

    public boolean hasGuardianVault(java.util.UUID owner, java.util.UUID identity) {
        return !placedByPlayer && identity != null && identity.equals(fabricGuardianVault) && owner.equals(fabricGuardianOwner);
    }
""")
        text = text.replace('        tag.putString("ruin", ruin);', """        if (fabricGuardianVault != null) tag.putUUID("fabric_guardian_vault", fabricGuardianVault);
        if (fabricGuardianOwner != null) tag.putUUID("fabric_guardian_owner", fabricGuardianOwner);
        tag.putString("ruin", ruin);""")
        text = text.replace('        ruin = tag.getString("ruin");', """        ruin = tag.getString("ruin");
        fabricGuardianVault = tag.hasUUID("fabric_guardian_vault") ? tag.getUUID("fabric_guardian_vault") : null;
        fabricGuardianOwner = tag.hasUUID("fabric_guardian_owner") ? tag.getUUID("fabric_guardian_owner") : null;""")
        text = text.replace("        return ChestMenu.threeRows(containerId, inventory, this);",
                            "        return isSealed() ? null : ChestMenu.threeRows(containerId, inventory, this);")
        text = text.replace("    protected AbstractContainerMenu createMenu", "    protected @org.jetbrains.annotations.Nullable AbstractContainerMenu createMenu")
        text = text.replace("    public int getContainerSize() {", """    public boolean stillValid(Player player) {
        return !isSealed() && super.stillValid(player);
    }

    @Override
    public int getContainerSize() {""")
        # The worldless overload remains the base duration. Use the explicit level even
        # for a restored cache which has not been attached to its chunk yet.
        text, attached = re.subn(r"        return regenTicks\(ruin\);", """        return regenTicksFor(level);
    }

    private long regenTicksFor(net.minecraft.world.level.Level source) {
        if ("observation_post".equals(ruin) && source instanceof ServerLevel server) {
            return RuinCaches.observationRegenTicks(server.getServer());
        }
        return regenTicks(ruin);""", text)
        text, due = re.subn(r"        long regen = regenTicks\(\);", "        long regen = regenTicksFor(level);", text)
        text, defaults = re.subn(r"(?s)        double mult = \(ServerConfig\.SPEC.*?return mult <= 0 .*?;", '''        int days = switch (ruin) {
            case "culture_facility", "final_lab", "sunken_reactor", "hangar" -> 14;
            default -> 7;
        };
        return days * TICKS_PER_DAY;''', text)
        text, loot = re.subn(r"(?s)        List<ItemStack> loot = table.getRandomItems\(params\);.*?return loot;",
                             "        return table.getRandomItems(params);", text)
        if (attached, due, defaults, loot) != (1, 1, 1, 1):
            raise SystemExit("Update Fabric cache staging: upstream balance hooks moved")
    write(name, text)

write("item/DecodedRecordItem.java", upstream("item/DecodedRecordItem.java"))


# Loader-neutral original facility blocks: keep state, geometry and movement
# behavior shared rather than maintaining divergent reimplementations.
for name in ("ruin/lab/LabDecorBlock.java", "ruin/lab/LabFacingBlock.java",
             "ruin/lab/LabPoweredBlock.java", "ruin/lab/InstrumentPanelBlock.java",
             "ruin/lab/LabTerminalBlock.java", "ruin/FactoryConveyorBlock.java"):
    write(name, upstream(name).replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable"))

# Preserve the original printer controls and animation; adapt only loader-specific APIs.
write("client/FoodPrinterScreen.java", upstream("client/FoodPrinterScreen.java")
      .replace("io.github.genichimaruo.singulo.registry.SinguloItems", "io.github.genichimaruo.singulo.food.FoodItems")
      .replace("SinguloItems.FOOD_CARTRIDGE.get()", "FoodItems.CARTRIDGE"))
write("client/FoodPrinterRenderer.java", upstream("client/FoodPrinterRenderer.java")
      .replace("io.github.genichimaruo.singulo.machine.AbstractMachineBlock",
               "net.minecraft.world.level.block.state.properties.BlockStateProperties")
      .replace("AbstractMachineBlock.FACING", "BlockStateProperties.HORIZONTAL_FACING")
      .replace("AbstractMachineBlock.LIT", "BlockStateProperties.LIT")
      .replace("be.items().getStackInSlot(", "be.items().getItem(")
      .replace("FxDraw.glow(buffers)", "solid")
      .replace("LightTexture.FULL_BRIGHT, pasteColor(food), 220", "LightTexture.FULL_BRIGHT, pasteColor(food)"))

# The pinned Handbook UI is shared with NeoForge. Only replace loader-specific APIs.
def handbook_source(name):
    return (upstream(name)
            .replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable")
            .replace("import io.github.genichimaruo.singulo.Singulo;",
                     "import io.github.genichimaruo.singulo.fabric.SinguloFabric;")
            .replace("Singulo.MODID", '"singulo"')
            .replace("Singulo.", "SinguloFabric."))


for name in ("supporter/SupporterCredits.java", "client/SupporterRoster.java", "client/SupporterPlaque.java"):
    write(name, handbook_source(name))

# The multiblock layout registry has not been ported. Keep its authored text,
# navigation and discovery checks without instantiating a projector or dummy blocks.
screen = handbook_source("client/HandbookScreen.java")
for start, stop in (("    @org.jetbrains.annotations.Nullable private HandbookBlueprint", "    @org.jetbrains.annotations.Nullable private Component hoveredNote"),
                    ("            if (visual.blueprint() != null)", "            for (HandbookVisual.Row row"),
                    ("            if (!contents && !details && blueprint != null)", "            for (LinkArea area")):
    begin = screen.index(start)
    screen = screen[:begin] + screen[screen.index(stop, begin):]
screen = (screen.replace("        blueprint = null;\n", "")
          .replace(" || visual.blueprint() != null", "")
          # When the projector's only link is still locked, show its text instead of a blank overview.
          .replace("boolean route = visual != null && !visual.links().isEmpty();",
                   "boolean route = visual != null && visual.links().stream().anyMatch(targets::containsKey);")
          .replace("ClientRecords.decoded()", "io.github.genichimaruo.singulo.ruin.AncientRecords.decoded(Minecraft.getInstance().player)")
          .replace("adv.progress.get(holder)",
                   "((io.github.genichimaruo.singulo.fabric.mixin.HandbookProgressAccessor) adv).singulo$progress().get(holder)")
          .replace("record Chapter(Component title, ItemStack icon,", "record Chapter(Component title, HandbookIcon icon,")
          .replace('icon(c.get("icon").getAsString())', 'HandbookIcon.of(c.get("icon").getAsString())')
          .replace('icon("singulo:crystal_memory")', 'HandbookIcon.of("singulo:crystal_memory")'))
start = screen.index("    private static ItemStack icon(String id)")
screen = screen[:start] + screen[screen.index("    private Page textPage(", start):]
for item in ("BOOK", "WRITABLE_BOOK", "NAME_TAG"):
    screen = screen.replace(f"new ItemStack(Items.{item})", f"new HandbookIcon(new ItemStack(Items.{item}), null)")
screen, changed = re.subn(r"g\.renderItem\(([^,\n]+\? [^,\n]+\.icon(?:\(\))?), ", r"(\1).draw(g, ", screen)
if changed != 3:
    raise SystemExit("Handbook heading, sidebar or destination icon changed")
write("client/HandbookScreen.java", screen)

visual = (handbook_source("client/HandbookVisual.java")
          .replace("import io.github.genichimaruo.singulo.multiblock.Blueprints;",
                   "import io.github.genichimaruo.singulo.fabric.FluidCanister;\n"
                   "import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;")
          .replace(" @Nullable Blueprints.Kind blueprint,", "")
          .replace('                json.has("blueprint") ? Blueprints.Kind.byId(json.get("blueprint").getAsString()) : null,\n', "")
          .replace("record HandbookVisual(ItemStack icon,", "record HandbookVisual(HandbookIcon icon,")
          .replace('item(json.get("icon").getAsString())', 'HandbookIcon.of(json.get("icon").getAsString())')
          .replace("fluid.getFluidType().getDescription()", "FluidCanister.fluidName(FluidVariant.of(fluid))")
          .replace("FluidDraw.fill(g, fluid, cx - 7, y + 1, 14, 14);",
                   "g.fill(cx - 7, y + 1, cx + 7, y + 15, 0xFF000000 | FluidCanister.color(FluidVariant.of(fluid)));"))
write("client/HandbookVisual.java", visual)
