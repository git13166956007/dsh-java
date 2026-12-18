package io.github.git13166956007.aster.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class MasterKeyResolverTest {
    @Test
    void inlineResolverTrimsAndOmitsBlankKeys() {
        MasterKeyResolver resolver = MasterKeyResolver.inline(" current-key ", " ");

        assertThat(resolver.currentKey()).isEqualTo(Optional.of("current-key"));
        assertThat(resolver.previousKey()).isEmpty();
    }

    @Test
    void awsResolverRequiresSecretIdAndRegion() {
        assertThatThrownBy(() -> new AwsSecretsManagerKeyResolver(
                " ", "secret", null, null, "us-east-1", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("current secret id");
        assertThatThrownBy(() -> new AwsSecretsManagerKeyResolver(
                "current", "secret", null, null, " ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("AWS region");
    }

    @Test
    void awsResolverBuildsRegionalEndpoint() throws Exception {
        AwsSecretsManagerKeyResolver resolver = new AwsSecretsManagerKeyResolver(
                "current", "secret", "previous", "old", "us-east-1", null);
        var field = AwsSecretsManagerKeyResolver.class.getDeclaredField("endpoint");
        field.setAccessible(true);

        assertThat((String) field.get(resolver))
                .isEqualTo("https://secretsmanager.us-east-1.amazonaws.com/");
    }
}
