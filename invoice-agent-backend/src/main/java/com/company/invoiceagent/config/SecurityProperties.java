package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration properties bound to the {@code invoice.security.*} prefix, defining the
 * set of accounts accepted for authentication.
 */
@Data
@ConfigurationProperties("invoice.security")
public class SecurityProperties {
    private List<User> users = new ArrayList<>();

    @Data
    public static class User {
        private String username;
        private String password;
        /** Role name (e.g. UPLOADER, APPROVER); the {@code ROLE_} prefix is added automatically by Spring Security. */
        private String role;
    }
}
