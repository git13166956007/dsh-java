package io.github.git13166956007.aster.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.git13166956007.aster.agent.ChatModel;
import io.github.git13166956007.aster.agent.ModelResponse;
import io.github.git13166956007.aster.security.SecurityContext;
import io.github.git13166956007.aster.security.Principal;
import java.util.Set;
import java.util.List;
import org.junit.jupiter.api.Test;

class MemoryManagerTest {
    @Test
    void savesSearchesAndBuildsContextForOneSubject() throws Exception {
        MemoryManager manager = new MemoryManager(new InMemoryMemoryStore());
        manager.save("conversation", "c-1", "preference", "User prefers concise answers", null, 0.9);
        manager.save("conversation", "c-2", "fact", "Different conversation", null, 0.5);

        assertEquals(1, manager.search("conversation", "c-1", "concise", 10).size());
        assertTrue(manager.context("conversation", "c-1", "concise", 5).contains("User prefers concise answers"));
        assertEquals(1, manager.list("conversation", "c-2", 10).size());
    }

    @Test
    void extractsDurableMemoriesAndDeduplicatesSensitiveCandidates() throws Exception {
        MemoryManager manager = new MemoryManager(new InMemoryMemoryStore());
        ChatModel extractor = (messages, tools) -> new ModelResponse(
                "{\"memories\":["
                        + "{\"type\":\"preference\",\"content\":\"User prefers concise answers\",\"importance\":0.9},"
                        + "{\"type\":\"secret\",\"content\":\"sk-test-value\",\"importance\":1},"
                        + "{\"type\":\"fact\",\"content\":\"User prefers concise answers\",\"importance\":0.5}]}" ,
                List.of(), "stop");

        assertEquals(1, manager.extractAndSave(extractor, null, null, "conversation", "c-1",
                "Please remember that I prefer concise answers.", "Understood.", 3).size());
        assertEquals(1, manager.list("conversation", "c-1", 10).size());
    }

    @Test
    void updatesAnExistingMemoryWithoutChangingItsScope() throws Exception {
        MemoryManager manager = new MemoryManager(new InMemoryMemoryStore());
        MemoryRecord original = manager.save("conversation", "c-1", "fact", "old value", null, 0.4);

        MemoryRecord updated = manager.update(original.id(), "preference", "new value", null, 0.9);

        assertEquals("preference", updated.memoryType());
        assertEquals("new value", updated.content());
        assertEquals(0.9, updated.importance());
        assertEquals(1, manager.search("conversation", "c-1", "new value", 10).size());
    }

    @Test
    void memoriesAreIsolatedBetweenTenants() throws Exception {
        MemoryManager manager = new MemoryManager(new InMemoryMemoryStore());
        try {
            SecurityContext.set(new Principal("user-a", "tenant-a", Set.of("user")));
            manager.save("conversation", "c-1", "fact", "tenant-a secret", null, 0.8);
        } finally {
            SecurityContext.clear();
        }
        try {
            SecurityContext.set(new Principal("user-b", "tenant-b", Set.of("user")));
            assertEquals(0, manager.list("conversation", "c-1", 10).size());
            assertEquals(0, manager.search("conversation", "c-1", "secret", 10).size());

            SecurityContext.set(new Principal("user-a", "tenant-a", Set.of("user")));
            assertEquals(1, manager.list("conversation", "c-1", 10).size());
        } finally {
            SecurityContext.clear();
        }
    }
}
