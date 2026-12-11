package org.pacos.common.data;

import org.pacos.theme.PacosColor;

public enum RequestMethodType {

    GET(PacosColor.SUCCESS),
    POST(PacosColor.ORANGE),
    PUT(PacosColor.INFO),
    DELETE(PacosColor.ERROR),
    PATCH(PacosColor.ORANGE),
    HEAD(PacosColor.WARNING),
    OPTIONS(PacosColor.SECONDARY),
    TRACE(PacosColor.TEXT);

    private final PacosColor color;

    RequestMethodType(PacosColor color) {
        this.color = color;
    }

    public static RequestMethodType byName(String method) {
        for (RequestMethodType type : RequestMethodType.values()) {
            if (type.name().equalsIgnoreCase(method)) {
                return type;
            }
        }
        return RequestMethodType.GET;
    }

    public PacosColor getColor() {
        return color;
    }
}
