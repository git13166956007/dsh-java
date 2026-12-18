package io.github.git13166956007.aster.todo;

import java.time.Instant;

public record TodoItem(
        String id,
        String conversationId,
        String listName,
        String text,
        boolean done,
        boolean inProgress,
        int position,
        Instant createdAt,
        Instant updatedAt) {

    public TodoItem {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("todo id must not be blank");
        if (conversationId == null || conversationId.isBlank()) {
            throw new IllegalArgumentException("conversation id must not be blank");
        }
        if (listName == null || listName.isBlank()) listName = "main";
        if (text == null || text.isBlank()) throw new IllegalArgumentException("todo text must not be blank");
        if (done) inProgress = false;
        if (position < 0) position = 0;
        Instant now = Instant.now();
        createdAt = createdAt == null ? now : createdAt;
        updatedAt = updatedAt == null ? now : updatedAt;
    }

    public TodoItem(String id, String conversationId, String listName, String text, boolean done,
                    int position, Instant createdAt, Instant updatedAt) {
        this(id, conversationId, listName, text, done, false, position, createdAt, updatedAt);
    }
}
