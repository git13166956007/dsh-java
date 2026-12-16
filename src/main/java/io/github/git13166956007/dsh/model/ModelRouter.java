package io.github.git13166956007.dsh.model;

import io.github.git13166956007.dsh.agent.ChatMessage;
import io.github.git13166956007.dsh.agent.ChatModel;
import io.github.git13166956007.dsh.agent.ModelResponse;
import io.github.git13166956007.dsh.agent.ModelStreamListener;
import io.github.git13166956007.dsh.provider.deepseek.DeepSeekChatModel;
import io.github.git13166956007.dsh.provider.deepseek.ModelConfigurationException;
import io.github.git13166956007.dsh.provider.deepseek.ModelQuotaException;
import io.github.git13166956007.dsh.provider.openai.OpenAiCompatibleChatModel;
import java.io.IOException;
import java.net.http.HttpTimeoutException;
import io.github.git13166956007.dsh.tool.ToolDefinition;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ModelRouter implements ChatModel {
    private final ModelRegistry registry;
    private final ObjectMapper objectMapper;
    private volatile ModelConnectionPool connectionPool;

    public void setConnectionPool(ModelConnectionPool pool) { this.connectionPool = pool; }

    public ModelRouter(ModelRegistry registry, ObjectMapper objectMapper) {
        this.registry = registry;
        this.objectMapper = objectMapper;
        registerBuiltInProviders();
    }

    @Override
    public ModelTokenizer tokenizer(String modelId) {
        return registry.tokenizer(modelId);
    }

    @Override
    public int contextWindow(String modelId) {
        return registry.contextWindow(modelId);
    }

    @Override
    public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools) throws Exception {
        return complete(messages, tools, null, null);
    }

    @Override
    public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools,
                                  String apiKey, String modelId) throws Exception {
        return complete(messages, tools, apiKey, modelId, null);
    }

    @Override
    public ModelResponse complete(List<ChatMessage> messages, List<ToolDefinition> tools,
                                  String apiKey, String modelId, String reasoningEffort) throws Exception {
        Exception lastFailure = null;
        for (ModelProfileData profile : registry.resolveCandidates(modelId)) {
            long started = System.nanoTime();
            String profId = profile.id() != null ? profile.id() : (modelId != null ? modelId : "default");
            if (connectionPool != null) {
                if (!connectionPool.tryAcquireRateLimited(profId, 60000)) {
                    throw new ModelQuotaException("rate limit exceeded for model: " + profId);
                }
            }
            try {
                ModelResponse response = client(withReasoningEffort(profile, reasoningEffort)).complete(messages, effectiveTools(profile, tools), apiKey);
                registry.recordSuccess(profile.id(), elapsedMs(started));
                registry.recordUsage(profile.id(), messages, response);
                return response;
            } catch (Exception exception) {
                registry.recordFailure(profile.id(), elapsedMs(started), exception);
                if (!shouldFailover(profile, exception)) throw exception;
                if (lastFailure != null) exception.addSuppressed(lastFailure);
                lastFailure = exception;
            } finally {
                if (connectionPool != null) connectionPool.release(profId);
            }
        }
        throw lastFailure == null ? new IllegalStateException("no model candidates available") : lastFailure;
    }

    @Override
    public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> tools,
                                String apiKey, String modelId, ModelStreamListener listener) throws Exception {
        return stream(messages, tools, apiKey, modelId, null, listener);
    }

    @Override
    public ModelResponse stream(List<ChatMessage> messages, List<ToolDefinition> tools,
                                String apiKey, String modelId, String reasoningEffort,
                                ModelStreamListener listener) throws Exception {
        Exception lastFailure = null;
        AtomicBoolean emitted = new AtomicBoolean(false);
        for (ModelProfileData profile : registry.resolveCandidates(modelId)) {
            String profId = profile.id() != null ? profile.id() : (modelId != null ? modelId : "default");
            List<ToolDefinition> effectiveTools = effectiveTools(profile, tools);
            long started = System.nanoTime();
            try {
                ModelStreamListener guardedListener = new ModelStreamListener() {
                    @Override
                    public void onText(String delta) {
                        if (delta != null && !delta.isEmpty()) emitted.set(true);
                        listener.onText(delta);
                    }

                    @Override
                    public void onReasoning(String delta) {
                        if (delta != null && !delta.isEmpty()) emitted.set(true);
                        listener.onReasoning(delta);
                    }
                };
                ModelResponse response;
                if (!profile.supportsStreaming()) {
                    response = client(withReasoningEffort(profile, reasoningEffort)).complete(messages, effectiveTools, apiKey);
                    emitResponse(response, guardedListener);
                } else {
                    response = client(withReasoningEffort(profile, reasoningEffort)).stream(messages, effectiveTools, apiKey, guardedListener);
                    // Some compatible endpoints return a normal JSON completion despite stream=true.
                    if (!emitted.get()) emitResponse(response, guardedListener);
                }
                registry.recordSuccess(profile.id(), elapsedMs(started));
                registry.recordUsage(profile.id(), messages, response);
                return response;
            } catch (Exception exception) {
                registry.recordFailure(profile.id(), elapsedMs(started), exception);
                if (!shouldFailover(profile, exception)) throw exception;
                if (emitted.get()) throw exception;
                if (lastFailure != null) exception.addSuppressed(lastFailure);
                lastFailure = exception;
            } finally {
                if (connectionPool != null) connectionPool.release(profId);
            }
        }
        throw lastFailure == null ? new IllegalStateException("no model candidates available") : lastFailure;
    }

    private static List<ToolDefinition> effectiveTools(ModelProfileData profile, List<ToolDefinition> tools) {
        return profile.supportsTools() ? tools : List.of();
    }

    private static void emitResponse(ModelResponse response, ModelStreamListener listener) {
        if (response == null) return;
        if (response.reasoningContent() != null && !response.reasoningContent().isEmpty()) {
            listener.onReasoning(response.reasoningContent());
        }
        if (response.content() != null && !response.content().isEmpty()) {
            listener.onText(response.content());
        }
    }

    private static long elapsedMs(long started) {
        return Math.max(0, (System.nanoTime() - started) / 1_000_000);
    }

    private static boolean shouldFailover(ModelProfileData profile, Exception exception) {
        ModelFailoverPolicy policy = ModelFailoverPolicy.parse(profile.failoverPolicy());
        return switch (policy) {
            case ANY_FAILURE -> true;
            case DISABLED -> false;
            case TRANSIENT_FAILURE -> isTransient(exception);
        };
    }

    private static boolean isTransient(Exception exception) {
        if (exception instanceof ModelQuotaException || exception instanceof ModelConfigurationException) return false;
        if (exception instanceof IOException || exception instanceof HttpTimeoutException) return true;
        String message = exception.getMessage();
        if (message == null) return false;
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("API returned (408|409|425|429|500|502|503|504):")
                .matcher(message);
        return matcher.find();
    }

    private ChatModel client(ModelProfileData profile) {
        ModelProvider provider = registry.provider(profile.provider());
        if (provider == null) {
            throw new IllegalArgumentException("unsupported model provider: " + profile.provider());
        }
        return provider.create(profile, objectMapper);
    }

    private ModelProfileData withReasoningEffort(ModelProfileData profile, String effort) {
        if (effort == null) return profile;
        if (!java.util.Set.of("none", "minimal", "low", "medium", "high", "xhigh", "max").contains(effort)) {
            throw new IllegalArgumentException("unsupported reasoning effort: " + effort);
        }
        if (!java.util.Set.of("openai", "openai_compatible", "deepseek").contains(profile.provider())) {
            throw new IllegalArgumentException("model provider does not support per-request reasoning effort: " + profile.provider());
        }
        try {
            tools.jackson.databind.node.ObjectNode options = profile.requestOptionsJson() == null
                    || profile.requestOptionsJson().isBlank() ? objectMapper.createObjectNode()
                    : (tools.jackson.databind.node.ObjectNode) objectMapper.readTree(profile.requestOptionsJson());
            boolean deepSeek = "deepseek".equals(profile.provider())
                    || profile.baseUrl() != null && "api.deepseek.com".equalsIgnoreCase(java.net.URI.create(profile.baseUrl()).getHost());
            if (deepSeek) {
                tools.jackson.databind.JsonNode currentThinking = options.path("thinking");
                tools.jackson.databind.node.ObjectNode thinking = currentThinking.isObject()
                        ? (tools.jackson.databind.node.ObjectNode) currentThinking : objectMapper.createObjectNode();
                thinking.put("type", "none".equals(effort) ? "disabled" : "enabled");
                options.set("thinking", thinking);
                if ("none".equals(effort)) options.remove("reasoning_effort");
                else options.put("reasoning_effort", effort);
            } else {
                options.put("reasoning_effort", effort);
            }
            return new ModelProfileData(profile.id(), profile.name(), profile.provider(), profile.baseUrl(), profile.model(),
                    profile.apiKey(), profile.proxyHost(), profile.proxyPort(), profile.enabled(), profile.active(),
                    profile.supportsTools(), profile.supportsStreaming(), profile.supportsVision(), profile.contextWindow(),
                    profile.temperature(), profile.topP(), profile.maxTokens(), profile.frequencyPenalty(), profile.presencePenalty(),
                    profile.timeoutSeconds(), objectMapper.writeValueAsString(options), profile.fallbackModelId(), profile.failoverPolicy(),
                    profile.inputPricePerMillionTokens(), profile.outputPricePerMillionTokens());
        } catch (Exception exception) {
            throw new IllegalArgumentException("invalid model request options", exception);
        }
    }

    private void registerBuiltInProviders() {
        registry.registerProvider(new ModelProvider() {
            @Override
            public String id() {
                return "deepseek";
            }

            @Override
            public ChatModel create(ModelProfileData profile, ObjectMapper mapper) {
                return new DeepSeekChatModel(mapper, profile.baseUrl(), profile.apiKey(), profile.model(),
                        profile.proxyHost(), profile.proxyPort(), profile.temperature(), profile.topP(),
                        profile.maxTokens(), profile.frequencyPenalty(), profile.presencePenalty(),
                        profile.timeoutSeconds(), profile.requestOptionsJson());
            }

            @Override
            public List<ModelCatalogEntry> listModels(ModelProfileData profile, String requestApiKey,
                                                      ObjectMapper mapper) throws Exception {
                return new DeepSeekChatModel(mapper, profile.baseUrl(), profile.apiKey(), profile.model(),
                        profile.proxyHost(), profile.proxyPort(), profile.temperature(), profile.topP(),
                        profile.maxTokens(), profile.frequencyPenalty(), profile.presencePenalty(),
                        profile.timeoutSeconds(), profile.requestOptionsJson()).listModels(requestApiKey);
            }
        });
        registry.registerProvider(new ModelProvider() {
            @Override
            public String id() {
                return "openai";
            }

            @Override
            public ChatModel create(ModelProfileData profile, ObjectMapper mapper) {
                return openAi(profile, mapper);
            }

            @Override
            public List<ModelCatalogEntry> listModels(ModelProfileData profile, String requestApiKey,
                                                      ObjectMapper mapper) throws Exception {
                return openAiClient(profile, mapper).listModels(requestApiKey);
            }
        });
        registry.registerProvider(new ModelProvider() {
            @Override
            public String id() {
                return "openai_compatible";
            }

            @Override
            public ChatModel create(ModelProfileData profile, ObjectMapper mapper) {
                return openAi(profile, mapper);
            }

            @Override
            public List<ModelCatalogEntry> listModels(ModelProfileData profile, String requestApiKey,
                                                      ObjectMapper mapper) throws Exception {
                return openAiClient(profile, mapper).listModels(requestApiKey);
            }
        });
    }

    private static ChatModel openAi(ModelProfileData profile, ObjectMapper mapper) {
        return openAiClient(profile, mapper);
    }

    private static OpenAiCompatibleChatModel openAiClient(ModelProfileData profile, ObjectMapper mapper) {
        return new OpenAiCompatibleChatModel(mapper, profile.provider(), profile.baseUrl(), profile.apiKey(),
                profile.model(), profile.proxyHost(), profile.proxyPort(), profile.temperature(), profile.topP(),
                profile.maxTokens(), profile.frequencyPenalty(), profile.presencePenalty(), profile.timeoutSeconds(),
                profile.requestOptionsJson());
    }
}
