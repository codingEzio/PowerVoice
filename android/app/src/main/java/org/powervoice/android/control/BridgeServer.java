// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.system.Os;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public final class BridgeServer {
    private BridgeServer() {}

    public static void main(String[] arguments) throws IOException {
        if (Os.getuid() != 2000 || arguments.length != 2) {
            throw new SecurityException("Start the bridge from the authorized Android shell.");
        }
        Path directory = Paths.get(arguments[0]);
        String key = new String(Files.readAllBytes(directory.resolve("key")), StandardCharsets.US_ASCII).trim();
        if (!key.matches("[0-9a-f]{64}")) {
            throw new IOException("Invalid PowerVoice pairing key.");
        }
        DeviceOperations operations = new DeviceOperations(Paths.get(arguments[1]));
        try (ServerSocket server = new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(BridgeProtocol.loopback(), BridgeProtocol.PORT), 4);
            Files.write(directory.resolve("ready"), new byte[0]);
            for (;;) {
                try (Socket connection = server.accept()) {
                    BridgeProtocol.serve(connection, key, operations::respond);
                } catch (IOException ignored) {
                    // Closing a connection does not affect the listener or future requests.
                }
            }
        } finally {
            Files.deleteIfExists(directory.resolve("ready"));
        }
    }
}
