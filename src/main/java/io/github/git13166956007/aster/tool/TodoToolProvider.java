package io.github.git13166956007.aster.tool;

import io.github.git13166956007.aster.todo.TodoItem;
import io.github.git13166956007.aster.todo.TodoStore;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

public final class TodoToolProvider {
    private final ObjectMapper mapper;
    private final TodoStore store;

    public TodoToolProvider(ObjectMapper mapper, TodoStore store) {
        this.mapper = Objects.requireNonNull(mapper, "objectMapper");
        this.store = Objects.requireNonNull(store, "todoStore");
    }

    public void register(ToolRegistry registry) {
        ObjectNode addSchema = mapper.createObjectNode();
        addSchema.put("type", "object");
        ObjectNode addProperties = addSchema.putObject("properties");
        ObjectNode textProp = addProperties.putObject("text");
        textProp.put("type", "string");
        textProp.put("description", "Task description.");
        ObjectNode listProp = addProperties.putObject("list");
        listProp.put("type", "string");
        listProp.put("description", "Optional list name (default: main).");
        addSchema.putArray("required").add("text");

        registry.register(new ToolDefinition("todo_add",
                "Add a task to the current conversation's todo list. "
                        + "Use this to break a multi-step task into visible, trackable items. "
                        + "Mark an item in progress with todo_start before working on it, and use todo_done when finished.",
                addSchema), args -> {
            String text = args.path("text").asText("").trim();
            if (text.isBlank()) return "error: todo text must not be blank";
            String list = args.path("list").asText("main");
            TodoItem item = store.add(ToolExecutionContext.scopeId(), list, text);
            return "Added todo #" + item.position() + " [" + item.id() + "]: " + item.text();
        });

        ObjectNode listSchema = mapper.createObjectNode();
        listSchema.put("type", "object");
        ObjectNode listNameProp = listSchema.putObject("properties").putObject("list");
        listNameProp.put("type", "string");
        listNameProp.put("description", "Optional list name. Omit to show all lists.");
        listSchema.putArray("required");
        registry.register(new ToolDefinition("todo_list",
                "List tasks in the current conversation's todo list, grouped by list name. "
                        + "Returns each task with its ID and completion status.",
                listSchema), args -> {
            String requestedList = args.path("list").asText("").trim();
            List<TodoItem> items = store.list(ToolExecutionContext.scopeId()).stream()
                    .filter(item -> requestedList.isBlank() || requestedList.equals(item.listName()))
                    .sorted(Comparator.comparing(TodoItem::listName).thenComparingInt(TodoItem::position))
                    .toList();
            if (items.isEmpty()) return "Todo list is empty.";
            StringBuilder result = new StringBuilder();
            String currentList = null;
            for (TodoItem item : items) {
                if (!item.listName().equals(currentList)) {
                    currentList = item.listName();
                    result.append("Todo: ").append(currentList).append("\n");
                }
                result.append("  ").append(item.done() ? "[x]" : item.inProgress() ? "[~]" : "[ ]")
                        .append(" #").append(item.position()).append(" ").append(item.text())
                        .append(" (").append(item.id()).append(")\n");
            }
            return result.toString().stripTrailing();
        });

        ObjectNode startSchema = mapper.createObjectNode();
        startSchema.put("type", "object");
        ObjectNode startId = startSchema.putObject("properties").putObject("id");
        startId.put("type", "string");
        startId.put("description", "Task ID to mark in progress.");
        startSchema.putArray("required").add("id");
        registry.register(new ToolDefinition("todo_start", "Mark a todo task as in progress by its ID.", startSchema), args -> {
            String id = args.path("id").asText("").trim();
            if (id.isBlank()) return "error: todo id is required";
            TodoItem item = store.list(ToolExecutionContext.scopeId()).stream()
                    .filter(candidate -> candidate.id().equals(id)).findFirst().orElse(null);
            if (item == null || !store.setInProgress(ToolExecutionContext.scopeId(), id, true)) return "Task not found: " + id;
            return "In progress: " + item.text();
        });

        ObjectNode doneSchema = mapper.createObjectNode();
        doneSchema.put("type", "object");
        ObjectNode idProp = doneSchema.putObject("properties").putObject("id");
        idProp.put("type", "string");
        idProp.put("description", "Task ID to mark done.");
        doneSchema.putArray("required").add("id");
        registry.register(new ToolDefinition("todo_done",
                "Mark a todo task as completed by its ID.", doneSchema), args -> {
            String id = args.path("id").asText("").trim();
            if (id.isBlank()) return "error: todo id is required";
            TodoItem item = store.list(ToolExecutionContext.scopeId()).stream()
                    .filter(candidate -> candidate.id().equals(id))
                    .findFirst().orElse(null);
            if (item == null) return "Task not found: " + id;
            if (!store.setDone(ToolExecutionContext.scopeId(), id, true)) return "Task not found: " + id;
            return "Done: " + item.text();
        });
    }
}
