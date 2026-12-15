package org.pacos.base.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the public OpenAPI document handler. PacOS permits this exception only
 * on the exact plugin documentation path for GET and HEAD requests.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface PublicApiDocumentation {

}
