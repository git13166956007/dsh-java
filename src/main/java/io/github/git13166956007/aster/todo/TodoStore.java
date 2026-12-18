package io.github.git13166956007.aster.todo;

import java.util.List;

public interface TodoStore {
    List<TodoItem> list(String conversationId) throws Exception;

    TodoItem add(String conversationId, String listName, String text) throws Exception;

    boolean setDone(String conversationId, String todoId, boolean done) throws Exception;

    default boolean setInProgress(String conversationId, String todoId, boolean inProgress) throws Exception {
        throw new UnsupportedOperationException("todo progress is not supported by this store");
    }

    boolean delete(String conversationId, String todoId) throws Exception;
}
