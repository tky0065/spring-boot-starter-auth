package com.example.host;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint propre à l'application hôte, utilisé pour tester {@code security.public-paths}.
 */
@RestController
class HostTestController {

    @GetMapping("/api/custom/hello")
    String hello() {
        return "hello";
    }
}
