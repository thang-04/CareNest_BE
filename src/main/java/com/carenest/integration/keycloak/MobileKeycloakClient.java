package com.carenest.integration.keycloak;

import com.carenest.config.AuthProperties;
import com.carenest.config.MobileAuthProperties;
import java.util.List;
import org.springframework.stereotype.Component;

/** Client confidential riêng cho Mobile; giữ secret ở server và dùng cùng bộ kiểm lỗi Keycloak của gateway Web. */
@Component
public final class MobileKeycloakClient implements MobileIdentityClient {
    private final KeycloakAuthGatewayClient delegate;

    public MobileKeycloakClient(MobileAuthProperties mobile, KeycloakProperties keycloak) {
        var credentials =
                new AuthProperties(true, "", "", mobile.clientId(), mobile.clientSecret(), true, List.of(), false);
        delegate = new KeycloakAuthGatewayClient(credentials, keycloak);
    }

    @Override
    public AuthGatewayClient.Tokens login(String identifier, String password) {
        return delegate.login(identifier, password);
    }

    @Override
    public AuthGatewayClient.Tokens refresh(String refreshToken) {
        return delegate.refresh(refreshToken);
    }

    @Override
    public void logout(String refreshToken) {
        delegate.logout(refreshToken);
    }

    @Override
    public void changePassword(String capability, String newPassword, String confirmation) {
        delegate.changePassword(capability, newPassword, confirmation);
    }
}
