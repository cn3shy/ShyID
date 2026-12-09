package com.shyid.common.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.util.Set;

/**
 * Serves the Vite build from classpath:/static. Unknown paths fall back to
 * index.html for SPA routes, but backend prefixes and files with extensions are
 * never swallowed.
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {

    private static final Set<String> BACKEND_PREFIXES = Set.of(
            "api/", "oauth2/", ".well-known/", "internal/", "connect/",
            "badges/", "healthz", "error"
    );

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        Resource requested = location.createRelative(resourcePath);
                        if (requested.exists() && requested.isReadable()) {
                            return requested;
                        }
                        if (isBackendPath(resourcePath) || resourcePath.contains(".")) {
                            return null;
                        }
                        Resource index = new ClassPathResource("static/index.html");
                        return index.exists() ? index : null;
                    }
                });
    }

    private boolean isBackendPath(String resourcePath) {
        return BACKEND_PREFIXES.stream().anyMatch(resourcePath::startsWith);
    }
}
