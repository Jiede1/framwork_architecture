package com.itranswarp.learnjava;

import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;

@Configuration
@ComponentScan
@PropertySource("app.properties")
public class AppConfig {
    @Value("${app.zone:Z}")
    String zoneId;


    @Bean
    @Profile("!test")
    ZoneId createZoneId() {
        // Non-test profiles use the machine's default time zone.
        return ZoneId.of(zoneId);
    }

    @Bean
    @Profile("test")
    ZoneId createZoneIdForTest() {
        // The test profile uses a stable fixed zone from the tutorial.
        return ZoneId.of("America/New_York");
    }
}
