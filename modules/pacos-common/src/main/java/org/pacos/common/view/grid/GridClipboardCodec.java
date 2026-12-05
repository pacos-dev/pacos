package org.pacos.common.view.grid;

import java.util.List;

/** Domain-owned clipboard format. Decoding must create fresh, uniquely identified rows. */
public interface GridClipboardCodec<T> {

    String encode(List<T> rows);

    List<T> decode(String text);
}
