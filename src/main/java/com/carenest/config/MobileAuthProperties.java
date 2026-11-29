package com.carenest.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("carenest.mobile-auth")
public record MobileAuthProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("carenest-mobile-gateway") String clientId,
        @DefaultValue("") String clientSecret) {
    @Override
    public String toString() {
        return "MobileAuthProperties[enabled=" + enabled + ", clientId=" + clientId + "]";
    }
}
