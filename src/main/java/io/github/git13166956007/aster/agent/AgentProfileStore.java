package io.github.git13166956007.aster.agent;

import java.util.List;

public interface AgentProfileStore {
    List<AgentProfileData> list() throws Exception;

    void save(AgentProfileData profile) throws Exception;

    void delete(String id) throws Exception;
}
