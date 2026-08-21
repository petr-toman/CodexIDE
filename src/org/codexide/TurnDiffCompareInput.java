package org.codexide;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.CompareUI;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.swt.graphics.Image;

/**
 * Compare-editor input for a Codex turn's cumulative unified diff, embedded in the Changes tab by
 * {@link TurnDiffViewer}. The unified diff is reconstructed into a "before" and "after" side per
 * file (context and {@code -} lines on the left, context and {@code +} lines on the right), so
 * each changed file is shown in the platform's side-by-side merge viewer.
 */
public final class TurnDiffCompareInput extends CompareEditorInput {

    private final String unifiedDiff;

    TurnDiffCompareInput(final String unifiedDiff) {
        super(new CompareConfiguration());
        this.unifiedDiff = unifiedDiff;
        final CompareConfiguration config = getCompareConfiguration();
        config.setLeftLabel("Before");
        config.setRightLabel("After (Codex changes)");
        config.setLeftEditable(false);
        config.setRightEditable(false);
        setTitle("Codex changes");
    }

    @Override
    protected Object prepareInput(final IProgressMonitor monitor) {
        final DiffNode root = new DiffNode(Differencer.NO_CHANGE);
        for (final UnifiedDiffParser.FileDiff file : UnifiedDiffParser.parse(unifiedDiff)) {
            final DiffElement left = new DiffElement(file.path, file.before.toString());
            final DiffElement right = new DiffElement(file.path, file.after.toString());
            // Auto-registers with the parent container.
            new DiffNode(root, Differencer.CHANGE, null, left, right);
        }
        return root;
    }

    /** One side of a file comparison, exposed as a typed text stream. */
    private static final class DiffElement implements ITypedElement, IStreamContentAccessor {

        private final String name;
        private final byte[] content;

        DiffElement(final String name, final String content) {
            this.name = name;
            this.content = content.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Image getImage() {
            return CompareUI.getImage(getType());
        }

        @Override
        public String getType() {
            final int dot = name.lastIndexOf('.');
            if (dot >= 0 && dot < name.length() - 1) {
                return name.substring(dot + 1);
            }
            return ITypedElement.TEXT_TYPE;
        }

        @Override
        public InputStream getContents() {
            return new ByteArrayInputStream(content);
        }
    }
}
