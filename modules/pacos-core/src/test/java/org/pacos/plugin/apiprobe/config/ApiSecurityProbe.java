package org.pacos.plugin.apiprobe.config;

import java.util.concurrent.atomic.AtomicInteger;

import org.pacos.base.api.PublicApiDocumentation;
import org.pacos.base.api.RequiresApiPermission;
import org.pacos.base.security.Permission;
import org.pacos.base.security.PermissionScope;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ApiSecurityProbe {

    private final AtomicInteger writes = new AtomicInteger();

    @RequiresApiPermission("apiprobe.api.read")
    @GetMapping(path = {"/plugin/apiprobe/read", "/plugin/apiprobe/alias"}, params = "mode=read")
    public int read() {
        return writes.get();
    }

    @GetMapping(path = "/plugin/apiprobe/read", params = "mode=unclassified")
    public int unclassified() {
        return writes.incrementAndGet();
    }

    @RequiresApiPermission("apiprobe.api.write")
    @PostMapping("/plugin/apiprobe/write")
    public int write() {
        return writes.incrementAndGet();
    }

    @PublicApiDocumentation
    @GetMapping("/plugin/apiprobe/incorrect-public")
    public int incorrectlyPublic() {
        return writes.incrementAndGet();
    }

    @GetMapping("/plugin/apiprobe/v3/api-docs")
    public int incorrectlyDocumented() {
        return writes.incrementAndGet();
    }

    public enum Permissions implements Permission {
        READ("apiprobe.api.read"),
        WRITE("apiprobe.api.write");

        private final String key;

        Permissions(String key) {
            this.key = key;
        }

        @Override
        public String getKey() {
            return key;
        }

        @Override
        public String getLabel() {
            return name();
        }

        @Override
        public String getCategory() {
            return "API probe";
        }

        @Override
        public String getDescription() {
            return "";
        }

        @Override
        public PermissionScope getScope() {
            return PermissionScope.API;
        }
    }
}
