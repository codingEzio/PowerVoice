// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.os.Build;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class DeviceOperations {
    private static final String SUPPORTED_MODEL = "PKG110";
    private static final int SERVICE_VERSION = 12;
    private static final Path TEMP = Paths.get("/data/local/tmp");
    private static final Path DIRECTORY = TEMP.resolve("power-voice");
    private static final Path CONTROL = DIRECTORY.resolve("control.sh");
    private static final String[] ARTIFACTS = {"listener", "control.sh", "guard.sh", "action.sh"};

    private final Path apk;

    DeviceOperations(Path apk) {
        this.apk = apk;
    }

    String respond(String request) {
        try {
            JSONObject command = new JSONObject(request);
            String operation = command.getString("operation");
            if (!"snapshot".equals(operation)) {
                requireSupportedPhone();
                switch (operation) {
                    case "install" -> installCore();
                    case "enable" -> requireSuccess(control(command.getBoolean("enabled") ? "start" : "stop"));
                    case "long" -> {
                        if (command.getString("action").equals("off")) requireSuccess(control("long", "off"));
                        else setAction(command.getLong("thresholdMs"), command.getString("action"), command.getString("target"));
                    }
                    case "action" -> setAction(null, command.getString("action"), command.getString("target"));
                    case "hold" -> requireSuccess(control("hold", Long.toString(command.getLong("minimumMs")),
                            Long.toString(command.getLong("maximumMs"))));
                    case "reset-hold" -> requireSuccess(control("hold", "reset"));
                    case "feedback" -> requireSuccess(control("feedback", command.getBoolean("enabled") ? "on" : "off"));
                    case "preview" -> requireSuccess(control("preview"));
                    default -> throw new IOException("Unknown PowerVoice operation.");
                }
            }
            JSONObject data = readSnapshot();
            // Only the settings app refresh requests recovery. CLI snapshots remain read-only.
            if ("snapshot".equals(operation) && command.optBoolean("recoverEnabled")
                    && !data.optBoolean("needsUpdate") && data.has("status")) {
                JSONObject status = data.getJSONObject("status");
                if ("enabled".equals(status.optString("desired")) && "stopped".equals(status.optString("state"))) {
                    // rearm rechecks intent under the same lock as an explicit stop.
                    data.put("status", new JSONObject(requireSuccess(control("rearm"))));
                }
            }
            return new JSONObject().put("ok", true).put("data", data).toString();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return failure("The device service was interrupted.");
        } catch (Exception error) {
            String message = error.getMessage();
            return failure(message == null || message.trim().isEmpty() ? "The device service failed." : message);
        }
    }

    private void setAction(Long split, String action, String target) throws IOException, InterruptedException {
        if (action.length() > 30 || target.length() > 300) {
            throw new IOException("Invalid action or target.");
        }
        List<String> args = new ArrayList<>();
        args.add(split == null ? "action" : "long");
        if (split != null) args.add(Long.toString(split));
        args.add(action);
        if (!target.isEmpty()) args.add(target);
        requireSuccess(control(args.toArray(new String[0])));
    }

    private static String failure(String message) {
        return "{\"ok\":false,\"error\":" + JSONObject.quote(message) + "}";
    }

    private static void requireSupportedPhone() throws IOException {
        if (!SUPPORTED_MODEL.equals(Build.MODEL)) {
            throw new IOException("This listener is built for the OnePlus Ace 5 (PKG110).");
        }
    }

    private JSONObject readSnapshot() throws Exception {
        if (!SUPPORTED_MODEL.equals(Build.MODEL)) {
            return new JSONObject().put("supported", false);
        }
        if (!Files.isRegularFile(CONTROL, LinkOption.NOFOLLOW_LINKS)) {
            return new JSONObject().put("installed", false);
        }
        Result result = control("snapshot");
        if (result.exitCode == 2) {
            return new JSONObject().put("installed", true).put("needsUpdate", true);
        }
        JSONObject snapshot = new JSONObject(requireSuccess(result));
        if (snapshot.optInt("serviceVersion") < SERVICE_VERSION) {
            snapshot.put("needsUpdate", true);
        }
        return snapshot;
    }

    private static Result control(String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(Arrays.asList("/system/bin/sh", CONTROL.toString(),
                arguments[0], DIRECTORY.toString()));
        command.addAll(Arrays.asList(arguments).subList(1, arguments.length));
        return run(command);
    }

    private void installCore() throws IOException, InterruptedException {
        var privateDirectory = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
        Files.createDirectories(DIRECTORY, privateDirectory);
        if (!Files.isDirectory(DIRECTORY, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("The PowerVoice directory is invalid.");
        }
        Path staging = Files.createTempDirectory(DIRECTORY, "update-", privateDirectory);
        try (ZipFile contents = new ZipFile(apk.toFile())) {
            for (String name : ARTIFACTS) {
                ZipEntry entry = contents.getEntry("assets/device/" + name);
                if (entry == null) {
                    throw new IOException("The APK is missing a PowerVoice device file.");
                }
                try (InputStream input = contents.getInputStream(entry)) {
                    Files.copy(input, staging.resolve(name));
                }
            }
            requireSuccess(run(Arrays.asList("/system/bin/sh", staging.resolve("control.sh").toString(),
                    "install", DIRECTORY.toString(), staging.getFileName().toString())));
        } finally {
            for (String name : ARTIFACTS) {
                Files.deleteIfExists(staging.resolve(name));
            }
            Files.deleteIfExists(staging);
        }
    }

    private static Result run(List<String> command) throws IOException, InterruptedException {
        Path output = Files.createTempFile(TEMP, ".powervoice-", ".log");
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(output.toFile()).start();
            if (!process.waitFor(12, TimeUnit.SECONDS)) {
                throw new IOException("The device service timed out. Refresh its status before retrying.");
            }
            if (Files.size(output) > 8192) {
                throw new IOException("The device service returned too much output.");
            }
            return new Result(process.exitValue(),
                    new String(Files.readAllBytes(output), StandardCharsets.UTF_8).trim());
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            Files.deleteIfExists(output);
        }
    }

    private static String requireSuccess(Result result) throws IOException {
        if (result.exitCode != 0) {
            throw new IOException(result.output.isEmpty() ? "The device command failed." : result.output);
        }
        return result.output;
    }

    private record Result(int exitCode, String output) {}
}
