package io.github.git13166956007.aster.model;

import java.util.List;

public interface ModelProfileStore {
    List<ModelProfileData> list() throws Exception;

    void save(ModelProfileData profile) throws Exception;

    void delete(String id) throws Exception;

    /** Binds subsequent store operations to a tenant. Default store ignores it. */
    default void setTenant(String tenantId) {
    }
}
