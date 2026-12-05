package org.pacos.common.view.tab.document;

import java.util.List;
import java.util.Objects;

/** Immutable snapshot of an authorized close operation at the domain commit boundary. */
public record CloseContext<K>(List<Target<K>> targets, CloseDecision decision, boolean confirmationRequired) {

    public CloseContext {
        targets = List.copyOf(targets);
        Objects.requireNonNull(decision, "decision");
        if (decision == CloseDecision.CANCEL) {
            throw new IllegalArgumentException("A cancelled operation cannot be committed");
        }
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

    public boolean discardsChanges() {
        return confirmationRequired && decision == CloseDecision.DISCARD;
    }
}
