package com.rmtekton.foodcore.infrastructure.security;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.security.bootstrap-admin")
public class AdminBootstrapProperties {

    private boolean enabled = false;
    private String name;
    private String email;
    private String password;
}