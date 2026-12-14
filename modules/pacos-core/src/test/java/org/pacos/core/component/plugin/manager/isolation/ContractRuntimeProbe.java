package org.pacos.core.component.plugin.manager.isolation;

import java.util.List;

import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.automation.ProcessVariableManager;
import org.pacos.base.component.setting.SettingTab;

public interface ContractRuntimeProbe extends AutoCloseable {

    List<SettingTab> settings();

    List<ExecutableBlock<?>> blocks();

    String saveState(String pluginId);

    void invoke(ExecutableBlock<?> block, ProcessVariableManager variables) throws Exception;

    void prepareShutdown();

    boolean active();

    @Override
    void close();
}
