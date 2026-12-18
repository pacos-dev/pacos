package org.pacos.testsupport.architecture;

import java.io.IOException;
import java.util.Set;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.vaadin.flow.component.UI;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

public final class UiOwnershipRules {

    private UiOwnershipRules() {
    }

    public static void verify(String packageName, Set<String> lifecycleBoundFields) {
        verify(new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(packageName), lifecycleBoundFields);
    }

    static void verify(JavaClasses importedClasses, Set<String> lifecycleBoundFields) {
        classes().should(new ArchCondition<JavaClass>("avoid retaining an obsolete UI") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                item.getFields().stream()
                        .filter(field -> field.getType().getAllInvolvedRawTypes().stream()
                                .anyMatch(type -> type.isAssignableTo(UI.class)))
                        .filter(field -> !lifecycleBoundFields.contains(item.getName() + "." + field.getName()))
                        .forEach(field -> events.add(SimpleConditionEvent.violated(item, field.getFullName())));
                inspectCaptures(item, events);
            }
        }).check(importedClasses);
    }

    private static void inspectCaptures(JavaClass item, ConditionEvents events) {
        String resource = "/" + item.getName().replace('.', '/') + ".class";
        try (var stream = item.reflect().getResourceAsStream(resource)) {
            if (stream == null) {
                events.add(SimpleConditionEvent.violated(item, "Missing bytecode: " + resource));
                return;
            }
            new ClassReader(stream).accept(captureVisitor(item, events), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException | LinkageError error) {
            events.add(SimpleConditionEvent.violated(item, "Cannot inspect bytecode: " + error));
        }
    }

    private static ClassVisitor captureVisitor(JavaClass item, ConditionEvents events) {
        return new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                if (name.equals("$deserializeLambda$") && (access & Opcodes.ACC_SYNTHETIC) != 0) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitInvokeDynamicInsn(String invokedName, String invokedDescriptor,
                                                       Handle bootstrap, Object... arguments) {
                        if (!bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory")) {
                            return;
                        }
                        for (Type type : Type.getArgumentTypes(invokedDescriptor)) {
                            if (type.getSort() == Type.OBJECT && isUi(item, type)) {
                                events.add(SimpleConditionEvent.violated(item,
                                        item.getName() + "." + name + " captures UI"));
                            }
                        }
                    }
                };
            }
        };
    }

    private static boolean isUi(JavaClass item, Type type) {
        try {
            return UI.class.isAssignableFrom(Class.forName(type.getClassName(), false,
                    item.reflect().getClassLoader()));
        } catch (ClassNotFoundException error) {
            throw new IllegalStateException("Cannot resolve capture type " + type, error);
        }
    }
}
