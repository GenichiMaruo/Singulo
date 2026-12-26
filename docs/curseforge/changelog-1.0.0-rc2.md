## Singulo 1.0.0-rc2

This Beta for Minecraft 1.20.1 (Forge and NeoForge) includes fixes since 1.0.0-rc1. Back up your world before updating. Singulo Arsenal 0.5.0 and Applied Singulo 0.3.0 require RC1. If you use either, wait until its RC2-compatible update is available for your Minecraft version and loader, then update them together.

### Machines and transport
- Item and fluid transfers now check that the destination is still connected. If a chest or tank is replaced mid-transfer, the sender keeps the undelivered portion.
- Cables hold on to energy already drawn when a receiver disappears and deliver it once a receiver is available again. Pumps avoid charging for transfers that never happened.

### Mining and base defense
- Mining androids can return when trapped under cave ceilings. If one was already stranded in an existing world, recall it from its station and allow about 15 seconds.
- Raids now continue at the build height limit. Troops can bridge gaps to elevated beacons, and stranded units withdraw to free space for reinforcements.

### Rendering and sound
- Improved mob movement and equipment rendering. Androids remain visible behind the glow of Mk2 and Mk3 armor plates.
- The Jet Forge startup warning is now a rising siren. The Penrose reactor hum is quieter and audible within 32 blocks.
