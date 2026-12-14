package org.pacos.base.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the stable API-scoped permission required by a REST handler.
 * PacOS checks the grant against the owning plugin activation before invoking the selected method.
 * Unclassified methods are denied.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RequiresApiPermission {
    String value();
}
