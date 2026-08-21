package org.codexide;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.codexide.codex.CodexHarnessClient;
import org.codexide.codex.model.Model;
import org.codexide.codex.model.ReasoningEffort;

/**
 * Session-wide cache of the models returned by {@code model/list}, with the reasoning efforts each
 * model supports. Filled once right after the App Server connection is established (the plugin
 * connects eagerly at startup, see {@link CodexPlugin#start}), so every model selector opens on
 * cached data instead of issuing its own {@code model/list} round-trip.
 *
 * <p>
 * The snapshot is immutable and swapped atomically; readers may call {@link #models()} from any
 * thread. Listeners are notified (on the calling thread) whenever a fresh snapshot is published,
 * and are replayed immediately on registration when the cache is already loaded.
 */
public final class ModelCatalog {

    /** Notified with every published snapshot. May be called on any thread. */
    public interface Listener {
        void modelsLoaded(List<Model> models);
    }

    private static final Logger LOGGER = Logger.getLogger(ModelCatalog.class.getName());

    private final List<Listener> listeners = new CopyOnWriteArrayList<Listener>();
    private volatile List<Model> models = Collections.emptyList();
    private volatile boolean loaded;

    /** Whether a snapshot has been published (an empty server list still counts as loaded). */
    public boolean isLoaded() {
        return loaded;
    }

    /** Current snapshot (immutable, possibly empty while the startup load has not finished). */
    public List<Model> models() {
        return models;
    }

    /**
     * Registers a listener. When a snapshot is already cached it is replayed immediately, so a
     * freshly opened selector populates without waiting for the next refresh.
     */
    public void addListener(final Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.add(listener);
        if (loaded) {
            listener.modelsLoaded(models);
        }
    }

    public void removeListener(final Listener listener) {
        listeners.remove(listener);
    }

    /**
     * Blocking: fetches {@code model/list} through {@code client} and publishes the snapshot.
     * Call from a worker thread, never from the UI thread. Returns false (and keeps the previous
     * snapshot) when the fetch fails.
     */
    public boolean load(final CodexHarnessClient client) {
        if (client == null) {
            return false;
        }
        try {
            publish(client.models().list(50, false).data());
            return true;
        } catch (final Exception ex) {
            LOGGER.log(Level.WARNING, "Unable to load the model list", ex);
            return false;
        }
    }

    /** Publishes a snapshot (null entries dropped) and notifies the listeners. */
    private void publish(final List<Model> fresh) {
        final List<Model> cleaned = new ArrayList<Model>();
        if (fresh != null) {
            for (final Model model : fresh) {
                if (model != null) {
                    cleaned.add(model);
                }
            }
        }
        final List<Model> snapshot = Collections.unmodifiableList(cleaned);
        models = snapshot;
        loaded = true;
        for (final Listener listener : listeners) {
            listener.modelsLoaded(snapshot);
        }
    }

    /** The cached model whose id matches {@code id}, or null. */
    public Model find(final String id) {
        if (id == null) {
            return null;
        }
        for (final Model model : models) {
            if (id.equals(modelId(model))) {
                return model;
            }
        }
        return null;
    }

    /** The model flagged {@code isDefault} by the server, or null. */
    public Model defaultModel() {
        for (final Model model : models) {
            if (Boolean.TRUE.equals(model.isDefault())) {
                return model;
            }
        }
        return null;
    }

    /** Wire id of a model entry ({@code model}, falling back to {@code id}). */
    public static String modelId(final Model model) {
        return model.model() != null ? model.model() : model.id();
    }

    /**
     * Efforts selectable for {@code model}: the server-declared supported list, or every known
     * effort when the server did not say (unknown/custom model, older server).
     */
    public static List<ReasoningEffort> effortsFor(final Model model) {
        final List<ReasoningEffort> supported = model == null ? null : model.supportedReasoningEfforts();
        return supported == null || supported.isEmpty() ? Arrays.asList(ReasoningEffort.values()) : supported;
    }

    /** Efforts selectable for the cached model with id {@code modelId} (same fallback rule). */
    public List<ReasoningEffort> effortsFor(final String modelId) {
        return effortsFor(find(modelId));
    }

    /** Default effort of the cached model with id {@code modelId}, or null when unknown. */
    public ReasoningEffort defaultEffortFor(final String modelId) {
        final Model model = find(modelId);
        return model == null ? null : ReasoningEffort.fromWire(model.defaultReasoningEffort());
    }
}
