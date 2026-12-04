package org.pacos.core.component.installer.view.steps;

import org.pacos.core.component.installer.view.InstallerView;
import org.pacos.theme.ProgressBarTheme;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Div;
import org.pacos.theme.PacosBrand;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.progressbar.ProgressBar;

/** Provides the shared layout and navigation controls for installer steps. */
public abstract class Box extends Div {

    private final ProgressBar progressBar;
    private final Div navigation = new Div();
    protected final InstallerView installerView;

    Box(InstallerView installerView, String title) {
        this.installerView = installerView;
        setClassName("box");

        Div pageTitle = new Div();
        pageTitle.setClassName("page-title");
        pageTitle.add(new PacosBrand(64));
        Span wizard = new Span("Setup wizard");
        wizard.addClassName("wizard-label");
        pageTitle.add(wizard);
        add(pageTitle);
        Span heading = new Span(title);
        heading.addClassName("title");
        add(heading);

        this.progressBar = new ProgressBar();
        progressBar.setValue(0.0);
        progressBar.setClassName("install-bar");
        progressBar.addThemeName(ProgressBarTheme.BRAND_PROGRESS.getVariantName());
        add(progressBar);
        navigation.addClassName("installer-navigation");
        add(navigation);

    }

    Button addNextBtn() {
        return addNextBtn("Next");
    }

    Button addNextBtn(String label) {
        Button btn = new Button(label);
        btn.setClassName("next-btn");
        btn.addClickListener(e -> nextBtnEvent());
        navigation.add(btn);
        return btn;
    }

    Button addBackBtn() {
        Button btn = new Button("Back");
        btn.setClassName("back-btn");
        btn.addClickListener(e -> backBtnEvent());
        navigation.addComponentAsFirst(btn);
        return btn;
    }

    protected abstract void nextBtnEvent();

    protected abstract void backBtnEvent();

    public void setProgressBarValue(double value) {
        this.progressBar.setValue(value);
    }

}
