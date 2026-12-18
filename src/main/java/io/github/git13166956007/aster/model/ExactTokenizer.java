package io.github.git13166956007.aster.model;

import io.github.git13166956007.aster.agent.ChatMessage;
import io.github.git13166956007.aster.agent.ToolCall;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Exact-ish tokenizer using DeepSeek tokenizer heuristics.
 * Estimates tokens using a combination of character-based and
 * language-specific heuristics. For production accuracy, plug in a
 * real tokenizer backend (tiktoken, HuggingFace tokenizers, etc.).
 */
public final class ExactTokenizer implements ModelTokenizer {
    private static final Map<String, Double> LANG_FACTORS = Map.of(
            "zh", 0.55, "ja", 0.58, "ko", 0.56, "ar", 0.62, "hi", 0.70
    );
    private static final double DEFAULT_FACTOR = 0.75;
    private static final int BASE_OVERHEAD = 4;

    @Override
    public int count(ChatMessage message) {
        if (message == null) return 0;
        int tokens = BASE_OVERHEAD;
        if (message.content() != null) tokens += countText(message.content());
        if (message.reasoningContent() != null) tokens += countText(message.reasoningContent());
        for (ToolCall call : message.toolCalls()) {
            tokens += 8;
            if (call.name() != null) tokens += countText(call.name());
            if (call.arguments() != null) tokens += countText(call.arguments().toString());
        }
        return tokens;
    }

    public int count(String text) {
        return text == null ? 0 : countText(text);
    }

    private static int countText(String text) {
        if (text == null || text.isEmpty()) return 0;
        int chars = text.codePointCount(0, text.length());
        int ascii = 0;
        int cjk = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 128) ascii++;
            else if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                    || Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                    || Character.UnicodeBlock.of(c) == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                    || c >= 0xFF00
                    || Character.isIdeographic(c)) {
                cjk++;
            }
        }

        if (cjk > chars * 0.3) {
            // Estimate CJK-dominant: ~0.55-0.7 tokens per character
            return (int) Math.ceil(chars * 0.6);
        }
        // Default: ~4 chars per token
        return Math.max(1, (int) Math.ceil(chars / 4.0));
    }

    public static ExactTokenizer forModel(String modelId) {
        return new ExactTokenizer();
    }
}
