package io.github.genichimaruo.singulo.client;

/** Frame-local identity linking one lens source to its own deferred glow. */
final class LensGroup {
    boolean owns(LensGroup sourceGroup) {
        return this == sourceGroup;
    }
}
