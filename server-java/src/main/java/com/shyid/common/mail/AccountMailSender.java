package com.shyid.common.mail;

import com.shyid.common.config.ShyIdProperties;
import com.shyid.common.error.ApiException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class AccountMailSender {

    private static final Logger log = LoggerFactory.getLogger(AccountMailSender.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final ShyIdProperties properties;
    private final AccountMailRenderer renderer;

    public AccountMailSender(ObjectProvider<JavaMailSender> mailSenderProvider,
                             ShyIdProperties properties,
                             AccountMailRenderer renderer) {
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
        this.renderer = renderer;
    }

    public boolean isConfigured() {
        return properties.email().enabled() && mailSenderProvider.getIfAvailable() != null;
    }

    public void sendRequired(String recipient, String subject, String body) {
        send(recipient, subject, body, null, true);
    }

    public void sendEmailVerification(String recipient, String username,
                                      String verificationUrl, long expiryMinutes) {
        String plainBody = """
                你好：

                你正在为 ShyID 账号 @%s 验证邮箱。

                请在 %d 分钟内打开以下链接：
                %s

                如果不是你本人操作，请忽略这封邮件。
                """.formatted(username, expiryMinutes, verificationUrl);
        String htmlBody = renderer.renderEmailVerification(
                username, verificationUrl, expiryMinutes);
        send(recipient, "验证你的 ShyID 邮箱", plainBody, htmlBody, true);
    }

    public void sendSecurityNotice(String recipient, String subject, String body) {
        if (recipient == null || recipient.isBlank()) {
            return;
        }
        try {
            send(recipient, subject, body, null, false);
        } catch (RuntimeException exception) {
            log.warn("Security notice delivery failed for action: {}", subject, exception);
        }
    }

    private void send(String recipient, String subject, String plainBody, String htmlBody,
                      boolean required) {
        if (properties.email().devLogEnabled()) {
            log.info("Development email to {} subject={} body={}", recipient, subject,
                    plainBody);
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
        mailSender.send(createMessage(mailSender, recipient, subject, plainBody, htmlBody));
    }

    private MimeMessage createMessage(JavaMailSender mailSender, String recipient,
                                      String subject, String plainBody, String htmlBody) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            boolean multipart = htmlBody != null && !htmlBody.isBlank();
            MimeMessageHelper helper = new MimeMessageHelper(message, false,
                    StandardCharsets.UTF_8.name());
            SenderIdentity sender = resolveSender();
            applySender(message, helper, sender);
            helper.setTo(recipient.trim());
            helper.setSubject(subject);
            helper.setSentDate(new Date());
            if (multipart) {
                MimeMultipart alternative = new MimeMultipart("alternative");
                MimeBodyPart plainPart = new MimeBodyPart();
                plainPart.setText(plainBody, StandardCharsets.UTF_8.name());
                MimeBodyPart htmlPart = new MimeBodyPart();
                htmlPart.setText(htmlBody, StandardCharsets.UTF_8.name(), "html");
                alternative.addBodyPart(plainPart);
                alternative.addBodyPart(htmlPart);
                message.setContent(alternative);
                message.saveChanges();
            } else {
                helper.setText(plainBody, false);
            }
            message.saveChanges();
            return message;
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new MailPreparationException("Failed to prepare ShyID email", exception);
        }
    }

    private void applySender(MimeMessage message, MimeMessageHelper helper,
                             SenderIdentity sender) throws MessagingException,
            UnsupportedEncodingException {
        if (sender.displayName().isEmpty()) {
            helper.setFrom(sender.address());
            return;
        }
        if (sender.displayName().codePoints().anyMatch(codePoint -> codePoint > 0x7f)) {
            String encodedName = MimeUtility.encodeText(
                    sender.displayName(), StandardCharsets.UTF_8.name(), "B");
            message.setHeader("From", encodedName + " <" + sender.address() + ">");
            return;
        }
        helper.setFrom(sender.address(), sender.displayName());
    }

    private SenderIdentity resolveSender() {
        String configuredFrom = properties.email().from().trim();
        String configuredName = properties.email().fromName().trim();
        try {
            InternetAddress[] parsed = InternetAddress.parse(configuredFrom, true);
            if (parsed.length != 1 || parsed[0].getAddress() == null
                    || parsed[0].getAddress().isBlank()) {
                throw new MailPreparationException(
                        "SHYID_EMAIL_FROM must contain exactly one email address");
            }
            String embeddedName = parsed[0].getPersonal();
            if (embeddedName != null && !embeddedName.isBlank()
                    && (configuredName.isEmpty() || "ShyID".equals(configuredName))) {
                configuredName = embeddedName.trim();
            }
            return new SenderIdentity(
                    parsed[0].getAddress().trim(),
                    configuredName);
        } catch (AddressException exception) {
            throw new MailPreparationException("Invalid SHYID_EMAIL_FROM address", exception);
        }
    }

    private record SenderIdentity(String address, String displayName) {
    }
}
