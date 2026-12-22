package org.pacos.core.component.variable.view.help;

import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextArea;

import org.pacos.base.session.UserDTO;
import org.pacos.base.session.UserSession;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.variable.ScopeDefinition;
import org.pacos.base.variable.VariableProcessor;
import org.pacos.core.component.variable.dto.UserVariableCollectionDTO;
import org.pacos.core.component.variable.proxy.UserVariableCollectionProxy;
import org.pacos.core.system.view.PacosJS;
import org.pacos.theme.PacosColor;
import org.pacos.theme.PacosSvgIcon;
import org.vaadin.addons.variablefield.field.VariableTextField;

final class VariablePlayground extends VerticalLayout {

    private static final String EMPTY_OUTPUT = "Run a test to see the resolved expression.";

    private final transient VariableProcessor processor;
    private final transient UserVariableCollectionProxy collections;
    private final VariableTextField expression;
    private final TextArea output = new TextArea("Resolved output");
    private final Span collection = new Span();
    private final Span status = new Span();
    private final ButtonUtils copy = new ButtonUtils("Copy result", event -> PacosJS.pasteToClipboard(output.getValue()));

    VariablePlayground(VariableProcessor processor, UserVariableCollectionProxy collections) {
        this.processor = processor;
        this.collections = collections;
        addClassName("variable-help-content");

        expression = new VariableTextField("Expression", ScopeDefinition.userScopes(UserSession.getCurrent().getUserId()));
        expression.setWidthFull();
        expression.setValue("UUID: {{$uuid}} | Date: {{$current_date}} | Time: {{$current_time}}");

        ButtonUtils test = new ButtonUtils("Test", event -> evaluate()).asPrimary();
        ButtonUtils clear = new ButtonUtils("Clear", event -> {
            expression.clear();
            resetResult();
        });
        test.addThemeVariants(ButtonVariant.SMALL);
        clear.addThemeVariants(ButtonVariant.SMALL);
        copy.setIcon(PacosSvgIcon.COPY.create());
        copy.setEnabled(false);

        output.setWidthFull();
        output.setReadOnly(true);
        output.addClassName("variable-help-output");
        output.setPlaceholder(EMPTY_OUTPUT);

        status.getElement().setAttribute("role", "status");
        collection.addClassName("variable-help-collection");
        add(new H2("Test variable expressions"),
                new Paragraph("Enter an expression to evaluate variables using your current session context."),
                collection, expression, new HorizontalLayout(test, clear), output, copy, status);
    }

    void refreshCollection() {
        refreshCollection(UserSession.getCurrent().getUser());
    }

    private void refreshCollection(UserDTO user) {
        Integer collectionId = user.getVariableCollectionId();
        String name = collectionId == null ? "None" : collections.loadCollection(collectionId)
                .filter(dto -> dto.getUserId() == user.getId())
                .map(UserVariableCollectionDTO::getDisplayName)
                .orElse("None");
        collection.setText("Active collection: " + name);
    }

    private void evaluate() {
        resetResult();
        String value = expression.getValue();
        if (value.isBlank()) {
            showStatus("Enter an expression to test.", PacosColor.WARNING);
            return;
        }

        try {
            UserDTO user = UserSession.getCurrent().getUser();
            refreshCollection(user);
            output.setValue(processor.process(ScopeDefinition.userScopes(user.getId()), value, user));
            output.setPlaceholder("");
            copy.setEnabled(!output.isEmpty());
            showStatus("Expression evaluated.", PacosColor.SUCCESS);
        } catch (RuntimeException exception) {
            resetResult();
            showStatus("The expression could not be evaluated. Check the variables and try again.", PacosColor.ERROR);
        }
    }

    private void resetResult() {
        output.clear();
        output.setPlaceholder(EMPTY_OUTPUT);
        copy.setEnabled(false);
        status.setText("");
    }

    private void showStatus(String message, PacosColor color) {
        status.getStyle().setColor(color.getColor());
        status.setText(message);
    }
}
