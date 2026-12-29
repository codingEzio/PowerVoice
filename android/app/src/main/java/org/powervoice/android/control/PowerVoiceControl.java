// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

public interface PowerVoiceControl extends AutoCloseable {
    enum Access {
        UNAVAILABLE, CONNECTING, CONNECTED
    }

    interface Observer {
        void onAccess(Access access);
        void onBusy(boolean busy);
        void onSnapshot(DeviceSnapshot snapshot);
        void onFailure(String message);
    }

    void open(Observer observer);
    void refresh();
    void install();
    void setEnabled(boolean enabled);
    void setAction(DeviceSnapshot.Action action, String target);
    void setLongAction(long threshold, DeviceSnapshot.Action action, String target);
    void setHold(long minimum, long maximum);
    void resetHold();
    void setEdgeFeedback(boolean enabled);
    void preview();
    @Override void close();
}
