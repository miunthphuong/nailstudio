package vn.nailsystem;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class SalonClockConfiguration {
    @Bean
    Clock salonClock(@Value("${app.time-zone:America/Los_Angeles}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
