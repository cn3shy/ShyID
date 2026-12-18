package com.shyid.common.mail;

import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.error.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class AccountMailSender {

    private static final Logger log = LoggerFactory.getLogger(AccountMailSender.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ShyIdProperties properties;

    public AccountMailSender(ObjectProvider<JavaMailSender> mailSenderProvider,
                             ShyIdProperties properties) {
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.email().enabled() && mailSenderProvider.getIfAvailable() != null;
    }

    public void sendRequired(String recipient, String subject, String body) {
        send(recipient, subject, body, true);
    }

    public void sendSecurityNotice(String recipient, String subject, String body) {
        if (recipient == null || recipient.isBlank()) {
            return;
        }
        try {
            send(recipient, subject, body, false);
        } catch (RuntimeException exception) {
            log.warn("Security notice delivery failed for action: {}", subject, exception);
        }
    }

    private void send(String recipient, String subject, String body, boolean required) {
        if (properties.email().devLogEnabled()) {
            log.info("Development email to {} subject={} body={}", recipient, subject, body);
            return;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (!properties.email().enabled() || mailSender == null) {
            if (required) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "email_not_configured",
                        "邮件服务尚未配置，请联系管理员。");
            }
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.email().from());
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
    }
}
