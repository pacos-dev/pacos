package org.pacos.theme;

import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.SvgIcon;

/** SVG icons provided by the PacOS theme. */
public enum PacosSvgIcon {

    VARIABLE("variable.svg"),
    KEY("key-round.svg"),
    APPEARANCE("sun-moon.svg"),
    DOCUMENTATION("book-open.svg"),
    GETTING_STARTED("rocket.svg"),
    USER("user.svg"),
    USERS("users.svg"),
    SEARCH("search.svg"),
    POWER_OFF("power.svg"),
    INFO("info.svg"),
    ARROW_CIRCLE_UP("circle-arrow-up.svg"),
    CHEVRON_RIGHT("chevron-right.svg"),
    FILE_SEARCH("file-search.svg"),
    SETTINGS("settings.svg"),
    PUZZLE("puzzle.svg"),
    PACKAGE("package.svg"),
    CHECK("check.svg"),
    CODE("code.svg"),
    TRASH("trash.svg"),
    ARROW_CIRCLE_LEFT("circle-arrow-left.svg"),
    COPY("copy.svg"),
    PASTE("clipboard-paste.svg"),
    PLUS("plus.svg"),
    PLUS_DROPDOWN("plus-dropdown.svg"),
    PLAY_CIRCLE("circle-play.svg"),
    STOP("square.svg"),
    ERROR("circle-exclamation-point.svg"),
    WARNING("triangle-exclamation-point.svg"),
    FILE_TEXT("file-text.svg"),
    HELP("circle-question-mark.svg"),
    EDIT("pencil.svg"),
    LOCK("lock.svg"),
    SHIELD("shield.svg"),
    SUN("sun.svg"),
    MOON("moon.svg"),
    MAXIMIZE("maximize.svg"),
    MINIMIZE("minimize.svg"),
    MINUS("minus.svg"),
    CLOSE("x.svg"),
    SAVE("save.svg"),
    ARROW_UP("arrow-up.svg"),
    ARROW_DOWN("arrow-down.svg"),
    ARROW_LEFT("arrow-left.svg"),
    ARROW_RIGHT("arrow-right.svg"),
    ELLIPSIS_VERTICAL("ellipsis-vertical.svg"),
    WINDOW_MAXIMIZE("window-maximize.svg"),
    WINDOW_RESTORE("window-restore.svg"),
    EXTERNAL_LINK("external-link.svg"),
    PANEL_TOP("panel-top.svg"),
    DOCK_LEFT_TOP("dock-left-top.svg"),
    DOCK_LEFT_CENTER("dock-left-center.svg"),
    DOCK_LEFT_BOTTOM("dock-left-bottom.svg"),
    DOCK_RIGHT_TOP("dock-right-top.svg"),
    DOCK_RIGHT_CENTER("dock-right-center.svg"),
    DOCK_RIGHT_BOTTOM("dock-right-bottom.svg"),
    BOOKMARK("bookmark.svg"),
    BOOKMARK_CHECK("bookmark-check.svg"),
    REFRESH("refresh-cw.svg"),
    SCISSORS("scissors.svg"),
    ARCHIVE("archive.svg"),
    FOLDER_PLUS("folder-plus.svg"),
    FILE_PLUS("file-plus.svg"),
    FOLDER_O("folder-o.svg"),
    TREE_COLLAPSE_ALL("tree-collapse-all.svg"),
    TREE_EXPAND_ALL("tree-expand-all.svg"),
    TREE_FOLLOW_ACTIVE("tree-follow-active.svg"),
    DOWNLOAD("download.svg"),
    UPLOAD("upload.svg"),
    SETTINGS_EMPTY_STATE(Paths.ILLUSTRATIONS, "settings-empty-state.svg"),
    SEARCH_EMPTY_STATE(Paths.ILLUSTRATIONS, "search-empty-state.svg"),
    VARIABLE_EMPTY_STATE(Paths.ILLUSTRATIONS, "variable-empty-state.svg"),
    PLUGIN_EMPTY_STATE(Paths.ILLUSTRATIONS, "plugin-empty-state.svg"),
    PLUGIN_LOADING_STATE(Paths.ILLUSTRATIONS, "plugin-loading-state.svg");

    private static final class Paths {
        private static final String ILLUSTRATIONS = "img/icon/";

        private Paths() {
        }
    }

    private final String resourcePath;

    PacosSvgIcon(String fileName) {
        this("icons/", fileName);
    }

    PacosSvgIcon(String directory, String fileName) {
        this.resourcePath = directory + fileName;
    }

    /**
     * Creates a new icon component using the standalone SVG resource.
     *
     * @return a new SVG icon
     */
    public SvgIcon create() {
        return new SvgIcon(resourcePath);
    }

    /**
     * Creates an image backed by the standalone SVG resource.
     *
     * @param alt alternative text for the image
     * @return a new image component
     */
    public Image createImage(String alt) {
        return new Image("/" + resourcePath, alt);
    }

    /** Creates an icon with an explicit stroke color. */
    private SvgIcon create(String color) {
        SvgIcon icon = create();
        icon.getElement().getStyle().set("color", color);
        return icon;
    }

    /** Creates a colored icon with a tooltip. */
    private SvgIcon create(String color, String tooltip) {
        SvgIcon icon = create(color);
        icon.setTooltipText(tooltip);
        return icon;
    }

    /** Creates an icon using a theme-aware color. */
    public SvgIcon create(PacosColor color) {
        return create(color.getColor());
    }

    /** Creates a theme-aware colored icon with a tooltip. */
    public SvgIcon create(PacosColor color, String tooltip) {
        return create(color.getColor(), tooltip);
    }
}
