package org.pacos.base.component.tab.document;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SaveResultTest {

    @Test
    void whenSaveSucceedsThenPermitCloseAndCommit() {
        var result = SaveResult.<String>saved();

        assertTrue(result.permitsClose());
        assertTrue(result.committed());
    }

    @Test
    void whenSaveFailsThenDoNotPermitCloseOrCommit() {
        var result = SaveResult.<String>failed("failed");

        assertFalse(result.permitsClose());
        assertFalse(result.committed());
    }

    @Test
    void whenSaveIsSkippedThenPermitCloseWithoutCommit() {
        var result = new SaveResult<String>(SaveResult.Status.SKIPPED, null, null);

        assertTrue(result.permitsClose());
        assertFalse(result.committed());
    }

    @Test
    void whenCommittedWithWarningThenDoNotPermitAutomaticClose() {
        var result = new SaveResult<>(SaveResult.Status.COMMITTED_WITH_WARNING, "warning", "new");

        assertTrue(result.committed());
        assertFalse(result.permitsClose());
    }

    @Test
    void whenUncommittedSaveReplacesIdentityThenRejectResult() {
        assertThrows(IllegalArgumentException.class,
                () -> new SaveResult<>(SaveResult.Status.FAILED, null, "new"));
    }
}
