// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class BridgeProtocol {
    static final int PORT = 41887;
    private static final int HANDSHAKE_TIMEOUT_MS = 1500;
    private static final int RESPONSE_TIMEOUT_MS = 16000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private BridgeProtocol() {}

    static InetAddress loopback() {
        try {
            return InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        } catch (UnknownHostException impossible) {
            throw new AssertionError(impossible);
        }
    }

    static String request(String key, String request) throws IOException {
        return request(new InetSocketAddress(loopback(), PORT), key, request);
    }

    static String request(InetSocketAddress endpoint, String key, String request) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(endpoint, HANDSHAKE_TIMEOUT_MS);
            socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            DataInputStream input = new DataInputStream(socket.getInputStream());
            DataOutputStream output = new DataOutputStream(socket.getOutputStream());
            String client = nonce(16);
            output.writeUTF(client);
            output.flush();
            String server = readNonce(input);
            String conversation = client + ":" + server;
            verify(input.readUTF(), mac(key, "server:" + conversation));
            output.writeUTF(request);
            output.writeUTF(mac(key, "request:" + conversation + ":" + request));
            output.flush();
            socket.setSoTimeout(RESPONSE_TIMEOUT_MS);
            String result = input.readUTF();
            verify(input.readUTF(), mac(key, "response:" + conversation + ":" + result));
            return result;
        }
    }

    static void serve(Socket socket, String key, RequestHandler handler) throws IOException {
        socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
        DataInputStream input = new DataInputStream(socket.getInputStream());
        DataOutputStream output = new DataOutputStream(socket.getOutputStream());
        String client = readNonce(input);
        String server = nonce(16);
        String conversation = client + ":" + server;
        output.writeUTF(server);
        output.writeUTF(mac(key, "server:" + conversation));
        output.flush();
        String request = input.readUTF();
        verify(input.readUTF(), mac(key, "request:" + conversation + ":" + request));
        String result = handler.apply(request);
        output.writeUTF(result);
        output.writeUTF(mac(key, "response:" + conversation + ":" + result));
        output.flush();
    }

    private static String readNonce(DataInputStream stream) throws IOException {
        String value = stream.readUTF();
        if (!value.matches("[0-9a-f]{32}")) {
            throw new IOException("Invalid bridge handshake.");
        }
        return value;
    }

    static String nonce(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return hex(bytes);
    }

    private static String mac(String key, String message) throws IOException {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(key.getBytes(StandardCharsets.US_ASCII), "HmacSHA256"));
            return hex(hmac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IOException("Could not authenticate the bridge.", error);
        }
    }

    private static void verify(String received, String expected) throws IOException {
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                received.getBytes(StandardCharsets.US_ASCII))) {
            throw new IOException("Bridge authentication failed. Connect the app again.");
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value & 255) >>> 4, 16));
            result.append(Character.forDigit(value & 15, 16));
        }
        return result.toString();
    }

    interface RequestHandler {
        String apply(String request);
    }
}
