package org.codexide.codex.model;

import org.codexide.json.JSONObject;

/**
 * Builds a typed model object from a JSON object. Used by {@link Page} to
 * deserialize list entries without relying on lambdas.
 */
public interface ItemFactory<T> {

    T create(JSONObject object);
}
