package org.codexide;

import java.util.List;
import org.codexide.codex.model.Model;
import org.codexide.codex.model.ReasoningEffort;
import org.codexide.codex.rpc.JsonRpcException;
import org.codexide.json.JSONObject;

/** Cross-platform precedence checks against an in-memory JSON-RPC server. */
public final class CliModelSettingsTests {
    private static void check(boolean ok,String message){RegressionTests.require(ok,message);}
    public static void main(String[] args) throws Exception {
        try(final RecoveryTests.Server server=new RecoveryTests.Server()) {
            server.client.start();
            final Model recommendation=Model.fromJson(new JSONObject("{\"model\":\"recommended\",\"isDefault\":true,\"defaultReasoningEffort\":\"medium\"}"));
            final List<Model> catalog=List.of(recommendation);
            server.config=new JSONObject("{\"model\":\"configured-model\",\"model_reasoning_effort\":\"high\"}");
            final CliModelSettings inherited=CliModelSettings.resolve(server.client,"/project with spaces",null,null,catalog);
            check(inherited.model().equals("configured-model") && inherited.effort()==ReasoningEffort.HIGH,"effective CLI configuration wins over catalog recommendation");
            final JSONObject read=server.waitFor("config/read").optJSONObject("params");
            check("/project with spaces".equals(read.optString("cwd","")) && !read.optBoolean("includeLayers",true),"read configuration for the correct project without retaining secret-bearing layers");
            final CliModelSettings explicit=CliModelSettings.resolve(server.client,null,"chosen-model",ReasoningEffort.LOW,catalog);
            check(explicit.model().equals("chosen-model") && explicit.effort()==ReasoningEffort.LOW,"explicit UI choices win");
            final CliModelSettings mixed=CliModelSettings.resolve(server.client,null,"chosen-model",null,catalog);
            check(mixed.model().equals("chosen-model") && mixed.effort()==ReasoningEffort.HIGH,"model and effort inherit independently");
            server.config=new JSONObject("{\"model\":\"edited-model\",\"model_reasoning_effort\":\"low\"}");
            check(CliModelSettings.resolve(server.client,null,null,null,catalog).model().equals("edited-model"),"later tasks see changed configuration and reset an older thread override");
            server.config=new JSONObject();
            final CliModelSettings implicit=CliModelSettings.resolve(server.client,null,null,null,catalog);
            check(implicit.model().equals("recommended") && implicit.effort()==ReasoningEffort.MEDIUM,"implicit CLI default is used only when no model is configured");
            server.config=null;
            try {CliModelSettings.resolve(server.client,null,null,null,catalog);throw new AssertionError("invalid config response accepted");}
            catch(JsonRpcException ex){check(!ex.outcomeUnknown(),"failed config resolution is known unsent");}
            check(CliModelSettings.resolve(server.client,null,"explicit-offline",ReasoningEffort.LOW,catalog).model().equals("explicit-offline"),"explicit choices remain usable without a config read");
            check(server.turns.get()==0,"configuration resolution never starts or retries a model turn");
        }
        System.out.println("PASS: CLI model/config precedence, project layering request, explicit overrides and safe default failures");
    }
}
