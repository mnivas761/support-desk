package com.supportdesk.config;

import com.supportdesk.user.Role;
import com.supportdesk.user.User;
import com.supportdesk.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seeds two demo accounts on first start so the ticket APIs have a customer to use.
 * Both accounts use the password "password123" (dev only).
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final boolean seedDemoData;

    public DemoDataSeeder(UserRepository userRepository,
                          PasswordEncoder passwordEncoder,
                          @Value("${app.seed-demo-data:false}") boolean seedDemoData) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.seedDemoData = seedDemoData;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!seedDemoData || userRepository.count() > 0) {
            return;
        }
        User customer = userRepository.save(new User(
                "customer@example.com", passwordEncoder.encode("password123"), "Demo Customer", Role.CUSTOMER));
        User agent = userRepository.save(new User(
                "agent@example.com", passwordEncoder.encode("password123"), "Demo Agent", Role.AGENT));

        log.info("Seeded demo users -> customer: id={} email={} | agent: id={} email={}",
                customer.getId(), customer.getEmail(), agent.getId(), agent.getEmail());
    }
}
