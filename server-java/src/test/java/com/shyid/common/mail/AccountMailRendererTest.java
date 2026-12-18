package com.shyid.common.mail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class AccountMailRendererTest {

    private AccountMailRenderer renderer;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setCacheable(false);

        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(resolver);
        renderer = new AccountMailRenderer(templateEngine);
    }

    @Test
    void rendersBrandedVerificationEmailAndEscapesUsername() {
        String html = renderer.renderEmailVerification(
                "<Admin&Ops>", "https://id.example.com/verify-email#token=abc_DEF-123", 30);

        assertThat(html)
                .contains("邮箱验证")
                .contains("验证你的邮箱地址")
                .contains("&lt;Admin&amp;Ops&gt;")
                .contains("https://id.example.com/verify-email#token=abc_DEF-123")
                .contains(">30</span> 分钟内有效")
                .contains("验证邮箱")
                .doesNotContain("<Admin&Ops>");
    }
}
