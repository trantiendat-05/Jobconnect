package com.jobconnect.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Test-only loading; never prints the environment or includes values in assertion failures. */
final class AiTestEnvironment {
    private AiTestEnvironment() { }

    static Properties load() throws IOException {
        Properties values = new Properties();
        Path file = Path.of(".env");
        if (Files.isRegularFile(file)) {
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                values.load(reader);
            }
        }
        System.getenv().forEach(values::setProperty);
        return values;
    }

    static String required(Properties values, String name) {
        String value = values.getProperty(name, "").trim();
        if (value.isEmpty()) throw new IllegalStateException("Required environment variable is missing: " + name);
        return value;
    }
}
