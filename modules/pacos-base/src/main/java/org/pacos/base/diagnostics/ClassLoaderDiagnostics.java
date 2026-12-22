package org.pacos.base.diagnostics;

import java.util.List;

/** Read-only snapshot of plugin classloader activations. */
public interface ClassLoaderDiagnostics {
    List<PluginClassLoaderEntry> snapshot();
}
