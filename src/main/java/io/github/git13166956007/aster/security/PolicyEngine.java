package io.github.git13166956007.aster.security;

@FunctionalInterface
public interface PolicyEngine {
    PolicyDecision evaluate(PolicyRequest request);
}
