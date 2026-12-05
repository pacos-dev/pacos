package org.pacos.core.component.variable.view.user;

import java.util.List;

import org.pacos.common.view.grid.GridClipboardCodec;
import org.pacos.common.view.param.Param;
import org.pacos.common.view.param.ParamParser;
import org.pacos.core.component.variable.dto.UserVariableDTO;

/** Preserves the existing variable clipboard format. */
final class UserVariableClipboardCodec implements GridClipboardCodec<UserVariableDTO> {

    @Override
    public String encode(List<UserVariableDTO> rows) {
        return ParamParser.mapToString(rows.stream().map(UserVariableDTO::toParam).toList());
    }

    @Override
    public List<UserVariableDTO> decode(String text) {
        return ParamParser.mapFromString(text).stream().map(UserVariableClipboardCodec::toVariable).toList();
    }

    private static UserVariableDTO toVariable(Param param) {
        UserVariableDTO row = new UserVariableDTO();
        row.setName(param.getName());
        row.setInitialValue(param.getValue());
        row.setCurrentValue(param.getValue());
        return row;
    }
}
