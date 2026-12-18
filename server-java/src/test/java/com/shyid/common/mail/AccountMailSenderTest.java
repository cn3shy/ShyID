package com.shyid.common.mail;

import com.shyid.common.config.ShyIdProperties;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountMailSenderTest {

    @Test
    void verificationEmailUsesConfiguredDisplayNameAndHtmlAlternative() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(ignored -> new MimeMessage(session));
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mailSender);
        AccountMailRenderer renderer = mock(AccountMailRenderer.class);
        String verificationUrl = "https://id.example.com/verify-email#token=abc_DEF-123";
        when(renderer.renderEmailVerification("alice", verificationUrl, 30))
                .thenReturn("<!doctype html><html><body>品牌验证邮件</body></html>");

        AccountMailSender sender = new AccountMailSender(
                provider, properties("ShyID 安全中心"), renderer);
        sender.sendEmailVerification(
                "alice@example.com", "alice", verificationUrl, 30);

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();

        InternetAddress from = (InternetAddress) message.getFrom()[0];
        assertThat(from.getAddress()).isEqualTo("cn3shy@qq.com");
        assertThat(from.getPersonal()).isEqualTo("ShyID 安全中心");
        assertThat(message.getHeader("From")[0]).contains("=?UTF-8?");
        assertThat(message.getRecipients(Message.RecipientType.TO)[0].toString())
                .isEqualTo("alice@example.com");
        assertThat(message.getSubject()).isEqualTo("验证你的 ShyID 邮箱");
        assertThat(message.getContentType()).startsWith("multipart/alternative");

        Multipart content = (Multipart) message.getContent();
        assertThat(content.getCount()).isEqualTo(2);
        assertThat(content.getBodyPart(0).isMimeType("text/plain")).isTrue();
        assertThat(content.getBodyPart(0).getContent().toString())
                .contains("@alice")
                .contains(verificationUrl)
                .contains("30 分钟");
        assertThat(content.getBodyPart(1).isMimeType("text/html")).isTrue();
        assertThat(content.getBodyPart(1).getContent().toString())
                .contains("品牌验证邮件");
        assertThat(rawMessage(message))
                .contains("From: =?UTF-8?B?U2h5SUQg5a6J5YWo5Lit5b+D?= "
                        + "<cn3shy@qq.com>");
    }

    @Test
    void plainSecurityNoticeAlsoUsesConfiguredDisplayName() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(ignored -> new MimeMessage(session));
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mailSender);

        AccountMailSender sender = new AccountMailSender(
                provider, properties("ShyID 安全中心"), mock(AccountMailRenderer.class));
        sender.sendRequired(
                "alice@example.com", "重置你的 ShyID 密码", "请在 15 分钟内完成重置。");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();

        assertThat(((InternetAddress) message.getFrom()[0]).getPersonal())
                .isEqualTo("ShyID 安全中心");
        assertThat(message.getContentType()).startsWith("text/plain");
        assertThat(message.getContent().toString())
                .isEqualTo("请在 15 分钟内完成重置。");
        assertThat(rawMessage(message))
                .contains("From: =?UTF-8?B?U2h5SUQg5a6J5YWo5Lit5b+D?= "
                        + "<cn3shy@qq.com>");
    }

    @Test
    void normalizesFormattedFromAddressAndKeepsConfiguredDisplayName() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        Session session = Session.getInstance(new Properties());
        when(mailSender.createMimeMessage()).thenAnswer(ignored -> new MimeMessage(session));
        @SuppressWarnings("unchecked")
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mailSender);

        AccountMailSender sender = new AccountMailSender(
                provider,
                properties("Shuai Sun <cn3shy@qq.com>", "ShyID 安全中心"),
                mock(AccountMailRenderer.class));
        sender.sendRequired(
                "alice@example.com", "安全通知", "这是一封安全通知。");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage message = captor.getValue();
        InternetAddress from = (InternetAddress) message.getFrom()[0];

        assertThat(from.getAddress()).isEqualTo("cn3shy@qq.com");
        assertThat(from.getPersonal()).isEqualTo("ShyID 安全中心");
        assertThat(rawMessage(message))
                .contains("From: =?UTF-8?B?U2h5SUQg5a6J5YWo5Lit5b+D?= "
                        + "<cn3shy@qq.com>")
                .doesNotContain("Shuai Sun<cn3shy@qq.com>");
    }

    private static ShyIdProperties properties(String fromName) {
        return properties("cn3shy@qq.com", fromName);
    }

    private static ShyIdProperties properties(String fromAddress, String fromName) {
        return new ShyIdProperties(
                null, null, null, null, null, false, null,
                null, null, null, null, null, null, null, null, null, null,
                0L, 0L, 0L, 0L, 0,
                new ShyIdProperties.Email(
                        true, fromAddress, fromName, false),
                null);
    }

    private static String rawMessage(MimeMessage message) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        message.writeTo(output);
        return output.toString(StandardCharsets.UTF_8);
    }
}
