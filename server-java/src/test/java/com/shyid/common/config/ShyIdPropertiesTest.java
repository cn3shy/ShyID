package com.shyid.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShyIdPropertiesTest {

    @Test
    void bindsConfiguredSenderNameFromEmailProperties() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "shyid.email.enabled", "true",
                "shyid.email.from", "no-reply@example.com",
                "shyid.email.from-name", "  ShyID 安全中心  "
        ));

        ShyIdProperties properties = new Binder(source)
                .bind("shyid", Bindable.of(ShyIdProperties.class))
                .get();

        assertThat(properties.email().from()).isEqualTo("no-reply@example.com");
        assertThat(properties.email().fromName()).isEqualTo("ShyID 安全中心");
    }
}
