## Singulo 1.0.0-rc1

This is a release candidate for 1.0.0, for Minecraft 1.20.1 (Forge and NeoForge). **Back up your world before updating.** Reports about anything that breaks or feels off are very welcome.

**Add-on compatibility:** Singulo Arsenal 0.4.2 and Applied Singulo 0.2.8 do not load with Singulo 1.0.0-rc1. If you use either add-on, stay on Singulo 0.30.1 until a compatible add-on build is available.

### New android
- The Scythe Android "Eclipse" gathers enemies into one place and cuts them down together. With three of your androids of different kinds nearby, she can lead a joint finisher. Look for her design near the very end of the story.

### Android decorations
- Nine new decorations: Headphones, Glowing Visor, Mechanical Wings and Tool Pouch, plus a cute set with a Bunny Ear Headband, Heart Glasses, Bell Choker, Teddy Bear and Bunny Tail. They are made on a crafting table, can be dyed, and are for looks only.

### Galaxies
- Galaxies born from the Genesis Engine are now drawn as nebulae and stars, and look the same in the engine, on hologram projectors, in the ending and in the night sky. Galaxies in existing worlds keep their shape and color.
- The star clusters of irregular galaxies are now linked into one lopsided swirl around the center instead of being scattered. Irregular galaxies you already have change to the new arrangement.
- Galaxies in the night sky are 1.5 times larger, and are spaced further apart so that they never overlap each other or the moon.
- A new galaxy waits for a clear night and pauses its reveal while you have a screen open or cannot see, so you do not miss it.
- Galaxies in the night sky no longer sway apart from the stars and the moon while you walk.
- Galaxy projectors shine brightly even in daylight, and clouds and warped space behind a displayed galaxy no longer show through it. The black hole of a singularity galaxy now looks like one solid object from every angle.
- New client settings: `galaxyBrightness`, `galaxySaturation`, `galaxyStarDensity` and `galaxyLightweight`.

### Sound
- Every Singulo sound effect has been remade. Machines, androids and bosses that used to share sounds can now be told apart, and boss warning sounds match their attacks.
- Quiet sounds with a long range, such as an android assembling its railgun or the Echo Sentinel aiming its lance, are no longer cut off 16 blocks away.

### Balance and power
- Machines now run in proportion to the power they receive. Half the power means half the speed for the same total energy, and progress is kept during an outage. Jet forge firing and Genesis stabilization still lose efficiency when underpowered.
- In new worlds, the Genesis Engine needs 2.25 TFE to kindle (was 1.5) and 150 MFE/t to stabilize (was 100), accepts up to 1.5 GFE/t, and mass synthesis costs 1.5 times as much. Existing worlds move to the new values once, on first load, unless any of these four settings was changed.
- 26 late-game machines and parts moved from the crafting table to the Precision Assembler. Their ingredients are the same, except that Reflector Panels need one Mirror Plate for every four.
- Controllers, machines and Mk2/Mk3 gear of stage 3 and above take more power to assemble: 2,000, 20,000 and 100,000 FE/t at stages 3, 4 and 5.
- Low- and high-gravity panels, Zero-G blocks and the Panel Power Receiver are available from stage 2. The Motion Detection Camera uses an observer instead of a sculk sensor, and Unfired Ceramic needs half as much flint.
- A thermoelectric generator on a campfire no longer evaporates the water source next to it.

### Guides and screens
- The handbook has grown to 127 pages, with pictures of your first workshop, shopping lists, and pages on cameras, artificial skies and recovering old facilities.
- Generators, catalysts, the reactor and the Genesis Engine explain on screen what they are waiting for and how long it will take.
- The Android Work Console has an Assembler mode for recording Precision Assembler recipes. Recipe Cards for recipes that changed are updated on their own while they sit in a Recipe Rack.
- Singulo no longer announces the Singulo Arsenal add-on in chat.

### Performance and fixes
- Camera feeds no longer freeze the game for a moment every second or so. The more cameras you watched, the worse it was.
- Opening and leaving a world is much quicker on Minecraft 1.20.1, because the game no longer works out the shapes of cables and pipes again every time. It could stop for ten seconds or more.
- On Minecraft 1.20.1, looking away from a camera monitor and back no longer makes the game use a little more memory each time.
- Security cameras no longer lose their picture while The Last Archivist is in view, and the glow around bosses now faces the camera that is filming it.
- Panoramic feeds at high quality are much lighter with shader packs, and large walls of artificial sky and Rayleigh panels take less time to draw.
- Flying androids no longer get stuck at a corner and skip blocks while mining an open pit.
- On Minecraft 1.20.1, sandstone, concrete, concrete powder, music discs and scutes can now be made by mass synthesis.
- On Minecraft 1.20.1, a guard returning to its station no longer walks through an android standing right in front of it.

### For modpack makers
- The recipes that moved to the Precision Assembler have new IDs (`precision_assembler/...` instead of `crafting/...`). Update any data pack or script that refers to the old ones.
