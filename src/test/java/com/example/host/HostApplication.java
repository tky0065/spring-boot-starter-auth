package com.example.host;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application hôte minimale : elle ne scanne que son propre paquet, le starter
 * doit donc se charger uniquement par auto-configuration.
 */
@SpringBootApplication
public class HostApplication {
}
