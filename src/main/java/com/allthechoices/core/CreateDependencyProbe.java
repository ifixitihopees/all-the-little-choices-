package com.allthechoices.core;

/**
 * Build-time proof that the Create 6.0 compileOnly dependency resolves and
 * our code can compile against its API. This class is never loaded at runtime
 * (the static field is only initialized if something explicitly loads it),
 * so it is safe to keep in a compileOnly setup.
 */
public final class CreateDependencyProbe {
    private CreateDependencyProbe() {}

    /** Touches a real Create class so javac must link against the Create jar. */
    public static final Class<?> CREATE_MARKER = com.simibubi.create.AllBlocks.class;
}
