package org.pacos.testsupport.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.vaadin.flow.component.dialog.Dialog;

import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

public final class DialogLifecycleRules {

    private DialogLifecycleRules() {
    }

    public static void verify(String packageName) {
        verify(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages(packageName));
    }

    static void verify(JavaClasses importedClasses) {
        classes().should(new ArchCondition<JavaClass>("open auxiliary dialogs through OwnedDialogs") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                Stream.concat(item.getMethodCallsFromSelf().stream(),
                                item.getMethodReferencesFromSelf().stream())
                        .filter(call -> (call.getTarget().getName().equals("open")
                                && call.getTarget().getRawParameterTypes().isEmpty())
                                || (call.getTarget().getName().equals("setOpened")
                                && call.getTarget().getRawParameterTypes().size() == 1
                                && call.getTarget().getRawParameterTypes().getFirst().isEquivalentTo(boolean.class)))
                        .filter(call -> call.getTargetOwner().isAssignableTo(Dialog.class))
                        .filter(call -> !call.getTargetOwner().isAssignableTo("org.pacos.base.window.DesktopWindow"))
                        .forEach(call -> events.add(SimpleConditionEvent.violated(item, call.getDescription())));
            }
        }).check(importedClasses);
    }
}
