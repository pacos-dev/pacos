package org.pacos.core.component.plugin.manager.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HostServiceExportTest {

    public interface Service {
        String call();
    }

    private final ClassLoader host = new ClassLoader() {};

    @Test
    void whenInvokeExportedServiceThenRestoreOriginalClassLoader() {
        var original = Thread.currentThread().getContextClassLoader();
        Service target = () -> {
            assertSame(host, Thread.currentThread().getContextClassLoader());
            return "result";
        };
        var service = Service.class.cast(HostServiceExport.expose(Service.class, target, host));
        assertEquals("result", service.call());
        assertSame(original, Thread.currentThread().getContextClassLoader());
    }

    @Test
    void whenServiceThrowsThenPropagateOriginalFailureAndRestoreClassLoader() {
        var original = Thread.currentThread().getContextClassLoader();
        var failure = new IllegalStateException("failure");
        Service target = () -> { throw failure; };
        var service = Service.class.cast(HostServiceExport.expose(Service.class, target, host));
        assertSame(failure, assertThrows(IllegalStateException.class, service::call));
        assertSame(original, Thread.currentThread().getContextClassLoader());
    }

    @Test
    void whenInvokeObjectMethodsThenUseProxyIdentity() {
        Service target = () -> "result";
        var first = HostServiceExport.expose(Service.class, target, host);
        var second = HostServiceExport.expose(Service.class, target, host);
        assertEquals(first, first);
        assertNotEquals(first, second);
        assertEquals(System.identityHashCode(first), first.hashCode());
        assertEquals("Host service " + Service.class.getName(), first.toString());
    }
}
