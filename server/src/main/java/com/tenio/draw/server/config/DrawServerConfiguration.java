package com.tenio.draw.server.config;

import com.tenio.common.configuration.Configuration;
import com.tenio.core.bootstrap.annotation.Setting;
import com.tenio.core.configuration.CoreConfiguration;

import java.util.Map;

/**
 * TenIO {@link CoreConfiguration} extension that loads database settings from {@code <Extension>}.
 */
@Setting
public final class DrawServerConfiguration extends CoreConfiguration implements Configuration {

    private static final String DEFAULT_H2_URL = "jdbc:h2:file:./data/teniodraw;MODE=MySQL;DATABASE_TO_LOWER=TRUE";

    private volatile String jdbcUrl = DEFAULT_H2_URL;
    private volatile String dbUsername = "sa";
    private volatile String dbPassword = "";

    @Override
    protected void extend(Map<String, String> extProperties) {
        for (Map.Entry<String, String> entry : extProperties.entrySet()) {
            DrawConfigurationType key = DrawConfigurationType.getByValue(entry.getKey());
            if (key != null) {
                push(key, entry.getValue());
                switch (key) {
                    case DB_JDBC_URL -> jdbcUrl = entry.getValue();
                    case DB_USERNAME -> dbUsername = entry.getValue();
                    case DB_PASSWORD -> dbPassword = entry.getValue() == null ? "" : entry.getValue();
                    default -> {
                        // No-op
                    }
                }
            }
        }
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public String getDbUsername() {
        return dbUsername;
    }

    public String getDbPassword() {
        return dbPassword;
    }
}
