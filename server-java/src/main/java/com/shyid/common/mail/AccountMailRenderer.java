package com.shyid.common.mail;

import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Locale;

@Component
public class AccountMailRenderer {

    private static final String VERIFICATION_TEMPLATE = "mail/email-verification";

    private final TemplateEngine templateEngine;

    public AccountMailRenderer(TemplateEngine templateEngine) {
        this.templateEngine = templateEngine;
    }

    public String renderEmailVerification(String username, String verificationUrl,
                                          long expiryMinutes) {
        Context context = new Context(Locale.SIMPLIFIED_CHINESE);
        context.setVariable("username", username);
        context.setVariable("verificationUrl", verificationUrl);
        context.setVariable("expiryMinutes", expiryMinutes);
        return templateEngine.process(VERIFICATION_TEMPLATE, context);
    }
}
