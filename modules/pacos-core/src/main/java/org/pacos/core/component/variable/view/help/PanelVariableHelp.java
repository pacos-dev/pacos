package org.pacos.core.component.variable.view.help;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.OrderedList;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;

import org.pacos.base.event.Notifier;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.utils.component.TabSheetUtils;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.component.variable.system.user.UserVariableEvent;
import org.pacos.core.component.variable.view.config.VariableHelpConfig;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/** Shared Variables documentation and expression playground for the current desktop session. */
@Component
@Scope("prototype")
public class PanelVariableHelp extends DesktopWindow {

    public PanelVariableHelp(VariableHelpConfig config, VariableProcessor processor,
                             UserVariableCollectionProxy collections) {
        super(config);
        addAttachListener(event -> UI.getCurrent().getPage().addStyleSheet("/css/element/variable-help.css"));
        TabSheetUtils tabs = new TabSheetUtils();

        VariablePlayground playground = new VariablePlayground(processor, collections);
        ButtonUtils openPlayground = new ButtonUtils("Open Playground", event -> tabs.setSelectedTab(tabs.getTab(playground)))
                .asPrimary();
        openPlayground.addThemeVariants(ButtonVariant.SMALL);
        tabs.add("Overview", createOverview(openPlayground));
        Tab playgroundTab = tabs.add("Playground", playground);
        tabs.addSelectedChangeListener(event -> {
            if (event.getSelectedTab() == playgroundTab) {
                playground.refreshCollection();
            }
        });
        addOpenedChangeListener(event -> {
            if (event.isOpened() && tabs.getSelectedTab() == playgroundTab) {
                playground.refreshCollection();
            }
        });

        Notifier refreshCollection = ignored -> {
            if (tabs.getSelectedTab() == playgroundTab) {
                playground.refreshCollection();
            }
        };
        uiSystem.subscribeOnAttached(this, UserVariableEvent.ACTIVE_COLLECTION_CHANGED, refreshCollection);
        uiSystem.subscribeOnAttached(this, UserVariableEvent.REFRESH_COLLECTION_LIST, refreshCollection);

        add(tabs);
        setWidth(800, Unit.PIXELS);
        setHeight(650, Unit.PIXELS);
        getWindowHeader().getExpandBtn().setVisible(false);
        setPosition("100px", "40px");
    }

    private static VerticalLayout createOverview(ButtonUtils openPlayground) {
        VerticalLayout overview = new VerticalLayout(
                new H2("About variables"),
                new Paragraph("Variables let you reuse values and change how PacOS applications and configurations "
                        + "behave without editing each place where a value is used."),
                new H2("Variable collections"),
                new Paragraph("Create and manage collections in the Variables application. You can also reach it "
                        + "through Manage collections in the Variables plugin. Use the plugin’s selector to activate one "
                        + "collection at a time. PacOS refreshes the available variables when you switch collections."),
                new Paragraph("GLOBAL is always active for your session and cannot be deleted. It supplies shared "
                        + "values across your collections. An enabled variable in the active collection takes "
                        + "precedence over a GLOBAL variable with the same name."),
                new H2("Variable priority"),
                new Paragraph("PacOS checks the scopes available to the field in this order, starting with the highest priority."),
                new OrderedList(
                        new ListItem("Active user variable collection"),
                        new ListItem("Global user variable collection"),
                        new ListItem("Module or application variables, where provided"),
                        new ListItem("System variables")),
                new H2("Initial and current values"),
                new Paragraph("The initial value is the default. PacOS uses the current value when it is set and "
                        + "non-empty. Double-click a variable in the Variables plugin to edit its current value."),
                new H2("Using variables"),
                new Paragraph("Fields marked with {v} support expressions such as {{$uuid}}. You can combine "
                        + "several variables with ordinary text. The Playground uses the active collection, GLOBAL "
                        + "and system scopes for your session."),
                new Paragraph("Type { to open suggestions, or press Ctrl + Space on Windows or Linux, "
                        + "Command + Space on macOS, or Alt + Space (Option + Space on macOS). Suggestions list "
                        + "higher-priority scopes first and omit disabled variables. When resolving an expression, "
                        + "PacOS skips disabled user variables and checks lower-priority scopes. References without "
                        + "a resolved value remain in the expression."),
                openPlayground);
        overview.addClassName("variable-help-content");
        return overview;
    }
}
