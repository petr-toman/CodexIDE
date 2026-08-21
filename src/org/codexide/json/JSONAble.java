package org.codexide.json;

public interface JSONAble {

    public JSONObject toJSON();

    public void fromJSON(JSONObject json);
}
