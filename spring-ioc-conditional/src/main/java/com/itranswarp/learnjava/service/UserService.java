package com.itranswarp.learnjava.service;

import java.time.ZoneId;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import com.itranswarp.learnjava.mail.MailService;

@Component
public class UserService {

    private final ZoneId zoneId;
    private final ObjectProvider<MailService> mailServiceProvider;

    public UserService(ZoneId zoneId, ObjectProvider<MailService> mailServiceProvider) {
        this.zoneId = zoneId;
        this.mailServiceProvider = mailServiceProvider;
    }

    public void register(String email) {
        System.out.println("Register user: " + email);
        System.out.println("Current ZoneId: " + this.zoneId);

        MailService mailService = this.mailServiceProvider.getIfAvailable();
        if (mailService == null) {
            System.out.println("No MailService bean created because smtp environment is not enabled.");
            return;
        }
        mailService.sendMail(email, "Welcome", "Welcome to register at zone " + this.zoneId + ".");
    }
}
