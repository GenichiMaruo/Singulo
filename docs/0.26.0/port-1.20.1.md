# Minecraft 1.20.1 port

Targets the same Forge and NeoForge legacy branches used by Singulo 0.25.1. Port source: [#122](https://github.com/GenichiMaruo/Singulo/pull/122), gameplay snapshot `add216cbd8c65e77114048ceebf3962b0328ffec`. The trailer and separately reviewed rendering fixes are not pulled into this port.

- The legacy client/server packet channel was versioned for the added packets and monitor history. Action and text/list-size checks run on the game thread.
- Minecraft 1.20.1 uses stack NBT for diagnostics settings and rebuild loot, and legacy placement hooks and inventory / save APIs.
- Both loader builds use the Java-only distribution. The normal legacy reobfuscation/remapping is required by the loaders; the distribution no longer rewrites classes or recompresses resources with a custom task.
- Legacy terrain composition retains the 0.25.1 Forge/NeoForge paths. The Leviathan trail cap removes entries with deque removal, not the collection's object-removal overload.
- The PR is for review only; run full validation and review this branch independently before any release decision.
