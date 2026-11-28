package org.codexide;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

public final class OpenCodexHandler extends AbstractHandler {
    @Override public Object execute(final ExecutionEvent event) throws ExecutionException {
        ConversationViews.openNew();
        return null;
    }
}
