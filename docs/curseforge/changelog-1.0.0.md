## Singulo 1.0.0

Singulo leaves Beta. This is the first stable release for Minecraft 26.1.2 (NeoForge). Existing worlds carry over, but back up your world before updating.

**Add-on compatibility:** If you use Singulo Arsenal or Applied Singulo, install a version that lists support for Singulo 1.0.0 on your Minecraft version, and update everything together.

### Changes since 1.0.0-rc3
- Androids have a new outfit slot with fifteen outfits: long uniform skirt, classic maid dress, sailor uniform, hakama, lab coat, mechanic overalls, hoodie and shorts, starry dress, stage outfit, harlequin doll dress, fluffy winter coat, fluffy loungewear with shorts, a down jacket with denim shorts, a cardigan with a plaid miniskirt, and a slouchy cable-knit sweater. The stage outfit and the doll dress are asymmetrical. They are for looks only and work with armor plates and backpacks.
- 24 new android decorations:
  - Head: orbit ring, astronaut helmet, mini top hat, casquette, and headbands with deer antlers, dragon horns, imp horns, or floppy dog, bear or fox ears
  - Face: fox mask, lollipop
  - Neck and back: wind-up key, shoulder chick, starry capelet, ruffled collar
  - Waist: test tube belt, strawberry pochette, and fox, curly dog, imp and dragon tails
  - Hand: bottled black hole, sheep hug pillow
- The umbrella and bunny tail have cleaner shapes with angled faces instead of stacked steps.
- Androids no longer greet each other with deep bows. They raise a hand or tilt their head, only when they meet again after a while, and finish work with a quick nod. The Katana Android now ends a fight with its blade held high.
- Android combat and work motions are cleaned up. Feet stay on the ground, raised arms no longer cut through the head, the Axe Android swings with both hands on the shaft, sword thrusts and sweeps point the blade where they strike, and scythe swings no longer pass through the body. Timing, reach and damage are unchanged.
- Aprons and other layered skirts no longer show dark patches when an android kneels or lunges.
- Androids have ten new things to do in their free time.
  - Anywhere, once in a while: stretching, fussing over their outfit, tapping their toes, yawning (mostly at night) and running a quick self-check.
  - Around their station: humming and dancing (next to a playing jukebox if there is one), petting small animals, reading a hologram, playing rock-paper-scissors, and throwing snowballs at each other in the snow. Snowballs do no damage and leave the terrain alone.
- Androids at their station no longer give up on a pastime because they stopped one block short of the spot.
- Capes now drape over backpacks and skirts, spread out on the floor when an android sits, and are worn short above a long tail.
- New Android Tailoring Table: every android decoration and outfit is now made here instead of on a crafting table (the teacup is still fired in a furnace), so the recipes no longer clash with other mods. The ingredients are unchanged. Pick an item from the list to lay out its materials and see it worn in the mirror. It needs no power.
  - Android Recipe Cards that craft decorations stop working, because androids cannot use this table. No materials are lost.
- The RGB Dye Station has a new look that pairs with the tailoring table: both are now little workbenches with a face that blinks and looks around, and every side shows what the block does.
- All 39 can be dyed. Decorations your androids already wear stay on.
- Viewing a Medic Android with a backpack in its screen no longer crashes the game.
- The glow around the Blade Android sword no longer flickers on its gauntlet.
- Removing or updating another mod no longer empties the whole Dimensional Pocket, and no longer deletes Android Work Consoles or working androids that were using its items. Only the removed items are lost.
- Genesis Engine, P-Reactor, Keraunos Tower, Wormhole Generator and other machine sounds now fade out with distance. The Genesis Engine alarm used to sound almost as loud 64 blocks away as it did next to the engine.
- With Iris shader packs, black holes now bend only the scenery behind them, as they do without shaders. Blocks in front used to be bent too, and distant black holes showed through Jet Forge jets.
- The distortion around black holes no longer wobbles against the scenery while you walk, with or without shaders.
- The Horizon Warden now drops Exotic Matter and H-Condensate for each challenger, like the other bosses. The vault contents are unchanged.
- The Nine Tails light cannon no longer holds you in place, so you can walk out of the beam. The beam is also thinner, in both looks and hit area, and is drawn like the Accretion Jet Forge beam.
- The Cryogenic Turbine no longer loses liquid nitrogen or an empty cartridge when it cannot take both. The cartridge waits in the input slot instead. Renamed cartridges keep their name when filled or emptied.
- Worlds from Minecraft 1.21.1 now keep everything Singulo saved for the world: wormhole links, drone ports and cargo in flight, your galaxies, observatory records, items held for android orders and more. They used to start empty on this version. If you already opened such a world here with a release candidate, open a backup from 1.21.1 again to get them back.
- Worlds now remember which Singulo versions have opened them. `/singulo world` shows the list, which helps with bug reports. Opening a world with an older version than last time writes a warning to the log.
- Spectators can no longer move materials into a machine with the JEI transfer button.

### Coming from 0.30.1 or earlier?
The biggest changes from the three release candidates:
- **Power:** machines now run in proportion to the power they receive, and the late-game parts moved from the crafting table to the Precision Assembler. The Genesis Engine needs more power than before.
- **Galaxies:** the universes you create are drawn as nebulae and stars, and shine larger in your night sky.
- **Sound:** every sound effect has been remade.
- **Androids:** a new android to discover, 33 new decorations, fifteen outfits, and a clearer charge display.
- **Handbook:** 127 pages, with pictures of your first workshop and shopping lists.
- **Reliability:** items, fluids and energy stay with the sender when a chest, tank or cable is replaced mid-transfer.
- **Frame rate:** glow effects, galaxies and Jet Forge jets are much cheaper to draw.
- **Cameras:** camera monitors and dome cameras show their picture. Before, the screens stayed black or the game closed.

Full notes are in the changelogs of 1.0.0-rc1, rc2 and rc3.
