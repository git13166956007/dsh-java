package io.github.git13166956007.aster.todo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class InMemoryTodoStore implements TodoStore {
    private final Map<String, List<TodoItem>> tasks = new LinkedHashMap<String, List<TodoItem>>();

    @Override
    public synchronized List<TodoItem> list(String conversationId) {
        return tasks.getOrDefault(conversationId, List.of()).stream()
                .sorted(Comparator.comparing(TodoItem::listName).thenComparingInt(TodoItem::position))
                .toList();
    }

    @Override
    public synchronized TodoItem add(String conversationId, String listName, String text) {
        String normalizedList = listName == null || listName.isBlank() ? "main" : listName.trim();
        List<TodoItem> existing = tasks.computeIfAbsent(conversationId, ignored -> new ArrayList<TodoItem>());
        int position = (int) existing.stream()
                .filter(item -> item.listName().equals(normalizedList)).count();
        TodoItem item = new TodoItem(UUID.randomUUID().toString(), conversationId, normalizedList, text,
                false, position, Instant.now(), Instant.now());
        existing.add(item);
        return item;
    }

    @Override
    public synchronized boolean setDone(String conversationId, String todoId, boolean done) {
        return updateStatus(conversationId, todoId, done, false);
    }

    @Override
    public synchronized boolean setInProgress(String conversationId, String todoId, boolean inProgress) {
        return updateStatus(conversationId, todoId, false, inProgress);
    }

    private boolean updateStatus(String conversationId, String todoId, boolean done, boolean inProgress) {
        List<TodoItem> existing = tasks.get(conversationId);
        if (existing == null) return false;
        for (int index = 0; index < existing.size(); index++) {
            TodoItem item = existing.get(index);
            if (!item.id().equals(todoId)) continue;
            existing.set(index, new TodoItem(item.id(), item.conversationId(), item.listName(), item.text(),
                    done, inProgress, item.position(), item.createdAt(), Instant.now()));
            return true;
        }
        return false;
    }

    @Override
    public synchronized boolean delete(String conversationId, String todoId) {
        List<TodoItem> existing = tasks.get(conversationId);
        if (existing == null) return false;
        return existing.removeIf(item -> item.id().equals(todoId));
    }
}
