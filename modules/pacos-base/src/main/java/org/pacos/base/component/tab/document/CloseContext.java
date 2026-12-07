package org.pacos.base.component.tab.document;

import java.util.List;
import java.util.Objects;

import org.pacos.base.component.tab.EditorTabEvent.Origin;

/** Immutable snapshot of an authorized close operation at the domain commit boundary. */
public record CloseContext<K>(List<Target<K>> targets, CloseDecision decision, boolean confirmationRequired,
                              K previousSelection, K nextSelection, Origin origin) {

    public CloseContext {
        targets = List.copyOf(targets);
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(origin, "origin");
        if (decision == CloseDecision.CANCEL) {
            throw new IllegalArgumentException("A cancelled operation cannot be committed");
        }
    }

    public CloseContext(List<Target<K>> targets, CloseDecision decision, boolean confirmationRequired) {
        this(targets, decision, confirmationRequired, null, null, Origin.PROGRAMMATIC);
    }

    public CloseContext<K> withSelection(K previous, K next, Origin origin) {
        return new CloseContext<>(targets, decision, confirmationRequired, previous, next, origin);
    }

    /** The document reference is an adapter; key and expected state are captured values. */
    public record Target<K>(K key, EditorDocument<K> document, DocumentState expectedState) {
        public Target {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(document, "document");
            Objects.requireNonNull(expectedState, "expectedState");
        }
    }

    public List<EditorDocument<K>> documents() {
        return targets.stream().map(Target::document).toList();
    }

    /** Checks whether the captured state still matches every target at the commit boundary. */
    public boolean isCurrent() {
        return targets.stream().allMatch(target -> target.expectedState().equals(target.document().state())
                && target.document().canClose());
    }

    public boolean discardsChanges() {
        return confirmationRequired && decision == CloseDecision.DISCARD;
    }
}
