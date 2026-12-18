package io.github.git13166956007.aster.web;

import io.github.git13166956007.aster.todo.InMemoryTodoStore;
import io.github.git13166956007.aster.todo.TodoItem;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class TodoControllerTest {
    @Test
    void supportsProgressAndLegacyDoneUpdates() throws Exception {
        TodoController controller = new TodoController(new InMemoryTodoStore());
        TodoItem item = controller.create("conversation", new TodoController.TodoCreateRequest("Inspect", null));
        TodoItem active = controller.update("conversation", item.id(), Map.of("status", "in_progress"));
        assertTrue(active.inProgress());
        assertFalse(active.done());
        TodoItem done = controller.update("conversation", item.id(), Map.of("done", true));
        assertTrue(done.done());
        assertFalse(done.inProgress());
        TodoItem pending = controller.update("conversation", item.id(), Map.of("status", "pending"));
        assertFalse(pending.done());
        assertFalse(pending.inProgress());
        assertThrows(ResponseStatusException.class, () -> controller.update("conversation", item.id(), Map.of("status", "unknown")));
        assertThrows(ResponseStatusException.class, () -> controller.update("another-conversation", item.id(), Map.of("status", "completed")));
    }
}
