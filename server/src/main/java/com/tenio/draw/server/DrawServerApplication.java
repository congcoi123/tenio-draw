package com.tenio.draw.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/**
 * Starts the drawing server through the Spring Boot application lifecycle.
 */
@SpringBootApplication(proxyBeanMethods = false)
public class DrawServerApplication {

    private static final String DEFAULT_CONFIGURATION_RESOURCE = "/configuration.draw.xml";
    private static final String ENABLED_PROPERTY = "tenio.enabled";
    private static final String CONFIGURATION_PROPERTY = "tenio.config";

    /**
     * Starts the application with the bundled XML unless an external path is supplied.
     *
     * @param args Spring Boot options or an XML path as the first argument
     */
    public static void main(String[] args) {
        var application = new SpringApplication(DrawServerApplication.class);
        application.setDefaultProperties(Map.of(ENABLED_PROPERTY, "true"));
        application.addInitializers(DrawServerApplication::configureBundledXml);
        application.run(configurationArguments(args));
    }

    private static String[] configurationArguments(String[] args) {
        if (args.length == 0 || args[0].startsWith("--")) {
            return args;
        }
        String[] options = args.clone();
        options[0] = "--" + CONFIGURATION_PROPERTY + "=" + args[0];
        return options;
    }

    private static void configureBundledXml(ConfigurableApplicationContext context) {
        var environment = context.getEnvironment();
        if (!environment.getProperty(ENABLED_PROPERTY, Boolean.class, false)
                || environment.containsProperty(CONFIGURATION_PROPERTY)) {
            return;
        }
        try (InputStream stream = DrawServerApplication.class.getResourceAsStream(DEFAULT_CONFIGURATION_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing bundled TenIO Draw configuration: "
                        + DEFAULT_CONFIGURATION_RESOURCE);
            }
            Path configuration = Files.createTempFile("tenio-draw-configuration-", ".xml");
            configuration.toFile().deleteOnExit();
            Files.copy(stream, configuration, StandardCopyOption.REPLACE_EXISTING);
            environment.getPropertySources().addLast(new MapPropertySource("drawBundledXml",
                    Map.of(CONFIGURATION_PROPERTY, configuration.toString())));
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not prepare the bundled TenIO Draw configuration", exception);
        }
    }
}
