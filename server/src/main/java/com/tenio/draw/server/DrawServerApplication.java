package com.tenio.draw.server;

import com.tenio.core.ApplicationLauncher;
import com.tenio.core.bootstrap.annotation.Bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Entry point for the TenIO Multiplayer Online Drawing Server.
 */
@Bootstrap
public final class DrawServerApplication {

    private static final String DEFAULT_CONFIGURATION_RESOURCE = "/configuration.draw.xml";

    private DrawServerApplication() {
    }

    /**
     * Starts the server with an explicit XML path, or the bundled TenIO Draw configuration.
     *
     * @param args optional external configuration path and launcher arguments
     * @throws IOException if the bundled Draw configuration cannot be prepared
     */
    public static void main(String[] args) throws IOException {
        ApplicationLauncher.run(DrawServerApplication.class, configurationArguments(args));
    }

    /**
     * Resolves the bundled XML to a file because Core accepts external configuration file paths.
     */
    static String[] configurationArguments(String[] args) throws IOException {
        if (args != null && args.length > 0) {
            return args;
        }
        try (InputStream stream = DrawServerApplication.class.getResourceAsStream(DEFAULT_CONFIGURATION_RESOURCE)) {
            if (stream == null) {
                throw new IOException("Missing bundled TenIO Draw configuration: " + DEFAULT_CONFIGURATION_RESOURCE);
            }
            Path configuration = Files.createTempFile("tenio-draw-configuration-", ".xml");
            configuration.toFile().deleteOnExit();
            Files.copy(stream, configuration, StandardCopyOption.REPLACE_EXISTING);
            return new String[]{configuration.toString()};
        }
    }
}
