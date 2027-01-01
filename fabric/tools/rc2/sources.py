"""Shared mechanical import conversions, before the reviewed Fabric patches."""
from pathlib import Path

REVISION = "84f97c76d50e9779e515b5256d8733457fd6b23d"
PACKAGE = "io.github.genichimaruo.singulo"
JAVA = Path(*PACKAGE.split("."))


def convert(source):
    return (source.replace("net.neoforged.neoforge.", PACKAGE + ".platform.")
            .replace("net.neoforged.", PACKAGE + ".platform.")
            .replace("javax.annotation.Nullable", "org.jetbrains.annotations.Nullable"))


def fabric_calls(source):
    """Shared call sites for platforms that lack injected methods on vanilla classes."""
    import re
    platform = PACKAGE + ".platform."
    caps = platform + "capabilities.Capabilities."
    for receiver in ("level", "server", "stack", "context.getLevel()"):
        source = (source.replace(receiver + ".getCapability(", caps + "get(" + receiver + ", ")
                  .replace(receiver + ".invalidateCapabilities(", caps + "invalidate(" + receiver + ", ")
                  .replace(receiver + ".registerCapabilityListener(", caps + "registerListener(" + receiver + ", "))
    # Single-argument vanilla menu opens and calls to MenuOpener are left alone.
    source = re.sub(r"\b(player|sp)\.openMenu\((?=(?:this|be)\s*,|new (?:net\.minecraft\.world\.)?(?:Simple)?MenuProvider\()",
                    lambda match: platform + "Menus.open(" + match[1] + ", ", source)
    source = source.replace("Player.PERSISTED_NBT_TAG", '"PlayerPersisted"')
    source = source.replace(".getPersistentData()", ".getAttachedOrCreate(" + platform + "EntityData.PERSISTENT)")
    source = re.sub(r"(class \w+BlockEntity extends )BlockEntity\b", r"\1" + platform + "SinguloBlockEntity", source)
    return source
