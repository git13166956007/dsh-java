package io.github.git13166956007.aster.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.git13166956007.aster.todo.InMemoryTodoStore;
import io.github.git13166956007.aster.todo.TodoItem;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class TodoToolProviderTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void todoToolsAreScopedToTheActiveConversationAndTrackCompletion() throws Exception {
        InMemoryTodoStore store = new InMemoryTodoStore();
        ToolRegistry registry = new ToolRegistry();
        new TodoToolProvider(MAPPER, store).register(registry);

        ToolExecutionContext.set(new ToolExecutionContext.Context("run-1", "conversation-a", "agent", "chat"));
        try {
            String first = registry.executeApproved("todo_add",
                    MAPPER.readTree("{\"text\":\"Inspect JFR output\",\"list\":\"jfr\"}"), null);
            assertTrue(first.contains("Inspect JFR output"));
            registry.executeApproved("todo_add", MAPPER.readTree("{\"text\":\"Write report\"}"), null);
            assertTrue(registry.executeApproved("todo_list", MAPPER.createObjectNode(), null)
                    .contains("Inspect JFR output"));

            List<TodoItem> tasks = store.list("conversation-a");
            TodoItem firstTask = tasks.stream().filter(item -> item.text().equals("Inspect JFR output"))
                    .findFirst().orElseThrow();
            assertTrue(registry.executeApproved("todo_start",
                    MAPPER.readTree("{\"id\":\"" + firstTask.id() + "\"}"), null).contains("In progress:"));
            assertTrue(store.list("conversation-a").stream()
                    .anyMatch(item -> item.id().equals(firstTask.id()) && item.inProgress() && !item.done()));
            assertTrue(registry.executeApproved("todo_list", MAPPER.createObjectNode(), null)
                    .contains("[~] #"));
            assertTrue(registry.executeApproved("todo_done",
                    MAPPER.readTree("{\"id\":\"" + firstTask.id() + "\"}"), null).contains("Done:"));
            assertTrue(store.list("conversation-a").stream()
                    .anyMatch(item -> item.id().equals(firstTask.id()) && item.done() && !item.inProgress()));
            assertTrue(registry.executeApproved("todo_start", MAPPER.readTree("{\"id\":\"missing\"}"), null)
                    .contains("Task not found"));
        } finally {
            ToolExecutionContext.clear();
        }

        ToolExecutionContext.set(new ToolExecutionContext.Context("run-2", "conversation-b", "agent", "chat"));
        try {
            registry.executeApproved("todo_add", MAPPER.readTree("{\"text\":\"Other task\"}"), null);
            assertTrue(registry.executeApproved("todo_start", MAPPER.readTree("{\"id\":\"" + firstId(store) + "\"}"), null)
                    .contains("Task not found"));
            assertTrue(store.list("conversation-a").stream().noneMatch(item -> item.text().equals("Other task")));
            assertTrue(store.list("conversation-b").stream().anyMatch(item -> item.text().equals("Other task")));
        } finally {
            ToolExecutionContext.clear();
        }
    }

    private static String firstId(InMemoryTodoStore store) {
        return store.list("conversation-a").get(0).id();
    }
}
