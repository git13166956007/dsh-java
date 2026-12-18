package io.github.git13166956007.aster.test;

import io.github.git13166956007.aster.agent.AgentLoop;
import io.github.git13166956007.aster.agent.AgentProfileRegistry;
import io.github.git13166956007.aster.agent.AgentContinuationStore;
import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.context.ContextManager;
import io.github.git13166956007.aster.memory.MemoryManager;
import io.github.git13166956007.aster.plugin.AsterServices;
import io.github.git13166956007.aster.run.RunManager;
import io.github.git13166956007.aster.skill.SkillRegistry;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.core.scope.Scope;

/** Test-only bootstrap helper; production code must enter through a Scope. */
public final class AgentTestSupport {
    private AgentTestSupport() { }

    public static AgentLoop loop(ChatModel model, ToolRegistry tools, Object... values) {
        if (values == null || values.length == 0 || !(values[values.length - 1] instanceof Integer maxTurns)) {
            throw new IllegalArgumentException("test agent requires maxTurns as the last argument");
        }
        SkillRegistry skills = values.length > 1 ? (SkillRegistry) values[0] : null;
        AgentProfileRegistry profiles = values.length > 2 ? (AgentProfileRegistry) values[1] : null;
        MemoryManager memories = values.length > 3 ? (MemoryManager) values[2] : null;
        RunManager runs = values.length > 4 ? (RunManager) values[3] : null;
        AgentContinuationStore continuations = values.length > 5 ? (AgentContinuationStore) values[4] : null;
        ContextManager contexts = values.length > 7 ? (ContextManager) values[6] : null;
        if (model == null || tools == null) throw new IllegalArgumentException("model and tools are required");

        Scope scope = new Scope("test-agent");
        scope.provide(AsterServices.CHAT_MODEL, model);
        scope.provide(AsterServices.TOOLS, tools);
        if (skills != null) scope.provide(AsterServices.SKILLS, skills);
        if (profiles != null) scope.provide(AsterServices.AGENTS, profiles);
        if (memories != null) scope.provide(AsterServices.MEMORIES, memories);
        if (runs != null) scope.provide(AsterServices.RUNS, runs);
        if (continuations != null) scope.provide(AsterServices.CONTINUATIONS, continuations);
        if (contexts != null) scope.provide(AsterServices.CONTEXT, contexts);
        return new AgentLoop(scope, maxTurns);
    }
}
