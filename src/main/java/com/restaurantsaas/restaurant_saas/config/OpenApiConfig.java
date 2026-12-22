package com.restaurantsaas.restaurant_saas.config;

import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenApiCustomizer tenantHeaderCustomizer() {
        return openApi -> openApi.getPaths().forEach((path, pathItem) -> {
    if (path.startsWith("/api/auth")) {
        return;
    }
    pathItem.readOperations().forEach(operation -> {
        Parameter tenant = new HeaderParameter()
                .name("X-Tenant-ID")
                .required(true)
                .description("Tenant id, for example 1")
                .schema(new StringSchema());
        tenant.setExample("1");
        operation.addParametersItem(tenant);
    });
});
    }
}