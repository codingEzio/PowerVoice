// SPDX-License-Identifier: GPL-3.0-only
package org.powervoice.android.control;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.Settings;

import org.powervoice.android.ui.feedback.EdgeFeedbackReceiver;

import java.io.FileNotFoundException;
import java.io.IOException;

public final class BridgeProvider extends ContentProvider {
    private static final int SHELL_UID = 2000;
    private static final String KEY = "key";
    private final EdgeCueStream edgeStream = new EdgeCueStream();

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String argument, Bundle extras) {
        requireShell();
        return switch (method) {
            case "pair" -> {
                Context app = getContext().getApplicationContext();
                new Thread(() -> EdgeFeedbackReceiver.warmUp(app), "PowerVoice warmup").start();
                Bundle result = new Bundle();
                result.putString(KEY, key(getContext()));
                yield result;
            }
            case "edge" -> edge(argument, extras);
            default -> throw new IllegalArgumentException("Unknown PowerVoice bridge operation.");
        };
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        requireShell();
        if (!"/edge-relay".equals(uri.getPath()) || !"w".equals(mode)) {
            throw new FileNotFoundException("Unknown PowerVoice stream.");
        }
        Context app = getContext().getApplicationContext();
        final long identity = Binder.clearCallingIdentity();
        try {
            if (!Settings.canDrawOverlays(app)) {
                throw new FileNotFoundException("The PowerVoice overlay permission is off.");
            }
            return edgeStream.open(app);
        } catch (IOException error) {
            if (error instanceof FileNotFoundException missing) throw missing;
            FileNotFoundException unavailable = new FileNotFoundException("Could not open the PowerVoice edge relay.");
            unavailable.initCause(error);
            throw unavailable;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private static void requireShell() {
        if (Binder.getCallingUid() != SHELL_UID) {
            throw new SecurityException("PowerVoice device control requires the authorized Android shell.");
        }
    }

    private Bundle edge(String action, Bundle extras) {
        long pressId = extras == null ? 0 : extras.getLong("pressId", 0);
        if (!EdgeFeedbackReceiver.isValidSignal(action, pressId)) {
            throw new IllegalArgumentException("Invalid PowerVoice edge signal.");
        }
        Context app = getContext().getApplicationContext();
        // A direct provider call wakes a cached process on ColorOS. Rendering stays on the UI thread.
        boolean accepted = new Handler(Looper.getMainLooper()).post(
                () -> EdgeFeedbackReceiver.deliver(app, action, pressId));
        Bundle result = new Bundle();
        result.putBoolean("edgeAccepted", accepted);
        return result;
    }

    static synchronized String key(Context context) {
        SharedPreferences preferences = context.getSharedPreferences("bridge", Context.MODE_PRIVATE);
        String saved = preferences.getString(KEY, "");
        if (saved.matches("[0-9a-f]{64}")) {
            return saved;
        }
        String key = BridgeProtocol.nonce(32);
        if (!preferences.edit().putString(KEY, key).commit()) {
            throw new IllegalStateException("Could not save the pairing key.");
        }
        return key;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        throw new UnsupportedOperationException();
    }

    @Override public String getType(Uri uri) {
        return null;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
