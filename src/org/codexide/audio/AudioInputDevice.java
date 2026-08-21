package org.codexide.audio;

/** One selectable Java Sound capture device. */
public final class AudioInputDevice {

    private final String id;
    private final String displayName;
    private final String savedName;

    AudioInputDevice(final String id, final String displayName) {
        this(id, displayName, displayName);
    }

    AudioInputDevice(final String id, final String displayName, final String savedName) {
        this.id = id == null ? "" : id;
        this.displayName = displayName;
        this.savedName = savedName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String savedName() {
        return savedName;
    }
}
