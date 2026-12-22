package org.pacos.base.diagnostics;

/** Immutable classloader activation metadata without runtime references. */
public record PluginClassLoaderEntry(long id, String artifact, String version, String format,
                                     PluginClassLoaderState state, long openedAt, long closedAt) {}
