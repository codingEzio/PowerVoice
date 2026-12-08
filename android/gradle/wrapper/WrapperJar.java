// SPDX-License-Identifier: GPL-3.0-only
import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import javax.net.ssl.HttpsURLConnection;

/** Fetches the pinned Gradle wrapper into a local, ignored cache on first use. */
public final class WrapperJar {
    private static final int MAX_BYTES = 128 * 1024;

    public static void main(String[] arguments) {
        try {
            install(Path.of(arguments[0]));
        } catch (Exception error) {
            System.err.println("Could not prepare the Gradle wrapper: " + error.getMessage());
            System.exit(1);
        }
    }

    private static void install(Path configuration) throws Exception {
        Properties settings = new Properties();
        try (var input = Files.newInputStream(configuration)) {
            settings.load(input);
        }
        URI uri = URI.create(settings.getProperty("wrapperJarUrl"));
        String expected = settings.getProperty("wrapperJarSha256Sum", "");
        if (!"https".equals(uri.getScheme()) || !expected.matches("[0-9a-f]{64}")) {
            throw new IOException("The wrapper URL or checksum is invalid.");
        }
        byte[] jar = fetch(uri);
        String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));
        if (!expected.equals(actual)) {
            throw new IOException("The downloaded wrapper checksum did not match.");
        }

        Path directory = configuration.toAbsolutePath().getParent();
        Path destination = directory.resolve("gradle-wrapper.jar");
        Path staging = Files.createTempFile(directory, "gradle-wrapper-", ".part");
        try {
            Files.write(staging, jar);
            try {
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staging, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static byte[] fetch(URI uri) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        connection.setInstanceFollowRedirects(false);
        try (var input = connection.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                throw new IOException("The wrapper download exceeded the size limit.");
            }
            return bytes;
        } finally {
            connection.disconnect();
        }
    }
}
