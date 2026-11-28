package com.cloume.maps.flexibleKanban.config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
@Configuration
public class SwaggerConfig {
    @Bean
    public OpenAPI api(@Value("${Version}") String version) {
        return new OpenAPI().info(new Info().title("MAPS").description("Flexible-kanban API").version(version));
    }
}
