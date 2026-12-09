# 0.26.0 release JAR (Minecraft 1.20.1)

This port follows the Java-only release design of [PR #122](https://github.com/GenichiMaruo/Singulo/pull/122). It removes the native loader and native binaries, and uses the normal legacy Forge/NeoForge production remap without the old ASM, PNG or JSON optimizers. Both exact production JARs are checked for archive integrity, native content and retained javac debug information. The distribution change does not imply any particular CurseForge moderation outcome.

The measurements in the 1.21.1 release notes apply to that game version, not this port.
