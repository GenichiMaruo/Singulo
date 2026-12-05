package io.github.genichimaruo.singulo.client;

/** Resolves Singulo's world lightmap to its 16×16 natural-light copy, leaving external textures alone. */
public interface NaturalLightmap {
    int singulo$naturalTexture(int requestedTexture);
}
