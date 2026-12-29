// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ShellControl implements PowerVoiceControl {
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Observer observer;
    private Access access;
    private boolean busy;

    public ShellControl(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override public void open(Observer observer) {
        this.observer = observer;
        refresh();
    }

    @Override public void refresh() {
        execute("snapshot", Collections.singletonMap("recoverEnabled", true));
    }

    @Override public void install() {
        execute("install", Collections.emptyMap());
    }

    @Override public void setEnabled(boolean enabled) {
        execute("enable", Collections.singletonMap("enabled", enabled));
    }

    @Override public void setAction(DeviceSnapshot.Action action, String target) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("action", action.command);
        fields.put("target", target);
        execute("action", fields);
    }

    @Override public void setLongAction(long threshold, DeviceSnapshot.Action action, String target) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("thresholdMs", threshold);
        fields.put("action", action == null ? "off" : action.command);
        fields.put("target", target);
        execute("long", fields);
    }

    @Override public void setHold(long minimum, long maximum) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("minimumMs", minimum);
        fields.put("maximumMs", maximum);
        execute("hold", fields);
    }

    @Override public void resetHold() {
        execute("reset-hold", Collections.emptyMap());
    }

    @Override public void setEdgeFeedback(boolean enabled) {
        execute("feedback", Collections.singletonMap("enabled", enabled));
    }

    @Override public void preview() {
        execute("preview", Collections.emptyMap());
    }

    private void execute(String operation, Map<String, Object> fields) {
        if (observer == null || busy) {
            return;
        }
        if (access != Access.CONNECTED) {
            showAccess(Access.CONNECTING);
        }
        busy = true;
        observer.onBusy(true);
        worker.execute(() -> {
            try {
                JSONObject request = new JSONObject(fields).put("operation", operation);
                String result = BridgeProtocol.request(BridgeProvider.key(context), request.toString());
                JSONObject response = new JSONObject(result);
                if (!response.getBoolean("ok")) {
                    main.post(() -> finish(Access.CONNECTED, null, response.optString("error")));
                    return;
                }
                DeviceSnapshot snapshot = DeviceSnapshot.read(response.getJSONObject("data"));
                main.post(() -> finish(Access.CONNECTED, snapshot, null));
            } catch (ConnectException error) {
                main.post(() -> finish(Access.UNAVAILABLE, null, null));
            } catch (SocketTimeoutException error) {
                main.post(() -> finish(Access.UNAVAILABLE, null, "The device service timed out."));
            } catch (IOException | JSONException | IllegalStateException error) {
                main.post(() -> finish(Access.UNAVAILABLE, null, error.getMessage()));
            }
        });
    }

    private void showAccess(Access value) {
        access = value;
        observer.onAccess(value);
    }

    private void finish(Access value, DeviceSnapshot snapshot, String error) {
        busy = false;
        if (observer == null) {
            return;
        }
        showAccess(value);
        observer.onBusy(false);
        if (snapshot != null) {
            observer.onSnapshot(snapshot);
        } else if (error != null) {
            observer.onFailure(error);
        }
    }

    @Override public void close() {
        observer = null;
        worker.shutdown();
    }
}
