package io.github.genichimaruo.singulo.platform.capabilities;

@FunctionalInterface
public interface ICapabilityInvalidationListener {
    /** Return true to keep listening after the target changes. */
    boolean onInvalidate();
}
