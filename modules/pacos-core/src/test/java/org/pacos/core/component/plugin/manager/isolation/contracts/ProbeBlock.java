package org.pacos.core.component.plugin.manager.isolation.contracts;

import java.util.List;

import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.data.binder.Binder;
import org.pacos.base.automation.BlockFormHandler;
import org.pacos.base.automation.BlockMetadata;
import org.pacos.base.automation.ExecutableBlock;
import org.pacos.base.automation.ProcessVariableManager;
import org.pacos.base.automation.ResultVariable;
import org.vaadin.addons.variablefield.data.Scope;

public final class ProbeBlock implements ExecutableBlock<Void> {

    @Override
    public BlockMetadata basicData() {
        return new Metadata();
    }

    @Override
    public BlockFormHandler<Void> blockForm() {
        return new Form();
    }

    @Override
    public void execute(ProcessVariableManager variables, Void model, List<Scope> scopes) {
        variables.setVariable("result", "executed");
    }

    public static final class Metadata implements BlockMetadata {

        @Override
        public String name() {
            return "Isolation probe";
        }

        @Override
        public String blockType() {
            return "isolationProbe";
        }

        @Override
        public String[] group() {
            return new String[]{"PoC"};
        }

        @Override
        public ResultVariable[] resultVariables() {
            return new ResultVariable[0];
        }
    }

    public static final class Form implements BlockFormHandler<Void> {

        @Override
        public Class<Void> beanClass() {
            return Void.class;
        }

        @Override
        public Binder<Void> createForm(VerticalLayout layout, List<Scope> scopes) {
            return new Binder<>();
        }

        @Override
        public Void writeBean(Binder<?> binder) {
            return null;
        }
    }
}
