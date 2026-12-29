// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import org.json.JSONException;
import org.json.JSONObject;

public record DeviceSnapshot(boolean supported, boolean installed, boolean needsUpdate,
                             String state, boolean enabled, String lastAction,
                             Action action, String target, long minimumMs, long maximumMs,
                             boolean edgeFeedback, long splitMs, Action longer, String longerTarget) {
    public enum Action {
        CHATGPT("chatgpt"),
        GEMINI("gemini"),
        GOOGLE_VOICE("google-voice"),
        CAMERA("camera"),
        MEDIA_TOGGLE("media-toggle"),
        SYSTEM_ASSISTANT("system-assistant"),
        APP("app"),
        ACTIVITY("activity"),
        WIFI_SETTINGS("wifi-settings");

        final String command;

        Action(String command) {
            this.command = command;
        }

        static Action parse(String name) throws JSONException {
            for (Action action : values()) {
                if (action.command.equals(name)) {
                    return action;
                }
            }
            throw new JSONException("Unknown PowerVoice action.");
        }
    }

    static DeviceSnapshot read(JSONObject data) throws JSONException {
        boolean supported = data.optBoolean("supported", true);
        boolean installed = data.optBoolean("installed", false);
        boolean needsUpdate = data.optBoolean("needsUpdate", false);
        if (!supported || !installed || needsUpdate) {
            return new DeviceSnapshot(supported, installed, needsUpdate, "unknown", false, "none",
                    null, "", 0, 0, false, 0, null, "");
        }
        JSONObject status = data.getJSONObject("status");
        JSONObject selection = data.getJSONObject("selection");
        JSONObject hold = data.getJSONObject("hold");
        JSONObject split = data.optJSONObject("longHold");
        JSONObject second = split == null ? null : split.getJSONObject("selection");
        return new DeviceSnapshot(true, true, false, status.getString("state"),
                "enabled".equals(status.getString("desired")), status.getString("lastAction"),
                Action.parse(selection.getString("action")),
                selection.isNull("target") ? "" : selection.getString("target"),
                hold.getLong("minHoldMs"), hold.getLong("maxHoldMs"), data.getBoolean("edgeFeedback"),
                split == null ? 0 : split.getLong("thresholdMs"),
                second == null ? null : Action.parse(second.getString("action")),
                second == null || second.isNull("target") ? "" : second.getString("target"));
    }

    public boolean hasControls() {
        return supported && installed && !needsUpdate;
    }
}
