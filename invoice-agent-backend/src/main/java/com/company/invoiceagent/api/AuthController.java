package com.company.invoiceagent.api;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes the identity of the currently authenticated user under HTTP Basic auth.
 * Requests that fail authentication are rejected with 401 by Spring Security's filter
 * chain before reaching this controller.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /**
     * Returns the username and primary role of the authenticated caller.
     *
     * @param principal the authenticated user, injected by Spring Security
     * @return the current user's username and role (with the {@code ROLE_} prefix stripped)
     */
    @GetMapping("/me")
    public CurrentUser me(@AuthenticationPrincipal UserDetails principal) {
        String role = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .findFirst()
                .map(authority -> authority.replace("ROLE_", ""))
                .orElseThrow();
        return new CurrentUser(principal.getUsername(), role);
    }

    public record CurrentUser(String username, String role) {
    }
}
