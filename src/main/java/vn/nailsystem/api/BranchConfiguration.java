package vn.nailsystem.api;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BranchConfiguration {
    @Bean
    BranchContext branchContext() {
        return new BranchContext();
    }
}
