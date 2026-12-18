package io.github.git13166956007.aster.config;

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
    public OpenAPI asterOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Aster Studio API")
                        .description("Aster Studio Agent Runtime — REST API")
                        .version("0.1.0")
                        .license(new License().name("MIT")))
                .servers(List.of(
                        new Server().url("http://localhost:18080").description("Local development")));
    }
}
