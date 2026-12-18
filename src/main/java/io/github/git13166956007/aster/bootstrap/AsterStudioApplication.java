package io.github.git13166956007.aster.bootstrap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "io.github.git13166956007.aster")
public class AsterStudioApplication {
    public static void main(String[] args) {
        SpringApplication.run(AsterStudioApplication.class, args);
    }

}
