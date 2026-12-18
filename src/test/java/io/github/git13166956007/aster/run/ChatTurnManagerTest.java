package io.github.git13166956007.aster.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ChatTurnManagerTest {
    @Test
    void duplicateRequestReturnsOriginalTurnAndDifferentPayloadConflicts() {
        ChatTurnManager manager = new ChatTurnManager(new InMemoryChatTurnStore());

        ChatTurnManager.ClaimResult first = manager.claim("conversation", "request-1", "hash-a", "run-1");
        assertFalse(first.duplicate());
        assertEquals("run-1", first.turn().rootRunId());

        ChatTurnManager.ClaimResult retry = manager.claim("conversation", "request-1", "hash-a", "run-2");
        assertTrue(retry.duplicate());
        assertEquals(first.turn().id(), retry.turn().id());
        assertEquals("run-1", retry.turn().rootRunId());

        assertThrows(ChatTurnManager.RequestConflictException.class,
                () -> manager.claim("conversation", "request-1", "hash-b", "run-3"));
    }

    @Test
    void sameRequestIdInDifferentConversationsDoesNotConflict() {
        ChatTurnManager manager = new ChatTurnManager(new InMemoryChatTurnStore());
        ChatTurnManager.ClaimResult first = manager.claim("conversation-a", "request-1", "hash-a", "run-a");
        ChatTurnManager.ClaimResult second = manager.claim("conversation-b", "request-1", "hash-a", "run-b");
        assertFalse(first.duplicate());
        assertFalse(second.duplicate());
        assertTrue(!first.turn().id().equals(second.turn().id()));
    }
}
