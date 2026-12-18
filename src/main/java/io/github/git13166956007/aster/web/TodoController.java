package io.github.git13166956007.aster.web;

import io.github.git13166956007.aster.todo.TodoItem;
import io.github.git13166956007.aster.todo.TodoStore;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public final class TodoController {
    private final TodoStore todoStore;

    public TodoController(TodoStore todoStore) {
        this.todoStore = todoStore;
    }

    @GetMapping("/conversations/{conversationId}/todos")
    public List<TodoItem> list(@PathVariable String conversationId) throws Exception {
        return todoStore.list(conversationId);
    }

    @PostMapping("/conversations/{conversationId}/todos")
    public TodoItem create(@PathVariable String conversationId, @RequestBody TodoCreateRequest request)
            throws Exception {
        if (request == null || request.text() == null || request.text().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "text must not be blank");
        }
        return todoStore.add(conversationId, request.list(), request.text().trim());
    }

    @PatchMapping("/conversations/{conversationId}/todos/{todoId}")
    public TodoItem update(@PathVariable String conversationId, @PathVariable String todoId,
                           @RequestBody Map<String, Object> request) throws Exception {
        Object status = request == null ? null : request.get("status");
        Object done = request == null ? null : request.get("done");
        boolean updated;
        if (status instanceof String value) {
            updated = switch (value) {
                case "pending" -> todoStore.setInProgress(conversationId, todoId, false);
                case "in_progress" -> todoStore.setInProgress(conversationId, todoId, true);
                case "completed" -> todoStore.setDone(conversationId, todoId, true);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid todo status");
            };
        } else if (done instanceof Boolean value) {
            updated = todoStore.setDone(conversationId, todoId, value);
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status or boolean done is required");
        }
        if (!updated) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown todo: " + todoId);
        }
        return todoStore.list(conversationId).stream()
                .filter(item -> item.id().equals(todoId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown todo: " + todoId));
    }

    @DeleteMapping("/conversations/{conversationId}/todos/{todoId}")
    public void delete(@PathVariable String conversationId, @PathVariable String todoId) throws Exception {
        if (!todoStore.delete(conversationId, todoId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown todo: " + todoId);
        }
    }

    public record TodoCreateRequest(String text, String list) {
    }
}
