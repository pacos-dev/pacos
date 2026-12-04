package org.pacos.core.component.user.view;

import com.vaadin.flow.component.button.ButtonVariant;
import org.pacos.base.utils.component.ButtonUtils;
import org.pacos.base.window.DesktopWindow;
import org.pacos.core.component.user.proxy.UserProxyService;
import org.pacos.core.component.user.service.ChangePasswordForm;
import org.pacos.core.component.user.view.config.UserPasswordConfig;
import org.pacos.core.component.user.view.event.ChangePasswordEvent;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.data.binder.Binder;
import com.vaadin.flow.data.binder.ValidationResult;
import com.vaadin.flow.data.binder.ValueContext;
import com.vaadin.flow.data.validator.AbstractValidator;
import com.vaadin.flow.data.validator.StringLengthValidator;

/** Provides the password-change form for the currently authenticated user. */
@Component
@Scope("prototype")
public class UserChangePasswordPanel extends DesktopWindow {

    public UserChangePasswordPanel(UserPasswordConfig moduleConfig, UserProxyService userProxyService) {
        super(moduleConfig);
        allowCloseOnEsc();
        setWidth(440, Unit.PIXELS);
        setHeight("auto");
        getContent().setHeightUndefined();
        getContent().setPadding(true);
        getWindowHeader().getRight().removeAll();
        setResizable(false);
        setModality(ModalityMode.MODELESS);

        PasswordField currentPassword = new PasswordField("Current password");
        PasswordField newPassword = new PasswordField("New password");
        PasswordField repeatPassword = new PasswordField("Repeat new password");

        FormLayout form = new FormLayout();
        form.setWidthFull();
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1));
        form.add(currentPassword, newPassword, repeatPassword);
        add(form);

        Binder<ChangePasswordForm> changePasswordFormBinder = new Binder<>();
        changePasswordFormBinder.setBean(new ChangePasswordForm());

        final String errorMessage = "Can't be empty. Min length 3";
        changePasswordFormBinder.forField(currentPassword)
                .withValidator(new StringLengthValidator(errorMessage, 3, 255))
                .bind(ChangePasswordForm::getCurrentPassword, ChangePasswordForm::setCurrentPassword);

        changePasswordFormBinder.forField(newPassword)
                .withValidator(new StringLengthValidator(errorMessage, 3, 255))
                .bind(ChangePasswordForm::getNewPassword, ChangePasswordForm::setNewPassword);

        changePasswordFormBinder.forField(repeatPassword)
                .withValidator(new StringLengthValidator(errorMessage, 3, 255))
                .withValidator(new AbstractValidator<>("Passwords do not match") {

                    @Override
                    public ValidationResult apply(String s, ValueContext valueContext) {
                        if (s.equals(newPassword.getValue())) {
                            return ValidationResult.ok();
                        }
                        return ValidationResult.error("Passwords do not match");
                    }
                })
                .bind(ChangePasswordForm::getRepeatPassword, ChangePasswordForm::setRepeatPassword);

        getFooter().add(new ButtonUtils("Change password", e -> {
            changePasswordFormBinder.validate();
            if (changePasswordFormBinder.isValid()) {
                ChangePasswordEvent.fireEvent(userProxyService, changePasswordFormBinder.getBean());
            }
        }).withVariants(ButtonVariant.PRIMARY));
    }

}
