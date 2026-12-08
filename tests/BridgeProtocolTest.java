// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class BridgeProtocolTest {
    public static void main(String[] arguments) throws Exception {
        String key = BridgeProtocol.nonce(32);
        AtomicInteger actions = new AtomicInteger();
        try (ServerSocket server = new ServerSocket(0, 2, BridgeProtocol.loopback())) {
            server.setSoTimeout(4000);
            InetSocketAddress endpoint = new InetSocketAddress(server.getInetAddress(), server.getLocalPort());
            FutureTask<Void> serve = new FutureTask<>(() -> {
                try (Socket denied = server.accept()) {
                    try {
                        BridgeProtocol.serve(denied, key, request -> {
                            actions.incrementAndGet();
                            return "This request should not be executed.";
                        });
                        throw new AssertionError("An unrelated key authorized a request.");
                    } catch (IOException expected) {
                        // The client closes after rejecting the server proof.
                    }
                }
                try (Socket allowed = server.accept()) {
                    BridgeProtocol.serve(allowed, key, request -> {
                        actions.incrementAndGet();
                        return "acknowledged " + request;
                    });
                }
                return null;
            });
            new Thread(serve, "bridge-fixture").start();
            try {
                BridgeProtocol.request(endpoint, BridgeProtocol.nonce(32), "preview");
                throw new AssertionError("The client accepted an unrelated server.");
            } catch (IOException expected) {
                if (!expected.getMessage().contains("authentication failed")) {
                    throw expected;
                }
            }
            String reply = BridgeProtocol.request(endpoint, key, "snapshot");
            serve.get(5, TimeUnit.SECONDS);
            if (!"acknowledged snapshot".equals(reply) || actions.get() != 1) {
                throw new AssertionError("Only the authenticated request should run.");
            }
        }
        System.out.println("Loopback authentication and dispatch checks passed.");
    }
}
