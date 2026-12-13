package com.upwardforge.helpdesk.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.upwardforge.helpdesk.security.ApiKeyInterceptor;

/**
 * Describes the API for Swagger UI (/swagger-ui.html) and the OpenAPI file (/v3/api-docs).
 * The API key scheme is declared here so clients that import the file know which header to send.
 */
@Configuration
public class OpenApiConfig {

    private static final String API_KEY_SCHEME = "apiKey";

    @Bean
    OpenAPI helpdeskOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Upward Forge Helpdesk Ticket API")
                        .version("v1")
                        .description("Create, search, triage, assign, escalate and resolve IT support tickets."))
                .components(new Components().addSecuritySchemes(API_KEY_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(ApiKeyInterceptor.HEADER_NAME)))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME));
    }
}
