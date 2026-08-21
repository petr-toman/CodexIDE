package org.codexide.audio;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;

/** Enumerates and resolves Java Sound microphone/capture mixers. */
public final class AudioInputDevices {

    public static final String SYSTEM_DEFAULT_ID = "";
    public static final String SYSTEM_DEFAULT_NAME = "System default";

    private AudioInputDevices() {
    }

    public static List<AudioInputDevice> list() {
        final List<AudioInputDevice> devices = new ArrayList<AudioInputDevice>();
        devices.add(systemDefault());
        final Mixer.Info[] infos = AudioSystem.getMixerInfo();
        final int count = infos.length;
        for (int i = 0; i < count; i++) {
            final Mixer.Info info = infos[i];
            if (supportsCapture(info)) {
                devices.add(new AudioInputDevice(id(info), displayName(info)));
            }
        }
        return devices;
    }

    public static AudioInputDevice unavailable(final String id, final String savedName) {
        final String name = savedName == null || savedName.trim().isEmpty()
                ? "Saved audio input"
                : savedName.trim();
        return new AudioInputDevice(id, name + " (unavailable; using system default)", name);
    }

    public static AudioInputDevice systemDefault() {
        return new AudioInputDevice(SYSTEM_DEFAULT_ID, SYSTEM_DEFAULT_NAME);
    }

    static Mixer resolveMixer(final String deviceId) {
        if (deviceId == null || deviceId.isEmpty()) {
            return null;
        }
        final Mixer.Info[] infos = AudioSystem.getMixerInfo();
        final int count = infos.length;
        for (int i = 0; i < count; i++) {
            if (deviceId.equals(id(infos[i]))) {
                return AudioSystem.getMixer(infos[i]);
            }
        }
        return null;
    }

    private static boolean supportsCapture(final Mixer.Info info) {
        try {
            final Line.Info[] lines = AudioSystem.getMixer(info).getTargetLineInfo();
            final int count = lines.length;
            for (int i = 0; i < count; i++) {
                if (TargetDataLine.class.isAssignableFrom(lines[i].getLineClass())) {
                    return true;
                }
            }
        } catch (final RuntimeException ex) {
            return false;
        }
        return false;
    }

    private static String id(final Mixer.Info info) {
        final String raw = safe(info.getName()) + "\n" + safe(info.getVendor()) + "\n"
                + safe(info.getVersion()) + "\n" + safe(info.getDescription());
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String displayName(final Mixer.Info info) {
        final String name = safe(info.getName()).trim();
        final String vendor = safe(info.getVendor()).trim();
        if (vendor.isEmpty() || name.toLowerCase().contains(vendor.toLowerCase())) {
            return name.isEmpty() ? "Unnamed audio input" : name;
        }
        return (name.isEmpty() ? "Unnamed audio input" : name) + " — " + vendor;
    }

    private static String safe(final String value) {
        return value == null ? "" : value;
    }
}
