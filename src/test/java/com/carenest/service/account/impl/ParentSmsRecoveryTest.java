package com.carenest.service.account.impl;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.carenest.entity.account.ParentActivationCode;
import com.carenest.entity.account.UserAccount;
import com.carenest.repository.account.OtpSendLimitRepository;
import com.carenest.repository.account.ParentActivationCodeRepository;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.UserStatus;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ParentSmsRecoveryTest {
    private static final String PHONE = "0900000123";
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final ParentActivationCodeRepository codes = mock(ParentActivationCodeRepository.class);
    private final OtpSendLimitRepository limits = mock(OtpSendLimitRepository.class);
    private final AccountLifecycleOperations lifecycle = mock(AccountLifecycleOperations.class);
    private final ParentSmsSender sms = mock(ParentSmsSender.class);
    private final ParentSmsRecoveryServiceImpl service = new ParentSmsRecoveryServiceImpl(
            accounts,
            codes,
            limits,
            lifecycle,
            new TemporaryPasswordGenerator(),
            sms,
            new com.carenest.config.ParentRecoveryProperties("test".repeat(8)));

    @BeforeEach
    void setUp() {
        when(limits.claimRecoverySlot(anyString(), anyInt())).thenReturn(1);
    }

    @Test
    void normalizesAndSendsOnlyThePasswordJustSet() {
        UserAccount parent = account(CareNestRole.PARENT);
        service.request("+84 900 000 123", "127.0.0.1");
        var password = org.mockito.ArgumentCaptor.forClass(String.class);
        var calls = inOrder(lifecycle, sms);
        calls.verify(lifecycle).resetTemporaryPassword(anyString(), eq(parent), password.capture());
        calls.verify(sms).sendPasswordReset(parent, password.getValue());
    }

    @Test
    void inactiveStaffUnknownAndUnactivatedParentsAreIgnored() {
        service.request(PHONE, "::1");
        account(CareNestRole.TEACHER);
        service.request(PHONE, "::1");
        account(CareNestRole.PARENT).changeStatus(UserStatus.INACTIVE);
        service.request(PHONE, "::1");
        account(CareNestRole.PARENT);
        when(codes.findByUserId(1L)).thenReturn(Optional.of(mock(ParentActivationCode.class)));
        service.request(PHONE, "::1");
        verifyNoInteractions(lifecycle, sms);
    }

    @Test
    void suppressedPhoneDoesNotReachAccountLookup() {
        when(limits.claimRecoverySlot(anyString(), eq(60))).thenReturn(0);
        service.request(PHONE, "::1");
        verifyNoInteractions(accounts, lifecycle, sms);
    }

    private UserAccount account(CareNestRole role) {
        UserAccount user = UserAccount.create("test-id", PHONE, null, "Test", role);
        ReflectionTestUtils.setField(user, "id", 1L);
        when(accounts.findByUsername(PHONE)).thenReturn(Optional.of(user));
        return user;
    }
}
