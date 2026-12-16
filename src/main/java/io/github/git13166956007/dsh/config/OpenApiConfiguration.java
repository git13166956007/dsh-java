package io.github.git13166956007.dsh.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {

    @Bean
    public OpenAPI dshOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("dsh-java API")
                        .description("DeepSeek Harness Java Agent Runtime — REST API")
                        .version("0.1.0")
                        .license(new License().name("MIT")))
                .servers(List.of(
                        new Server().url("http://localhost:18080").description("Local development")));
    }
}
