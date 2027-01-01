package io.github.genichimaruo.singulo.platform.items.wrapper;

import io.github.genichimaruo.singulo.platform.items.ItemStackHandler;

/** Explicitly closed automation port, e.g. a sealed cache. */
public final class EmptyItemHandler extends ItemStackHandler {
    public static final EmptyItemHandler INSTANCE = new EmptyItemHandler();
    private EmptyItemHandler() { super(0); }
}
