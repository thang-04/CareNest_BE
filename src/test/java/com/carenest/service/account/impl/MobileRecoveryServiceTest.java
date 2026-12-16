package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.carenest.config.AuthProperties;
import com.carenest.config.MobileAuthProperties;
import com.carenest.dto.account.AuthRequests;
import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.AuthGatewayClient;
import com.carenest.integration.keycloak.KeycloakProperties;
import com.carenest.integration.sms.SmsGateway;
import com.carenest.repository.account.*;
import com.carenest.security.AuthCrypto;
import com.carenest.service.account.AuthStateStore;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.UserStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MobileRecoveryServiceTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    AuthStateStore store;

    @Autowired
    UserAccountRepository users;

    @Autowired
    ParentActivationCodeRepository activations;

    @Autowired
    OtpSendLimitRepository limits;

    @Autowired
    PasswordTokenRepository tokens;

    private final AuthGatewayClient gateway = mock(AuthGatewayClient.class);
    private final SmsGateway sms = mock(SmsGateway.class);
    private final Clock clock = mock(Clock.class);
    private final AtomicReference<String> sent = new AtomicReference<>();
    private final String ip = "127.0.0.1";
    private final String email = "user@example.invalid";
    private final String phone = "0900000012";
    private MobileRecoveryServiceImpl service;
    private AuthCrypto crypto;
    private Instant now;

    @BeforeEach
    void prepare() {
        now = Instant.now();
        when(clock.instant()).thenAnswer(i -> now);
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        crypto = new AuthCrypto(new AuthProperties(false, key, key, "", "", false, List.of(), false));
        var realm = mock(KeycloakProperties.class);
        when(realm.realm()).thenReturn("test");
        service = new MobileRecoveryServiceImpl(
                new MobileAuthProperties(true, "test", UUID.randomUUID().toString()),
                crypto,
                store,
                users,
                activations,
                limits,
                sms,
                gateway,
                realm,
                clock);
        doAnswer(i -> {
                    sent.set(i.<String>getArgument(1).split("mat khau ")[1].substring(0, 6));
                    return null;
                })
                .when(sms)
                .send(eq(phone), anyString());
        doAnswer(i -> {
                    sent.set(i.getArgument(1));
                    return null;
                })
                .when(gateway)
                .sendOtp(anyString(), anyString());
        when(gateway.verifiedCapability(anyString())).thenAnswer(i -> crypto.randomToken());
    }

    @AfterEach
    void cleanup() {
        tokens.deleteAll();
        limits.deleteAll();
        users.deleteAll();
    }

    private UserAccount create(CareNestRole role) {
        return users.saveAndFlush(UserAccount.create(UUID.randomUUID().toString(), phone, email, "Synthetic", role));
    }

    @Test
    @DisplayName("AUTH-21: repeated requests from one IP stop before new records are created")
    void ipLimit() {
        for (int i = 0; i < 20; i++) service.forgot("unknown" + i + "@example.invalid", ip);
        rejects(() -> service.forgot(email, ip), ApiCode.OTP_RESEND_TOO_SOON);
        assertThat(tokens.count()).isEqualTo(20);
        verifyNoInteractions(sms, gateway);
    }

    @Test
    @DisplayName("AUTH-21: expired proof cannot change password")
    void expiredProof() {
        create(CareNestRole.TEACHER);
        String id = service.forgot(email, ip).requestId();
        String handle = service.verify(id, sent.get()).resetToken();
        now = now.plusSeconds(601);
        String next = UUID.randomUUID().toString();
        rejects(() -> service.reset(new AuthRequests.Reset(handle, next, next)), ApiCode.RECOVERY_REQUEST_UNAVAILABLE);
        verify(gateway, never()).changePassword(anyString(), anyString(), anyString());
    }

    private void rejects(Runnable action, ApiCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        GlobalException.class, ex -> assertThat(ex.getApiCode()).isEqualTo(code));
    }

    @Test
    @DisplayName("AUTH-18: SMS, resend, one-time verification and password reset")
    void parentRecovery() {
        var account = create(CareNestRole.PARENT);
        var request = service.forgot("+84 900 000 012", ip);
        String id = request.requestId();
        assertThat(request.resendInSeconds()).isEqualTo(60);
        assertThat(store.metadata(crypto.hash(id), now).status()).isEqualTo(AuthStateStore.Status.INVALID);
        String first = sent.get();
        assertThat(first).hasSize(6);
        verifyNoInteractions(gateway);
        rejects(() -> service.resend(id, ip), ApiCode.OTP_RESEND_TOO_SOON);
        now = now.plusSeconds(61);
        limits.deleteById(crypto.keyedHash("mobile:cooldown:" + crypto.keyedHash("mobile:identifier:" + phone)));
        service.resend(id, ip);
        verify(sms, times(2)).send(eq(phone), anyString());
        if (!first.equals(sent.get())) rejects(() -> service.verify(id, first), ApiCode.OTP_INVALID_OR_EXPIRED);
        var proof = service.verify(id, sent.get());
        rejects(() -> service.verify(id, sent.get()), ApiCode.OTP_INVALID_OR_EXPIRED);
        String password = UUID.randomUUID().toString();
        var reset = new AuthRequests.Reset(proof.resetToken(), password, password);
        rejects(
                () -> service.reset(new AuthRequests.Reset(proof.resetToken(), phone, phone)),
                ApiCode.PASSWORD_SAME_AS_USERNAME);
        service.reset(reset);
        verify(gateway).changePassword(anyString(), eq(password), eq(password));
        assertThat(users.findById(account.getId()).orElseThrow().getPasswordChangedAt())
                .isNotNull();
        rejects(() -> service.reset(reset), ApiCode.RECOVERY_REQUEST_UNAVAILABLE);
    }

    @ParameterizedTest
    @EnumSource(
            value = CareNestRole.class,
            names = {"TEACHER", "KITCHEN_STAFF"})
    @DisplayName("AUTH-21: staff receive email only and changed contact invalidates the code")
    void staff(CareNestRole role) {
        var account = create(role);
        String id = service.forgot(email, ip).requestId();
        verify(gateway).sendOtp(eq(account.getKeycloakUserId()), anyString());
        verifyNoInteractions(sms);
        account.applyGuardianContact("Synthetic", "changed@example.invalid");
        users.saveAndFlush(account);
        rejects(() -> service.verify(id, sent.get()), ApiCode.OTP_INVALID_OR_EXPIRED);
        verify(gateway, never()).verifiedCapability(anyString());
    }

    @Test
    @DisplayName("AUTH-21: no account disclosure, no recovery through parent contact email")
    void ineligible() {
        var user = create(CareNestRole.PARENT);
        assertThat(service.forgot(email, ip).requestId()).hasSize(43);
        user.changeStatus(UserStatus.INACTIVE);
        users.saveAndFlush(user);
        assertThat(service.forgot(phone, ip).requestId()).hasSize(43);
        assertThat(service.forgot("unknown@example.invalid", ip).requestId()).hasSize(43);
        verifyNoInteractions(sms, gateway);
    }

    @Test
    @DisplayName("AUTH-21: expired code and repeated requests cannot be used")
    void expiryAndCooldown() {
        create(CareNestRole.TEACHER);
        String id = service.forgot(email, ip).requestId();
        rejects(() -> service.forgot(email, ip), ApiCode.OTP_RESEND_TOO_SOON);
        verify(gateway, times(1)).sendOtp(anyString(), anyString());
        verifyNoInteractions(sms);
        now = now.plusSeconds(301);
        rejects(() -> service.verify(id, sent.get()), ApiCode.OTP_INVALID_OR_EXPIRED);
    }

    @Test
    @DisplayName("AUTH-21: exhausted attempts cannot be bypassed with the correct OTP")
    void attempts() {
        create(CareNestRole.TEACHER);
        String id = service.forgot(email, ip).requestId();
        String wrong = "000000".equals(sent.get()) ? "111111" : "000000";
        for (int i = 0; i < 4; i++) rejects(() -> service.verify(id, wrong), ApiCode.OTP_INVALID_OR_EXPIRED);
        rejects(() -> service.verify(id, wrong), ApiCode.RECOVERY_REQUEST_UNAVAILABLE);
        rejects(() -> service.verify(id, sent.get()), ApiCode.RECOVERY_REQUEST_UNAVAILABLE);
    }
}
