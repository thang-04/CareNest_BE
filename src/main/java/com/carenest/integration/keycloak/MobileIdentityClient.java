package com.carenest.integration.keycloak;

public interface MobileIdentityClient {
    AuthGatewayClient.Tokens login(String identifier, String password);

    AuthGatewayClient.Tokens refresh(String refreshToken);

    void logout(String refreshToken);

    void changePassword(String capability, String newPassword, String confirmation);
}
