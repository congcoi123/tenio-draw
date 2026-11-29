package com.tenio.draw.server.config;

import com.tenio.common.configuration.ConfigurationType;

import java.util.HashMap;
import java.util.Map;

/**
 * Custom XML {@code <Extension>} configuration keys for the TenIO Drawing Server.
 */
public enum DrawConfigurationType implements ConfigurationType {

    DB_JDBC_URL("db-jdbc-url"),
    DB_USERNAME("db-username"),
    DB_PASSWORD("db-password");

    private static final Map<String, DrawConfigurationType> LOOKUP = new HashMap<>();

    static {
        for (DrawConfigurationType type : values()) {
            LOOKUP.put(type.value, type);
        }
    }

    private final String value;

    DrawConfigurationType(String value) {
        this.value = value;
    }

    public static DrawConfigurationType getByValue(String value) {
        return LOOKUP.get(value);
    }

    public String getValue() {
        return value;
    }
}
