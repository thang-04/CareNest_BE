package com.carenest.service.account.impl;

import com.carenest.config.MobileAuthProperties;
import com.carenest.dto.account.MobileAuthRequests;
import com.carenest.dto.account.MobileAuthResponses;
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
import com.carenest.service.account.MobileAuthService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.PhoneNumbers;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.ClientPlatform;
import java.time.Clock;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MobileAuthServiceImpl implements MobileAuthService {
    private static final String LOG_PREFIX = "[MobileAuthServiceImpl]";
    private final MobileAuthProperties properties;
    private final MobileIdentityClient identity;
    private final JwtDecoder decoder;
    private final CurrentUserService users;
    private final AccountService accountService;
    private final Clock clock;
    private final UserAccountRepository accounts;
    private final IdentityProviderClient provider;

    @Override
    public MobileAuthResponses.Session login(MobileAuthRequests.Login request) {
        String logPrefix = LOG_PREFIX + "|login";
        log.info("{}|START", logPrefix);
        try {
            ensureEnabled();
            String identifier = request.identifier().trim();
            String username = PhoneNumbers.normalize(identifier).orElse(identifier);
            AuthGatewayClient.Tokens tokens = null;
            boolean issued = false;
            try {
                tokens = identity.login(username, request.password());
                var result = session(tokens);
                issued = true;
                log.info("{}|END", logPrefix);
                return result;
            } catch (AuthGatewayClient.FirstLoginRequired challenge) {
                UserAccount account = accounts.findByKeycloakUserId(challenge.userId())
                        .orElseThrow(() -> GlobalException.of(ApiCode.ACCOUNT_NOT_PROVISIONED));
                if (!account.isActive()) throw GlobalException.of(ApiCode.ACCOUNT_INACTIVE);
                Set<CareNestRole> roles;
                try {
                    roles = provider.getRealmRoleNames(challenge.userId()).stream()
                            .map(CareNestRole::fromKeycloakRole)
                            .flatMap(java.util.Optional::stream)
                            .collect(java.util.stream.Collectors.toSet());
                } catch (IdentityProviderException ex) {
                    throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
                }
                if (java.util.Collections.disjoint(roles, ClientPlatform.MOBILE.allowedRoles()))
                    throw GlobalException.of(ApiCode.FORBIDDEN);
                log.info("{}|END", logPrefix);
                return new MobileAuthResponses.Session(
                        null,
                        null,
                        clock.instant().plusSeconds(challenge.expiresIn()),
                        true,
                        challenge.setupToken(),
                        null);
            } catch (AuthGatewayClient.InvalidCredentials ex) {
                throw GlobalException.of(ApiCode.INVALID_CREDENTIALS);
            } catch (AuthGatewayClient.ProviderUnavailable ex) {
                throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
            } finally {
                if (!issued && tokens != null && tokens.refreshToken() != null) identity.logout(tokens.refreshToken());
            }
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public MobileAuthResponses.Session refresh(MobileAuthRequests.Refresh request) {
        String logPrefix = LOG_PREFIX + "|refresh";
        log.info("{}|START", logPrefix);
        try {
            ensureEnabled();
            AuthGatewayClient.Tokens tokens = null;
            boolean issued = false;
            try {
                tokens = identity.refresh(request.refreshToken());
                var result = session(tokens);
                issued = true;
                log.info("{}|END", logPrefix);
                return result;
            } catch (AuthGatewayClient.SessionRejected ex) {
                throw GlobalException.of(ApiCode.UNAUTHENTICATED);
            } catch (AuthGatewayClient.ProviderUnavailable ex) {
                throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
            } finally {
                if (!issued && tokens != null && tokens.refreshToken() != null) identity.logout(tokens.refreshToken());
            }
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void logout(MobileAuthRequests.Refresh request) {
        String logPrefix = LOG_PREFIX + "|logout";
        log.info("{}|START", logPrefix);
        try {
            ensureEnabled();
            identity.logout(request.refreshToken());
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void setup(MobileAuthRequests.Setup request) {
        String logPrefix = LOG_PREFIX + "|setup";
        log.info("{}|START", logPrefix);
        try {
            ensureEnabled();
            if (!request.newPassword().equals(request.confirmPassword()))
                throw GlobalException.of(ApiCode.INVALID_REQUEST_DATA);
            try {
                identity.changePassword(request.changeToken(), request.newPassword(), request.confirmPassword());
            } catch (AuthGatewayClient.PasswordRejected ex) {
                throw GlobalException.of(ApiCode.PASSWORD_POLICY_VIOLATION);
            } catch (AuthGatewayClient.CapabilityRejected ex) {
                throw GlobalException.of(ApiCode.INVALID_CREDENTIALS);
            } catch (AuthGatewayClient.ProviderUnavailable ex) {
                throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
            }
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private MobileAuthResponses.Session session(AuthGatewayClient.Tokens tokens) {
        if (tokens == null || tokens.accessToken() == null || tokens.refreshToken() == null || tokens.expiresIn() <= 0)
            throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
        Jwt jwt;
        try {
            jwt = decoder.decode(tokens.accessToken());
        } catch (JwtException ex) {
            throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
        }
        if (!properties.clientId().equals(jwt.getClaimAsString("azp")))
            throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
        CurrentUser current = users.getCurrentUser(jwt);
        if (java.util.Collections.disjoint(current.roles(), ClientPlatform.MOBILE.allowedRoles()))
            throw GlobalException.of(ApiCode.FORBIDDEN);
        return new MobileAuthResponses.Session(
                tokens.accessToken(),
                tokens.refreshToken(),
                clock.instant().plusSeconds(tokens.expiresIn()),
                false,
                null,
                accountService.getMyAccount(current));
    }

    private void ensureEnabled() {
        if (!properties.enabled()
                || properties.clientSecret() == null
                || properties.clientSecret().length() < 32) throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
    }
}
