package org.pacos.base.component.search;

import java.util.Objects;
import java.util.function.Predicate;

/** Search-only tree policy. Root depth is zero; the depth limit is inclusive.
 * Skipping a node does not imply pruning its descendants.
 */
public record SearchScope<T>(int maxDepth, Predicate<T> includeNode,
                             Predicate<T> traverseChildren, boolean includeContent) {

    public SearchScope {
        if (maxDepth < 0) {
            throw new IllegalArgumentException("Negative depth");
        }
        Objects.requireNonNull(includeNode, "includeNode");
        Objects.requireNonNull(traverseChildren, "traverseChildren");
    }

    public static <T> SearchScope<T> all() {
        return new SearchScope<>(Integer.MAX_VALUE, node -> true, node -> true, true);
    }

    public boolean includes(T node, int depth) {
        return depth >= 0 && depth <= maxDepth && includeNode.test(node);
    }

    public boolean traverses(T node, int depth) {
        return depth >= 0 && depth < maxDepth && traverseChildren.test(node);
    }
}
