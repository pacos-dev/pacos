package org.pacos.base.component.tab;

/** System-wide limit applied per live editor workspace on new document admission. */
public final class EditorTabLimit {

    public static final int DEFAULT = 25;
    public static final int MIN = 1;
    public static final int MAX = 100;

    private EditorTabLimit() {
    }

    public static boolean isValid(int limit) {
        return limit >= MIN && limit <= MAX;
    }

    public static int normalize(int limit) {
        return isValid(limit) ? limit : DEFAULT;
    }
}
