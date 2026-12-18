package io.github.git13166956007.aster.security;

import java.util.Locale;

/** Controls when a tool call pauses the current run for user approval. */
public enum ApprovalMode {
    REQUEST_APPROVAL,
    RISKY_ONLY,
    FULL_ACCESS;

    public static ApprovalMode parse(String value) {
        if (value == null || value.isBlank()) return REQUEST_APPROVAL;
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "RISKY", "RISKY_ONLY", "HELP_ME_APPROVE" -> RISKY_ONLY;
            case "FULL", "FULL_ACCESS", "UNRESTRICTED" -> FULL_ACCESS;
            case "REQUEST", "REQUEST_APPROVAL", "ASK" -> REQUEST_APPROVAL;
            default -> throw new IllegalArgumentException("permissionMode must be REQUEST_APPROVAL, RISKY_ONLY, or FULL_ACCESS");
        };
    }
}
