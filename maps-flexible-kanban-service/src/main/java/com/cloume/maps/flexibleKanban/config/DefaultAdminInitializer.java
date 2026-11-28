package com.cloume.maps.flexibleKanban.config;

import com.cloume.maps.flexibleKanban.dao.UserRepository;
import com.cloume.maps.flexibleKanban.model.UserInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.security.SecureRandom;

@Component
public class DefaultAdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultAdminInitializer.class);
    private static final String LEAKED_PASSWORD = "admin123";
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    @Resource
    private UserRepository userRepository;
    @Resource
    private PasswordEncoder passwordEncoder;

    @Value("${KANBAN_ADMIN_PASSWORD:}")
    private String configuredPassword;

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (userRepository.count() == 0) {
                seedAdmin();
                return;
            }
            rotateLeakedPassword();
        } catch (Exception e) {
            log.warn("skip admin init: {}", e.getMessage());
        }
    }

    private void seedAdmin() {
        String password = resolvePassword();
        UserInfo admin = new UserInfo();
        admin.setUserName("admin");
        admin.setPassWord(passwordEncoder.encode(password));
        admin.setRealName("Administrator");
        userRepository.save(admin);
        logPassword("seeded admin", password);
    }

    private void rotateLeakedPassword() {
        UserInfo admin = userRepository.findByUserName("admin");
        if (admin == null || admin.getPassWord() == null) {
            return;
        }
        if (!passwordEncoder.matches(LEAKED_PASSWORD, admin.getPassWord())) {
            return;
        }
        String password = resolvePassword();
        admin.setPassWord(passwordEncoder.encode(password));
        userRepository.save(admin);
        logPassword("rotated leaked admin123", password);
    }

    private String resolvePassword() {
        if (StringUtils.hasText(configuredPassword)) {
            return configuredPassword;
        }
        char[] buf = new char[20];
        for (int i = 0; i < buf.length; i++) {
            buf[i] = ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length()));
        }
        return new String(buf);
    }

    private void logPassword(String action, String password) {
        if (StringUtils.hasText(configuredPassword)) {
            log.info("{} user=admin (password from KANBAN_ADMIN_PASSWORD)", action);
            return;
        }
        log.warn("{} user=admin password={}  (set KANBAN_ADMIN_PASSWORD to choose your own)", action, password);
    }
}
