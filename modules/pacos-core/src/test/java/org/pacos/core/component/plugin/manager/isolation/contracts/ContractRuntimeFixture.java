package org.pacos.core.component.plugin.manager.isolation.contracts;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.automation.ProcessVariableManager;
import org.pacos.base.component.setting.SettingTab;
import org.pacos.base.component.tab.TabSheetStateKey;
import org.pacos.base.component.tab.TabSheetStateStore;
import org.pacos.base.listener.PluginShutdownPreparation;
import org.pacos.core.component.plugin.manager.isolation.ContractRuntimeProbe;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

public final class ContractRuntimeFixture implements ContractRuntimeProbe {

    private final AnnotationConfigApplicationContext context;

    public ContractRuntimeFixture(TabSheetStateStore store, AtomicBoolean busy) {
        context = new AnnotationConfigApplicationContext();
        try {
            context.setClassLoader(getClass().getClassLoader());
            context.registerBean(TabSheetStateStore.class, () -> store);
            context.registerBean(SettingTab.class, ProbeSettingTab::new);
            context.registerBean(ProbeBlock.class);
            context.registerBean(PluginShutdownPreparation.class, () -> () -> {
                if (busy.get()) {
                    throw new IllegalStateException("Plugin resources are busy");
                }
            });
            context.refresh();
            if (context.getParent() != null) {
                throw new IllegalStateException("Unexpected context parent");
            }
        } catch (RuntimeException | Error failure) {
            context.close();
            throw failure;
        }
    }

    @Override
    public List<SettingTab> settings() {
        return List.copyOf(context.getBeansOfType(SettingTab.class).values());
    }

    @Override
    public List<ExecutableBlock<?>> blocks() {
        return List.of(context.getBean(ProbeBlock.class));
    }

    @Override
    public String saveState(String pluginId) {
        return context.getBean(TabSheetStateStore.class)
                .save(new TabSheetStateKey(pluginId, "probe"), 1, "{}", null);
    }

    @Override
    public void invoke(ExecutableBlock<?> block, ProcessVariableManager variables) throws Exception {
        block.execute(variables, List.of(), "{}");
    }

    @Override
    public void prepareShutdown() {
        context.getBeansOfType(PluginShutdownPreparation.class).values()
                .forEach(PluginShutdownPreparation::prepareForShutdown);
    }

    @Override
    public boolean active() {
        return context.isActive();
    }

    @Override
    public void close() {
        context.close();
    }
}
