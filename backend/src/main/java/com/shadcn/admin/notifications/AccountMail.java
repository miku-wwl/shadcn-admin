package com.shadcn.admin.notifications;

import com.shadcn.admin.config.AdminProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class AccountMail {
    private static final Logger log = LoggerFactory.getLogger(AccountMail.class);
    private final JavaMailSender sender;
    private final AdminProperties config;
    private final ApplicationEventPublisher events;

    public AccountMail(JavaMailSender sender, AdminProperties config, ApplicationEventPublisher events) {
        this.sender = sender;
        this.config = config;
        this.events = events;
    }

    public void queue(String to, String subject, String text) {
        events.publishEvent(new PendingMail(to, subject, text));
    }

    @Async("mailExecutor")
    @TransactionalEventListener
    public void deliver(PendingMail mail) {
        var message = new SimpleMailMessage();
        message.setFrom(config.mailFrom());
        message.setTo(mail.to());
        message.setSubject(mail.subject());
        message.setText(mail.text());
        try {
            sender.send(message);
        } catch (MailException failure) {
            log.warn("Account email was rejected by SMTP ({})", failure.getClass().getSimpleName());
        }
    }

    public record PendingMail(String to, String subject, String text) {}
}
