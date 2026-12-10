package com.example.host;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints propres à l'application hôte : {@code /api/custom/hello} pour tester {@code security.public-paths},
 * {@code /api/custom/has-role-user} pour vérifier qu'un access token donne le rôle {@code USER}
 * (équivalent de {@code hasRole("USER")}).
 */
@RestController
class HostTestController {

    @GetMapping("/api/custom/hello")
    String hello() {
        return "hello";
    }

    @GetMapping("/api/custom/has-role-user")
    boolean hasRoleUser(HttpServletRequest request) {
        return request.isUserInRole("USER");
    }
}
