package org.pacos.core.component.plugin.manager.isolation;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.pacos.core.component.plugin.manager.isolation.contracts.ContractRuntimeFixture;
import org.pacos.core.component.plugin.manager.isolation.contracts.ProbeBlock;
import org.pacos.core.component.plugin.manager.isolation.contracts.ProbeSettingTab;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.SpringVersion;
import org.springframework.expression.ExpressionParser;

final class ContractRuntimeArchive {

    private ContractRuntimeArchive() {
    }

    static URL[] create(Path jar) throws IOException {
        try (var output = new JarOutputStream(Files.newOutputStream(jar))) {
            for (Class<?> type : new Class<?>[]{ContractRuntimeFixture.class, ProbeSettingTab.class,
                    ProbeSettingTab.Page.class, ProbeBlock.class, ProbeBlock.Metadata.class, ProbeBlock.Form.class}) {
                String name = type.getName().replace('.', '/') + ".class";
                try (var source = type.getResourceAsStream("/" + name)) {
                    if (source == null) {
                        throw new IOException("Missing fixture " + name);
                    }
                    output.putNextEntry(new JarEntry(name));
                    source.transferTo(output);
                    output.closeEntry();
                }
            }
        }
        Set<URL> urls = new LinkedHashSet<>();
        urls.add(jar.toUri().toURL());
        for (Class<?> type : new Class<?>[]{SpringVersion.class, BeanFactory.class, AnnotationConfigApplicationContext.class,
                ProxyFactory.class, ExpressionParser.class}) {
            urls.add(type.getProtectionDomain().getCodeSource().getLocation());
        }
        return urls.toArray(URL[]::new);
    }
}
