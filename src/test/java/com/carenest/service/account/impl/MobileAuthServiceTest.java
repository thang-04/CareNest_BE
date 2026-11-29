package com.carenest.service.account.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.carenest.config.MobileAuthProperties;
import com.carenest.dto.account.MobileAuthRequests;
import com.carenest.dto.account.MyAccountResponse;
import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.AuthGatewayClient;
import com.carenest.integration.keycloak.IdentityProviderClient;
import com.carenest.integration.keycloak.IdentityProviderException;
import com.carenest.integration.keycloak.MobileIdentityClient;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.CurrentUserService;
import com.carenest.service.account.AccountService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.IdentityProviderErrorReason;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class MobileAuthServiceTest {
    private final MobileIdentityClient identity = mock(MobileIdentityClient.class);
    private final JwtDecoder decoder = mock(JwtDecoder.class);
    private final CurrentUserService users = mock(CurrentUserService.class);
    private final AccountService accounts = mock(AccountService.class);
    private final UserAccountRepository accountRepository = mock(UserAccountRepository.class);
    private final IdentityProviderClient provider = mock(IdentityProviderClient.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneOffset.UTC);
    private final MobileAuthServiceImpl service = new MobileAuthServiceImpl(
            new MobileAuthProperties(true, "carenest-mobile-gateway", "test-secret-32-characters-long-123"),
            identity,
            decoder,
            users,
            accounts,
            clock,
            accountRepository,
            provider);

    @Test
    void parentLoginReturnsMobileTokensAndAccount() {
        var tokens = new AuthGatewayClient.Tokens("access", "refresh", 300, 1800);
        var jwt = Jwt.withTokenValue("access")
                .header("alg", "RS256")
                .subject("keycloak-parent")
                .claim("azp", "carenest-mobile-gateway")
                .build();
        var current = new CurrentUser(7L, "keycloak-parent", "0912345678", "Parent", null, Set.of(CareNestRole.PARENT));
        var profile = mock(MyAccountResponse.class);
        when(identity.login("0912345678", "password")).thenReturn(tokens);
        when(decoder.decode("access")).thenReturn(jwt);
        when(users.getCurrentUser(jwt)).thenReturn(current);
        when(accounts.getMyAccount(current)).thenReturn(profile);

        var result = service.login(new MobileAuthRequests.Login("0912345678", "password"));

        assertEquals("access", result.accessToken());
        assertEquals("refresh", result.refreshToken());
        assertSame(profile, result.account());
        verify(identity, never()).logout(any());
    }

    @Test
    void webOnlyRoleCannotReceiveMobileSessionAndIssuedTokenIsRevoked() {
        var tokens = new AuthGatewayClient.Tokens("access", "refresh", 300, 1800);
        var jwt = Jwt.withTokenValue("access")
                .header("alg", "RS256")
                .subject("keycloak-admin")
                .claim("azp", "carenest-mobile-gateway")
                .build();
        when(identity.login("admin", "password")).thenReturn(tokens);
        when(decoder.decode("access")).thenReturn(jwt);
        when(users.getCurrentUser(jwt))
                .thenReturn(new CurrentUser(1L, "keycloak-admin", "admin", "Admin", null, Set.of(CareNestRole.ADMIN)));

        assertThrows(RuntimeException.class, () -> service.login(new MobileAuthRequests.Login("admin", "password")));
        verify(identity).logout("refresh");
    }

    @Test
    void rejectedRefreshRevokesRotatedToken() {
        var tokens = new AuthGatewayClient.Tokens("access", "new-refresh", 300, 1800);
        var jwt = Jwt.withTokenValue("access")
                .header("alg", "RS256")
                .subject("keycloak-admin")
                .claim("azp", "carenest-mobile-gateway")
                .build();
        when(identity.refresh("old-refresh")).thenReturn(tokens);
        when(decoder.decode("access")).thenReturn(jwt);
        when(users.getCurrentUser(jwt))
                .thenReturn(new CurrentUser(1L, "keycloak-admin", "admin", "Admin", null, Set.of(CareNestRole.ADMIN)));

        assertThrows(RuntimeException.class, () -> service.refresh(new MobileAuthRequests.Refresh("old-refresh")));
        verify(identity).logout("new-refresh");
    }

    @Test
    void temporaryPasswordForParentReturnsSetupCapabilityWithoutSession() {
        var challenge = mock(AuthGatewayClient.FirstLoginRequired.class);
        var account = mock(UserAccount.class);
        when(identity.login("0912345678", "temporary")).thenThrow(challenge);
        when(challenge.userId()).thenReturn("keycloak-parent");
        when(challenge.setupToken()).thenReturn("setup-capability");
        when(challenge.expiresIn()).thenReturn(600L);
        when(accountRepository.findByKeycloakUserId("keycloak-parent")).thenReturn(Optional.of(account));
        when(account.isActive()).thenReturn(true);
        when(provider.getRealmRoleNames("keycloak-parent")).thenReturn(java.util.List.of("PARENT"));

        var result = service.login(new MobileAuthRequests.Login("0912345678", "temporary"));

        assertEquals(true, result.passwordChangeRequired());
        assertEquals("setup-capability", result.changeToken());
        assertEquals(null, result.accessToken());
        assertEquals(null, result.refreshToken());
    }

    @Test
    void temporaryPasswordRoleLookupOutageReturnsServiceUnavailable() {
        var challenge = mock(AuthGatewayClient.FirstLoginRequired.class);
        var account = mock(UserAccount.class);
        when(identity.login("0912345678", "temporary")).thenThrow(challenge);
        when(challenge.userId()).thenReturn("keycloak-parent");
        when(accountRepository.findByKeycloakUserId("keycloak-parent")).thenReturn(Optional.of(account));
        when(account.isActive()).thenReturn(true);
        when(provider.getRealmRoleNames("keycloak-parent"))
                .thenThrow(new IdentityProviderException(IdentityProviderErrorReason.UNAVAILABLE, "test outage", null));

        var error = assertThrows(
                GlobalException.class, () -> service.login(new MobileAuthRequests.Login("0912345678", "temporary")));
        assertEquals(ApiCode.AUTH_SERVICE_UNAVAILABLE, error.getApiCode());
    }
}
