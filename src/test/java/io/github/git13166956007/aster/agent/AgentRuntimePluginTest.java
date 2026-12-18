package io.github.git13166956007.aster.agent;

import io.github.git13166956007.aster.core.AsterRuntime;
import io.github.git13166956007.aster.plugin.AsterServices;
import io.github.git13166956007.aster.plugin.RuntimeServicePlugin;
import io.github.git13166956007.aster.tool.ToolRegistry;
import io.github.git13166956007.aster.core.profile.RuntimeProfile;
import io.github.git13166956007.aster.agent.InMemoryAgentProfileStore;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class AgentRuntimePluginTest {
    @Test
    void agentResolvesModelAndEventsFromRuntimeScope() throws Exception {
        ChatModel fallback = (messages, tools) -> new ModelResponse("fallback", List.of(), "stop");
        ChatModel runtimeModel = (messages, tools) -> new ModelResponse(messages.get(0).content(), List.of(), "stop");
        AsterRuntime runtime = new AsterRuntime();
        runtime.install(new RuntimeServicePlugin<>("events", AsterServices.EVENTS, runtime.events()));
        runtime.install(new RuntimeServicePlugin<>("model", AsterServices.CHAT_MODEL, runtimeModel));
        runtime.install(new RuntimeServicePlugin<>("tools", AsterServices.TOOLS, new ToolRegistry()));
        runtime.events().on(AgentEvents.MODEL_REQUEST, (request, next) -> {
            List<ChatMessage> messages = new java.util.ArrayList<>(request.messages());
            messages.set(0, ChatMessage.system("rewritten"));
            return next.proceed(new AgentEvents.ModelRequest(request.runId(), messages, request.tools(),
                    request.apiKey(), request.modelId(), request.streaming()));
        });
        AgentLoop loop = new AgentLoop(runtime.scope(), 2);
        runtime.start();

        assertEquals("rewritten", loop.runDetailed("hello").answer());
        runtime.close();
    }

    @Test
    void runtimeProfileSuppliesPromptAndPermissionDefaults() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> prompt = new java.util.concurrent.atomic.AtomicReference<>();
        ChatModel model = (messages, tools) -> {
            prompt.set(messages.get(0).content());
            return new ModelResponse("done", List.of(), "stop");
        };
        AsterRuntime runtime = new AsterRuntime();
        runtime.scope().withProfile(new RuntimeProfile("root-agent", null, "profile-model",
                "profile prompt", java.util.Set.of(), java.util.Set.of(),
                java.util.Map.of("tool.*", "deny")));
        runtime.install(new RuntimeServicePlugin<>("model", AsterServices.CHAT_MODEL, model));
        runtime.install(new RuntimeServicePlugin<>("tools", AsterServices.TOOLS, new ToolRegistry()));
        AgentLoop loop = new AgentLoop(runtime.scope(), 2);
        try {
            assertEquals("done", loop.runDetailed("hello").answer());
            assertTrue(prompt.get().contains("Profile instructions:"));
            assertEquals("profile-model", runtime.scope().profile().modelId());
        } finally {
            runtime.close();
        }
    }

    @Test
    void activeAgentProfileOwnsRunsWhenAgentIdIsOmitted() throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> agentId = new java.util.concurrent.atomic.AtomicReference<>();
        ChatModel model = (messages, tools) -> new ModelResponse("done", List.of(), "stop");
        io.github.git13166956007.aster.agent.AgentProfileRegistry profiles =
                new io.github.git13166956007.aster.agent.AgentProfileRegistry(new InMemoryAgentProfileStore(), 2);
        io.github.git13166956007.aster.agent.AgentProfile profile = profiles.list().get(0);
        AsterRuntime runtime = new AsterRuntime();
        runtime.install(new RuntimeServicePlugin<>("events", AsterServices.EVENTS, runtime.events()));
        runtime.install(new RuntimeServicePlugin<>("model", AsterServices.CHAT_MODEL, model));
        runtime.install(new RuntimeServicePlugin<>("tools", AsterServices.TOOLS, new ToolRegistry()));
        runtime.install(new RuntimeServicePlugin<>("agents", AsterServices.AGENTS, profiles));
        runtime.events().on(AgentEvents.RUN, (event, next) -> {
            agentId.set(event.agentId());
            return next.proceed(event);
        });
        AgentLoop loop = new AgentLoop(runtime.scope(), 2);
        try {
            assertEquals("done", loop.runDetailed("hello").answer());
            assertEquals(profile.id(), agentId.get());
        } finally {
            runtime.close();
        }
    }
}
