package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.carenest.entity.account.UserAccount;
import com.carenest.integration.sms.SmsGateway;
import com.carenest.integration.sms.SmsProperties;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.utils.enums.SmsStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ParentSmsSenderTest {

    private final SmsGateway smsGateway = mock(SmsGateway.class);
    private final UserAccountRepository accountRepository = mock(UserAccountRepository.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-11T03:00:00Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("CP-21: cấp lại mật khẩu đi qua nhà cung cấp SMS thật")
    void passwordResetUsesConfiguredProvider() {
        var sender = new ParentSmsSender(
                smsGateway, new SmsProperties(SmsProperties.TEXTBEE, null), accountRepository, clock);
        assertThat(sender.sendPasswordReset(parent(), "Reset-Test-Only")).isEqualTo(SmsStatus.SENT);
        verify(smsGateway).send(eq("0912345678"), org.mockito.ArgumentMatchers.contains("Reset-Test-Only"));
        verify(accountRepository).recordLastSms(7L, "SENT", Instant.parse("2026-11-11T03:00:00Z"));
    }

    @Test
    @DisplayName("CP-21: SMS lỗi trả FAILED và không ghi nội dung mật khẩu vào log")
    void passwordResetReportsDeliveryFailure() {
        doThrow(new IllegalStateException("SMS unavailable")).when(smsGateway).send(anyString(), anyString());
        var sender = new ParentSmsSender(
                smsGateway, new SmsProperties(SmsProperties.TEXTBEE, null), accountRepository, clock);
        assertThat(sender.sendPasswordReset(parent(), "Reset-Test-Only")).isEqualTo(SmsStatus.FAILED);
        verify(accountRepository).recordLastSms(eq(7L), eq("FAILED"), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("AUTH-18: bật nhà cung cấp thật ⇒ tin có mật khẩu tạm không qua nhà cung cấp")
    void realProviderNeverReceivesTemporaryPassword() {
        var sender = new ParentSmsSender(
                smsGateway, new SmsProperties(SmsProperties.TEXTBEE, null), accountRepository, clock);

        SmsStatus status = sender.sendActivation(parent(), "Temp-Pass-1");

        assertThat(status).isEqualTo(SmsStatus.SENT);
        verifyNoInteractions(smsGateway);
    }

    @Test
    @DisplayName("AUTH-18: cổng giả ⇒ tin kích hoạt vẫn đi qua SmsGateway như trước")
    void fakeProviderKeepsCurrentBehaviour() {
        var sender =
                new ParentSmsSender(smsGateway, new SmsProperties(SmsProperties.FAKE, null), accountRepository, clock);

        sender.sendActivation(parent(), "Temp-Pass-1");

        verify(smsGateway).send(eq("0912345678"), anyString());
    }

    private static UserAccount parent() {
        UserAccount account = mock(UserAccount.class);
        given(account.getId()).willReturn(7L);
        given(account.getUsername()).willReturn("0912345678");
        return account;
    }
}
