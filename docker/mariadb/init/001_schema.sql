CREATE DATABASE IF NOT EXISTS aster CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE aster;

CREATE TABLE IF NOT EXISTS aster_workspace_profile (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(128) NOT NULL UNIQUE,
    directory VARCHAR(1000) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    write_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    max_read_bytes BIGINT NOT NULL DEFAULT 1000000,
    max_write_bytes BIGINT NOT NULL DEFAULT 1000000,
    max_process_timeout_seconds INT NOT NULL DEFAULT 120,
    max_process_output_bytes BIGINT NOT NULL DEFAULT 1000000,
    allowed_commands TEXT NULL,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_workspace_active (active, enabled),
    INDEX idx_aster_workspace_tenant (tenant_id, active, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_conversation (
    id CHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    title VARCHAR(255) NOT NULL,
    summary_text LONGTEXT NULL,
    summary_message_count INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
    ,INDEX idx_aster_conversation_tenant (tenant_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_session_event (
    id CHAR(36) NOT NULL PRIMARY KEY,
    session_id CHAR(36) NOT NULL,
    sequence_no BIGINT NOT NULL,
    occurred_at TIMESTAMP(3) NOT NULL,
    event_type VARCHAR(128) NOT NULL,
    payload_json LONGTEXT NOT NULL,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    UNIQUE KEY uq_aster_session_event_sequence (session_id, tenant_id, sequence_no),
    INDEX idx_aster_session_event_session (session_id, tenant_id, sequence_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_session_event_head (
    session_id CHAR(36) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    sequence_no BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (session_id, tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_tool_definition (
    name VARCHAR(128) NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    source_id VARCHAR(255) NULL,
    description TEXT NOT NULL,
    input_schema_json LONGTEXT NOT NULL,
    result_text LONGTEXT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    approval_required BOOLEAN NOT NULL DEFAULT FALSE,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    version BIGINT NOT NULL DEFAULT 1,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (name, tenant_id),
    INDEX idx_aster_tool_source (source_type, source_id),
    INDEX idx_aster_tool_tenant (tenant_id, source_type, name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_mcp_server (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(128) NOT NULL UNIQUE,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    transport VARCHAR(16) NOT NULL,
    endpoint VARCHAR(1000) NULL,
    command VARCHAR(1000) NULL,
    arguments_json TEXT NULL,
    headers_json LONGTEXT NULL,
    environment_json LONGTEXT NULL,
    query_params_json LONGTEXT NULL,
    credential_ref VARCHAR(255) NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    approval_required BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3)
    ,INDEX idx_aster_mcp_tenant (tenant_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_memory (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    namespace VARCHAR(128) NOT NULL,
    subject_key VARCHAR(255) NOT NULL,
    memory_type VARCHAR(32) NOT NULL,
    content LONGTEXT NOT NULL,
    metadata_json TEXT NULL,
    importance DECIMAL(5, 4) NOT NULL DEFAULT 0.5000,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_memory_subject (namespace, subject_key, updated_at),
    INDEX idx_aster_memory_tenant (tenant_id, namespace, subject_key),
    FULLTEXT INDEX ft_aster_memory_content (content)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_skill_state (
    skill_id VARCHAR(255) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    enabled BOOLEAN NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (skill_id, tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_run (
    id CHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    parent_run_id CHAR(36) NULL,
    kind VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    conversation_id CHAR(36) NULL,
    plan_id VARCHAR(64) NULL,
    step_id VARCHAR(64) NULL,
    agent_id VARCHAR(64) NULL,
    model_id VARCHAR(64) NULL,
    started_at TIMESTAMP(3) NOT NULL,
    completed_at TIMESTAMP(3) NULL,
    error_text LONGTEXT NULL,
    output_text LONGTEXT NULL,
    INDEX idx_aster_run_parent (parent_run_id),
    INDEX idx_aster_run_plan (plan_id),
    INDEX idx_aster_run_conversation (conversation_id),
    INDEX idx_aster_run_started (started_at),
    INDEX idx_aster_run_tenant (tenant_id, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_agent_continuation (
    run_id CHAR(36) NOT NULL PRIMARY KEY,
    payload LONGTEXT NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_aster_agent_continuation_run FOREIGN KEY (run_id) REFERENCES aster_run(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_model_profile (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    provider VARCHAR(64) NOT NULL,
    base_url VARCHAR(1000) NOT NULL,
    model_name VARCHAR(255) NOT NULL,
    api_key LONGTEXT NULL,
    proxy_host VARCHAR(255) NULL,
    proxy_port INT NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    fallback_model_id VARCHAR(64) NULL,
    supports_tools BOOLEAN NOT NULL DEFAULT TRUE,
    supports_streaming BOOLEAN NOT NULL DEFAULT TRUE,
    supports_vision BOOLEAN NOT NULL DEFAULT FALSE,
    context_window INT NOT NULL DEFAULT 0,
    temperature DOUBLE NULL,
    top_p DOUBLE NULL,
    max_tokens INT NULL,
    frequency_penalty DOUBLE NULL,
    presence_penalty DOUBLE NULL,
    timeout_seconds INT NOT NULL DEFAULT 120,
    request_options_json LONGTEXT NULL,
    failover_policy VARCHAR(32) NOT NULL DEFAULT 'any_failure',
    input_price_per_million_tokens DOUBLE NULL,
    output_price_per_million_tokens DOUBLE NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_model_active (active, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_model_health (
    model_id VARCHAR(64) NOT NULL PRIMARY KEY,
    status VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
    success_count BIGINT NOT NULL DEFAULT 0,
    failure_count BIGINT NOT NULL DEFAULT 0,
    last_latency_ms BIGINT NULL,
    last_checked_at TIMESTAMP(3) NULL,
    last_success_at TIMESTAMP(3) NULL,
    last_error TEXT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_model_usage (
    model_id VARCHAR(64) NOT NULL PRIMARY KEY,
    request_count BIGINT NOT NULL DEFAULT 0,
    prompt_tokens BIGINT NOT NULL DEFAULT 0,
    completion_tokens BIGINT NOT NULL DEFAULT 0,
    total_tokens BIGINT NOT NULL DEFAULT 0,
    estimated_cost_usd DOUBLE NOT NULL DEFAULT 0,
    last_used_at TIMESTAMP(3) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_mcp_health (
    server_id VARCHAR(64) NOT NULL PRIMARY KEY,
    status VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
    success_count BIGINT NOT NULL DEFAULT 0,
    failure_count BIGINT NOT NULL DEFAULT 0,
    last_latency_ms BIGINT NULL,
    last_checked_at TIMESTAMP(3) NULL,
    last_connected_at TIMESTAMP(3) NULL,
    last_disconnected_at TIMESTAMP(3) NULL,
    last_error TEXT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_mcp_resource_subscription (
    server_id VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
    uri TEXT NOT NULL,
    uri_hash BINARY(32) NOT NULL,
    subscribed_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (server_id, uri_hash),
    CONSTRAINT fk_aster_mcp_subscription_server FOREIGN KEY (server_id)
        REFERENCES aster_mcp_server(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_agent_profile (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    name VARCHAR(128) NOT NULL,
    mode VARCHAR(32) NOT NULL,
    model_id VARCHAR(64) NULL,
    system_prompt TEXT NULL,
    max_turns INT NOT NULL DEFAULT 8,
    max_tool_calls INT NOT NULL DEFAULT 64,
    timeout_seconds INT NOT NULL DEFAULT 300,
    max_depth INT NOT NULL DEFAULT 4,
    allowed_tools_json TEXT NULL,
    skill_ids_json TEXT NULL,
    permissions_json TEXT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_agent_active (active, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_event_journal (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_name VARCHAR(255) NOT NULL,
    payload_json LONGTEXT NOT NULL,
    value_json LONGTEXT NULL,
    accepted BOOLEAN NOT NULL,
    reason TEXT NULL,
    error TEXT NULL,
    occurred_at TIMESTAMP(3) NOT NULL,
    INDEX idx_aster_event_journal_time (occurred_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_sub_agent_profile (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    name VARCHAR(128) NOT NULL,
    mode VARCHAR(32) NOT NULL,
    model_id VARCHAR(64) NULL,
    system_prompt TEXT NULL,
    max_turns INT NOT NULL DEFAULT 8,
    allowed_tools TEXT NULL,
    skill_ids TEXT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    max_tool_calls INT NOT NULL DEFAULT 64,
    timeout_seconds INT NOT NULL DEFAULT 300,
    max_depth INT NOT NULL DEFAULT 4,
    priority INT NOT NULL DEFAULT 50,
    cost_weight DOUBLE NOT NULL DEFAULT 1.0,
    max_concurrent_runs INT NOT NULL DEFAULT 4,
    capability_tags TEXT NULL,
    permissions_json TEXT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_sub_agent_enabled (enabled),
    INDEX idx_aster_sub_agent_tenant (tenant_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_sub_agent_session (
    id CHAR(36) NOT NULL PRIMARY KEY,
    profile_id VARCHAR(64) NOT NULL,
    conversation_id CHAR(36) NOT NULL UNIQUE,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    INDEX idx_aster_sub_agent_session_profile (profile_id),
    INDEX idx_aster_sub_agent_session_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_plan (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    title VARCHAR(255) NOT NULL,
    goal TEXT NOT NULL,
    agent_id VARCHAR(64) NULL,
    model_id VARCHAR(64) NULL,
    approval_required BOOLEAN NOT NULL DEFAULT TRUE,
    max_concurrency INT NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    INDEX idx_aster_plan_status (status),
    INDEX idx_aster_plan_updated (updated_at),
    INDEX idx_aster_plan_tenant (tenant_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_plan_step (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    plan_id VARCHAR(64) NOT NULL,
    step_no INT NOT NULL,
    sub_agent_id VARCHAR(64) NULL,
    depends_on VARCHAR(255) NULL,
    title VARCHAR(255) NOT NULL,
    instruction TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    result_text LONGTEXT NULL,
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_aster_plan_step_plan FOREIGN KEY (plan_id) REFERENCES aster_plan (id) ON DELETE CASCADE,
    UNIQUE KEY uq_aster_plan_step_no (plan_id, step_no),
    INDEX idx_aster_plan_step_status (plan_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_api_key (
    key_hash CHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(128) NOT NULL,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    roles_json TEXT NOT NULL DEFAULT '[]',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    INDEX idx_aster_api_key_tenant (tenant_id, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_audit_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    user_id VARCHAR(128) NOT NULL,
    action VARCHAR(128) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(255) NULL,
    outcome VARCHAR(32) NOT NULL,
    detail TEXT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_aster_audit_tenant_time (tenant_id, created_at DESC),
    INDEX idx_aster_audit_user (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_run_display_item (
    tenant_id VARCHAR(128) NOT NULL,
    run_id CHAR(36) NOT NULL,
    first_seq BIGINT NOT NULL,
    event_seq BIGINT NOT NULL,
    event_key VARCHAR(191) NULL,
    event_type VARCHAR(128) NOT NULL,
    payload LONGTEXT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    end_at TIMESTAMP(3) NULL,
    content_in_blocks BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (tenant_id, run_id, event_seq)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_run_content_block (
    tenant_id VARCHAR(128) NOT NULL,
    run_id CHAR(36) NOT NULL,
    item_seq BIGINT NOT NULL,
    block_index INT NOT NULL,
    content TEXT NOT NULL,
    PRIMARY KEY (tenant_id, run_id, item_seq, block_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS aster_chat_turn (
    id CHAR(36) NOT NULL PRIMARY KEY,
    tenant_id VARCHAR(128) NOT NULL DEFAULT 'default',
    conversation_id CHAR(36) NOT NULL,
    request_id VARCHAR(128) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    root_run_id CHAR(36) NULL,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    UNIQUE KEY uq_aster_chat_turn_request (tenant_id, conversation_id, request_id),
    INDEX idx_aster_chat_turn_run (tenant_id, root_run_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
