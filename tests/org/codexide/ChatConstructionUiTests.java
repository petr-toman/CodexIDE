package org.codexide;

import java.lang.reflect.Field;
import org.codexide.audio.AudioTranscriptionPreferences;
import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

/** Construct the actual chat surface, with an isolated preference store and no external account. */
public final class ChatConstructionUiTests {
    /** Keep the real plugin singleton while isolating the Eclipse preference backing service. */
    private static final class MemoryStore extends ScopedPreferenceStore {
        private final PreferenceStore values = new PreferenceStore();
        MemoryStore() { super(null, "codexide-test"); }
        @Override public boolean getBoolean(String name) { return values.getBoolean(name); }
        @Override public int getInt(String name) { return values.getInt(name); }
        @Override public String getString(String name) { return values.getString(name); }
        @Override public void setValue(String name, boolean value) { values.setValue(name, value); }
        @Override public void setValue(String name, int value) { values.setValue(name, value); }
        @Override public void setValue(String name, String value) { values.setValue(name, value); }
        @Override public void setDefault(String name, boolean value) { values.setDefault(name, value); }
        @Override public void setDefault(String name, int value) { values.setDefault(name, value); }
        @Override public void setDefault(String name, String value) { values.setDefault(name, value); }
        @Override public void addPropertyChangeListener(IPropertyChangeListener listener) { values.addPropertyChangeListener(listener); }
        @Override public void removePropertyChangeListener(IPropertyChangeListener listener) { values.removePropertyChangeListener(listener); }
        @Override public void save() { }
    }
    public static void main(final String[] args) throws Exception {
        final Display display = new Display();
        final Field singleton = CodexPlugin.class.getDeclaredField("instance");
        singleton.setAccessible(true);
        final Object previous = singleton.get(null);
        final CodexPlugin plugin = new CodexPlugin();
        final Field preferences = AbstractUIPlugin.class.getDeclaredField("preferenceStore");
        preferences.setAccessible(true);
        final MemoryStore store = new MemoryStore();
        ConversationPreferences.initialize(store);
        AudioTranscriptionPreferences.initializeDefaults(store);
        preferences.set(plugin, store); singleton.set(null, plugin);
        try {
            for (final int mode : new int[] { 0, 1, 2, 3 }) {
                store.setValue(ConversationPreferences.MODE, mode);
                store.setValue(ConversationPreferences.MODEL, "A saved model with a long display name");
                final CodexUiSession session = new CodexUiSession(display);
                final Shell shell = new Shell(display); shell.setSize(500, 750); shell.setLayout(new FillLayout());
                try {
                    final CodexChatComposite chat = new CodexChatComposite(shell, session);
                    shell.open(); shell.layout(true, true);
                    for (int i = 0; i < 20; i++) { while (display.readAndDispatch()) { } }
                    RegressionTests.require(!chat.isDisposed(), "actual chat created for saved mode " + mode);
                    final ChatComposer composer = PresentationUiTests.find(chat, ChatComposer.class).get(0);
                    composer.input.setText("A restored draft\nwith another line");
                    shell.setSize(340, 600); shell.layout(true, true);
                    while (display.readAndDispatch()) { }
                    RegressionTests.require(composer.input.getSize().y > 0, "actual composer laid out for saved mode " + mode);
                } finally { shell.dispose(); session.close(); }
            }
            System.out.println("PASS: actual chat construction, stored modes, draft changes and dock resizing");
        } finally {
            singleton.set(null, previous); PlanStepIcons.dispose(); display.dispose();
        }
    }
}
