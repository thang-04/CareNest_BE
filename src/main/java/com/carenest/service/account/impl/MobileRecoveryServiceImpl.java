package com.carenest.service.account.impl;

import com.carenest.config.ClockConfig;
import com.carenest.config.MobileAuthProperties;
import com.carenest.dto.account.AuthRequests;
import com.carenest.dto.account.AuthResponses;
import com.carenest.entity.account.PasswordToken;
import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.AuthGatewayClient;
import com.carenest.integration.keycloak.KeycloakProperties;
import com.carenest.integration.sms.SmsGateway;
import com.carenest.repository.account.OtpSendLimitRepository;
import com.carenest.repository.account.ParentActivationCodeRepository;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.security.AuthCrypto;
import com.carenest.service.account.AuthStateStore;
import com.carenest.service.account.AuthStateStore.PasswordTokenState;
import com.carenest.service.account.MobileRecoveryService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.Constants.Auth;
import com.carenest.utils.PhoneNumbers;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.PasswordTokenPurpose;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MobileRecoveryServiceImpl implements MobileRecoveryService {
    private static final String LOG_PREFIX = "[MobileRecoveryServiceImpl]";
    private final MobileAuthProperties mobile;
    private final AuthCrypto crypto;
    private final AuthStateStore state;
    private final UserAccountRepository accounts;
    private final ParentActivationCodeRepository activations;
    private final OtpSendLimitRepository limits;
    private final SmsGateway sms;
    private final AuthGatewayClient gateway;
    private final KeycloakProperties identity;
    private final Clock clock;

    public MobileRecoveryServiceImpl(
            MobileAuthProperties mobile,
            AuthCrypto crypto,
            AuthStateStore state,
            UserAccountRepository accounts,
            ParentActivationCodeRepository activations,
            OtpSendLimitRepository limits,
            SmsGateway sms,
            AuthGatewayClient gateway,
            KeycloakProperties identity,
            @Qualifier(ClockConfig.SYSTEM_CLOCK) Clock clock) {
        this.mobile = mobile;
        this.crypto = crypto;
        this.state = state;
        this.accounts = accounts;
        this.activations = activations;
        this.limits = limits;
        this.sms = sms;
        this.gateway = gateway;
        this.identity = identity;
        this.clock = clock;
    }

    @Override
    public AuthResponses.OtpRequest forgot(String identifier, String ip) {
        String logPrefix = LOG_PREFIX + "|forgot";
        log.info("{}|START", logPrefix);
        try {
            Instant now = now();
            String value = identifier.trim().toLowerCase(Locale.ROOT);
            boolean email = value.contains("@");
            String normalized = email
                    ? value
                    : PhoneNumbers.normalize(value).orElseThrow(() -> GlobalException.of(ApiCode.INVALID_AUTH_REQUEST));
            String lookup = lookup(normalized);
            String raw = crypto.randomToken();
            String code = crypto.randomOtp();
            Instant expiry = now.plusSeconds(Auth.OTP_SECONDS);
            Instant next = now.plusSeconds(Auth.OTP_RESEND_SECONDS);
            if (!allowIp(ip, now)) throw GlobalException.of(ApiCode.OTP_RESEND_TOO_SOON);
            reserveDelivery(lookup, now);
            UserAccount user = resolve(normalized, email);
            state.savePasswordToken(PasswordToken.create(
                    otpKey(raw),
                    PasswordTokenPurpose.OTP,
                    user == null ? null : user.getId(),
                    user == null ? null : user.getKeycloakUserId(),
                    lookup,
                    null,
                    crypto.otpDigest(raw, code),
                    now,
                    expiry,
                    next));
            deliver(user, code);
            log.info("{}|END", logPrefix);
            return AuthResponses.OtpRequest.of(raw, expiry, next, now);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AuthResponses.OtpRequest resend(String requestId, String ip) {
        String logPrefix = LOG_PREFIX + "|resend";
        log.info("{}|START", logPrefix);
        try {
            Instant now = now();
            String hash = otpKey(requestId);
            var pending = state.metadata(hash, now);
            if (pending.status() != AuthStateStore.Status.READY) throw expired();
            if (!allowIp(ip, now)) throw GlobalException.of(ApiCode.OTP_RESEND_TOO_SOON);
            String code = crypto.randomOtp();
            if (pending.data().resendAt().isAfter(now)) throw GlobalException.of(ApiCode.OTP_RESEND_TOO_SOON);
            reserveDelivery(pending.data().lookupHash(), now);
            var result = state.resend(hash, crypto.otpDigest(requestId, code), now);
            if (result.status() == AuthStateStore.Status.THROTTLED)
                throw GlobalException.of(ApiCode.OTP_RESEND_TOO_SOON);
            if (result.status() != AuthStateStore.Status.READY) throw expired();
            var row = result.data();
            deliver(current(row), code);
            log.info("{}|END", logPrefix);
            return AuthResponses.OtpRequest.of(requestId, row.expiry(), row.resendAt(), now);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AuthResponses.ResetToken verify(String requestId, String otp) {
        String logPrefix = LOG_PREFIX + "|verify";
        log.info("{}|START", logPrefix);
        try {
            Instant now = now();
            var verified = state.verifyOtp(otpKey(requestId), crypto.otpDigest(requestId, otp), now);
            if (verified.status() == AuthStateStore.Status.THROTTLED) throw expired();
            if (verified.status() != AuthStateStore.Status.READY || current(verified.data()) == null)
                throw GlobalException.of(ApiCode.OTP_INVALID_OR_EXPIRED);
            var row = verified.data();
            String handle = crypto.randomToken();
            String hash = resetKey(handle);
            String capability = gateway.verifiedCapability(
                    crypto.assertion(row.subject(), identity.realm(), "RECOVERY_VERIFIED", now));
            Instant expiry = now.plusSeconds(Auth.SETUP_TOKEN_SECONDS);
            state.savePasswordToken(PasswordToken.create(
                    hash,
                    PasswordTokenPurpose.RESET,
                    row.userId(),
                    row.subject(),
                    row.lookupHash(),
                    crypto.seal(capability, hash + ":provider"),
                    null,
                    now,
                    expiry,
                    now));
            log.info("{}|END", logPrefix);
            return new AuthResponses.ResetToken(handle, expiry);
        } catch (AuthGatewayClient.ProviderUnavailable ex) {
            throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void reset(AuthRequests.Reset request) {
        String logPrefix = LOG_PREFIX + "|reset";
        log.info("{}|START", logPrefix);
        try {
            Instant now = now();
            if (!request.newPassword().equals(request.confirmPassword()))
                throw GlobalException.of(ApiCode.INVALID_REQUEST_DATA);
            String hash = resetKey(request.token());
            String owner = crypto.randomToken();
            var claim = state.claimPassword(hash, owner, now);
            if (claim.status() != AuthStateStore.Status.CLAIMED) throw expired();
            try {
                UserAccount account = current(claim.data());
                if (account == null || claim.data().purpose() != PasswordTokenPurpose.RESET) throw expired();
                PasswordRules.rejectUsername(request.newPassword(), account.getUsername());
                gateway.changePassword(
                        crypto.open(claim.data().providerCipher(), hash + ":provider"),
                        request.newPassword(),
                        request.confirmPassword());
            } catch (AuthGatewayClient.PasswordRejected ex) {
                state.finishPassword(hash, owner, clock.instant(), false);
                throw GlobalException.of(ApiCode.PASSWORD_POLICY_VIOLATION);
            } catch (GlobalException ex) {
                state.finishPassword(
                        hash, owner, clock.instant(), ex.getApiCode() != ApiCode.PASSWORD_SAME_AS_USERNAME);
                throw ex;
            } catch (RuntimeException ex) {
                state.finishPassword(hash, owner, clock.instant(), true);
                if (ex instanceof AuthGatewayClient.CapabilityRejected) throw expired();
                if (ex instanceof AuthGatewayClient.ProviderUnavailable)
                    throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
                throw ex;
            }
            state.markPasswordChanged(claim.data().userId());
            state.finishPassword(hash, owner, clock.instant(), true);
            state.revokeAccountAuth(claim.data().userId());
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private Instant now() {
        if (!mobile.enabled()
                || mobile.clientSecret() == null
                || mobile.clientSecret().length() < 32) throw GlobalException.of(ApiCode.AUTH_SERVICE_UNAVAILABLE);
        return clock.instant();
    }

    private UserAccount resolve(String value, boolean email) {
        if (!email) return accounts.findByUsername(value).filter(this::parent).orElse(null);
        var matches = accounts.findByEmailIgnoreCase(value).stream()
                .filter(this::staff)
                .toList();
        return matches.size() == 1 ? matches.getFirst() : null;
    }

    private boolean parent(UserAccount user) {
        return !(sms instanceof com.carenest.integration.sms.FakeSmsGateway)
                && user.isActive()
                && user.getPrimaryRole() == CareNestRole.PARENT
                && activations
                        .findByUserId(user.getId())
                        .filter(c -> c.getActivatedAt() == null)
                        .isEmpty();
    }

    private boolean staff(UserAccount user) {
        return user.isActive()
                && (user.getPrimaryRole() == CareNestRole.TEACHER
                        || user.getPrimaryRole() == CareNestRole.KITCHEN_STAFF)
                && user.getEmail() != null
                && !user.getEmail().isBlank();
    }

    private UserAccount current(PasswordTokenState row) {
        if (row.userId() == null) return null;
        return accounts.findById(row.userId())
                .filter(u -> u.getKeycloakUserId().equals(row.subject()))
                .filter(u -> parent(u) && lookup(u.getUsername()).equals(row.lookupHash())
                        || staff(u)
                                && lookup(u.getEmail().trim().toLowerCase(Locale.ROOT))
                                        .equals(row.lookupHash()))
                .orElse(null);
    }

    private void deliver(UserAccount user, String code) {
        if (user == null) return;
        try {
            if (user.getPrimaryRole() == CareNestRole.PARENT)
                sms.send(
                        user.getUsername(),
                        "CareNest: Ma khoi phuc mat khau " + code + ". Khong chia se ma nay voi bat ky ai.");
            else gateway.sendOtp(user.getKeycloakUserId(), code);
        } catch (RuntimeException ex) {
            // Không tiết lộ tài khoản tồn tại qua phản hồi của nhà cung cấp.
            log.warn("{}|deliveryFailed|type={}", LOG_PREFIX, ex.getClass().getSimpleName());
        }
    }

    private String lookup(String value) {
        return crypto.keyedHash("mobile:identifier:" + value);
    }

    // Tách mã Mobile khỏi OTP và quyền đặt mật khẩu của Web dù cùng bảng.
    private String otpKey(String raw) {
        return crypto.hash("mobile:otp:" + raw);
    }

    private String resetKey(String raw) {
        return crypto.hash("mobile:reset:" + raw);
    }

    private void reserveDelivery(String lookup, Instant now) {
        if (limits.claimRecoverySlot(crypto.keyedHash("mobile:cooldown:" + lookup), (int) Auth.OTP_RESEND_SECONDS) != 1
                || !state.takeRate(bucket(lookup, now), Auth.RATE_LIMIT, windowEnd(now)))
            throw GlobalException.of(ApiCode.OTP_RESEND_TOO_SOON);
    }

    private boolean allowIp(String ip, Instant now) {
        return state.takeRate(bucket("ip:" + ip, now), 20, windowEnd(now));
    }

    private String bucket(String key, Instant now) {
        return crypto.keyedHash("mobile:rate:" + key + ":" + now.getEpochSecond() / 1800);
    }

    private Instant windowEnd(Instant now) {
        return Instant.ofEpochSecond((now.getEpochSecond() / 1800 + 1) * 1800);
    }

    private GlobalException expired() {
        return GlobalException.of(ApiCode.RECOVERY_REQUEST_UNAVAILABLE);
    }
}
