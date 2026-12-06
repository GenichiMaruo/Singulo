package io.github.genichimaruo.singulo.client;

/** Selects the cutoff for the existing single-depth translucent terrain buffer. */
final class LensTerrainDepth {
    private float nearestJet = 1F;
    private float terrain = 1F;
    private float nearestWorld = 1F;
    private float farthestWorld;

    void include(float depth, boolean jetOwned, boolean terrainAware) {
        if (!(depth > 0F && depth < 1F)) return;
        nearestWorld = Math.min(nearestWorld, depth);
        farthestWorld = Math.max(farthestWorld, depth);
        if (jetOwned) nearestJet = Math.min(nearestJet, depth);
        if (terrainAware) terrain = Math.min(terrain, depth);
    }

    float cutoff() {
        // Keep Jet Forge's established behavior for mixed scenes. A newly opted-in
        // lens can share the split only when there is no competing depth plane.
        return terrain == nearestWorld && terrain == farthestWorld ? terrain : nearestJet;
    }
}
