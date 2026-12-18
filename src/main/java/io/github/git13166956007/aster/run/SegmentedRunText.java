package io.github.git13166956007.aster.run;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/** Collects a single display item's text into bounded, independently writable UTF-8 blocks. */
final class SegmentedRunText {
    interface BlockWriter {
        void write(int index, String content) throws Exception;
    }

    private record Block(int index, String content) { }

    private final int maxBytes;
    private final Deque<Block> completed = new ArrayDeque<>();
    private final StringBuilder active = new StringBuilder();
    private int activeBytes;
    private int activeIndex;
    private boolean dirty;

    SegmentedRunText(int maxBytes) {
        if (maxBytes < 4) throw new IllegalArgumentException("block size must accommodate one UTF-8 code point");
        this.maxBytes = maxBytes;
    }

    synchronized void append(String text) {
        if (text == null || text.isEmpty()) return;
        // Validate before changing any block, so invalid input can never be partially appended.
        for (int i = 0; i < text.length(); i++) {
            char value = text.charAt(i);
            if (Character.isHighSurrogate(value)) {
                if (++i >= text.length() || !Character.isLowSurrogate(text.charAt(i)))
                    throw new IllegalArgumentException("text contains an unpaired surrogate");
            } else if (Character.isLowSurrogate(value)) {
                throw new IllegalArgumentException("text contains an unpaired surrogate");
            }
        }
        for (int offset = 0; offset < text.length();) {
            int cp = text.codePointAt(offset);
            if (Character.isSurrogate(text.charAt(offset)) && Character.charCount(cp) == 1) {
                throw new IllegalArgumentException("text contains an unpaired surrogate");
            }
            String character = new String(Character.toChars(cp));
            int bytes = character.getBytes(StandardCharsets.UTF_8).length;
            if (activeBytes + bytes > maxBytes) {
                completed.addLast(new Block(activeIndex++, active.toString()));
                active.setLength(0);
                activeBytes = 0;
            }
            active.append(character);
            activeBytes += bytes;
            dirty = true;
            offset += Character.charCount(cp);
        }
    }

    /** Successful writes are not repeated; an unsuccessful block remains available for retry. */
    synchronized void flush(BlockWriter writer) throws Exception {
        while (!completed.isEmpty()) {
            Block block = completed.peekFirst();
            writer.write(block.index(), block.content());
            completed.removeFirst();
        }
        if (dirty && !active.isEmpty()) {
            writer.write(activeIndex, active.toString());
            dirty = false;
        }
    }
}
