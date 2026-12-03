package org.pacos.core.component.variable.view.global;

import com.vaadin.flow.component.splitlayout.SplitLayout;
import com.vaadin.flow.component.html.Span;
import org.pacos.base.component.setting.SettingPageLayout;
import org.pacos.base.utils.component.InfoBox;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.SplitterUtils;
import org.pacos.base.utils.component.VerticalLayoutUtils;
import org.pacos.base.window.shortcut.ShortcutType;
import org.pacos.core.component.variable.proxy.SystemVariableProxy;
import org.pacos.core.component.variable.view.config.VariableHelpConfig;
import org.pacos.theme.PacosSvgIcon;
import org.pacos.core.component.variable.system.global.GlobalVariableSystem;

public class SystemVariableSettings extends SettingPageLayout {

    private static final String INFO = "System variables can be used in any field that supports variables. " +
            "The system variable value can be overwritten by the other module/application or by user variables. " +
            "System variables use the javascript engine and therefore enable the handling of " +
            "dynamically generated values.";

    private final SystemVariableTabSheet tabSheet;

    public SystemVariableSettings(SystemVariableProxy globalVariableProxy) {
        setSizeFull();

        GlobalVariableSystem system = new GlobalVariableSystem(globalVariableProxy);

        SystemVariableGrid variableGrid = new SystemVariableGrid(system);
        VariableMenuBar menu = new VariableMenuBar(system);
        this.tabSheet = new SystemVariableTabSheet(system);

        ButtonUtils helpButton = new ButtonUtils("Variable help", PacosSvgIcon.HELP.create(),
                e -> system.getUiSystem().getWindowManager().showWindow(VariableHelpConfig.class))
                .asNeutral();
        helpButton.getStyle().set("flex-shrink", "0").set("white-space", "nowrap");

        InfoBox infoBox = new InfoBox(new Span("System variables provide reusable static or dynamically generated values."));
        infoBox.add(helpButton);
        infoBox.getStyle().set("align-items", "center");

        SplitterUtils splitter = new SplitterUtils(variableGrid, tabSheet, 30)
                .orientation(SplitLayout.Orientation.HORIZONTAL);

        splitter.setWidthFull();
        splitter.getStyle().set("min-height", "0");

        variableGrid.setSizeFull();
        tabSheet.setSizeFull();

        VerticalLayoutUtils layout = VerticalLayoutUtils.defaults(menu, splitter);
        layout.setWidthFull();
        layout.getStyle()
                .set("min-height", "0")
                .set("overflow", "hidden");

        layout.setFlexGrow(1, splitter);
        layout.setFlexShrink(0, menu);

        add(infoBox, layout);

        setFlexGrow(1, layout);
        setFlexShrink(0, infoBox);

        getStyle().set("min-height", "0");
    }

    public static String getSearchIndex() {
        return INFO;
    }

    @Override
    public void onShortCutDetected(ShortcutType shortcutType) {
        if (shortcutType.isSave()) {
            tabSheet.save();
        }
    }
}
