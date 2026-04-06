package com.itranswarp.learnjava;

import java.time.ZoneId;
import java.util.Arrays;

import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.itranswarp.learnjava.service.UserService;

public class Application {

    public static void main(String[] args) {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(AppConfig.class)) {
            ZoneId zoneId = context.getBean(ZoneId.class);
            UserService userService = context.getBean(UserService.class);

            System.out.println("Active profiles: " + Arrays.toString(context.getEnvironment().getActiveProfiles()));
            System.out.println("ZoneId bean: " + zoneId);
            userService.register("bob@example.com");
        }
    }
}
