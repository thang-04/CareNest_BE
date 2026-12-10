package com.carenest.service.account.impl;

import com.carenest.config.ParentRecoveryProperties;
import com.carenest.exception.GlobalException;
import com.carenest.repository.account.OtpSendLimitRepository;
import com.carenest.repository.account.ParentActivationCodeRepository;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.service.account.ParentSmsRecoveryService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.PhoneNumbers;
import com.carenest.utils.enums.CareNestRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ParentSmsRecoveryServiceImpl implements ParentSmsRecoveryService {
    private final UserAccountRepository accounts;
    private final ParentActivationCodeRepository activationCodes;
    private final OtpSendLimitRepository limits;
    private final AccountLifecycleOperations lifecycle;
    private final TemporaryPasswordGenerator passwords;
    private final ParentSmsSender sms;

    private final ParentRecoveryProperties properties;

    @Override
    public void request(String input, String clientIp) {
        if (clientIp.isBlank() || clientIp.length() > 64) throw GlobalException.of(ApiCode.MALFORMED_REQUEST);
        String phone = PhoneNumbers.normalize(input).orElseThrow(() -> GlobalException.of(ApiCode.MALFORMED_REQUEST));
        if (!claim("ip:" + clientIp, 20, 1800)
                || !claim("cooldown:" + phone, 1, 60)
                || !claim("phone:" + phone, 3, 1800)) return;

        accounts.findByUsername(phone)
                .filter(account -> account.isActive() && account.getPrimaryRole() == CareNestRole.PARENT)
                .filter(account -> activationCodes
                        .findByUserId(account.getId())
                        .filter(code -> code.getActivatedAt() == null)
                        .isEmpty())
                .ifPresent(account -> {
                    String temporary = passwords.generate();
                    lifecycle.resetTemporaryPassword("[ParentSmsRecovery]", account, temporary);
                    sms.sendPasswordReset(account, temporary);
                });
    }

    private boolean claim(String bucket, int capacity, int seconds) {
        for (int slot = 0; slot < capacity; slot++) {
            if (limits.claimRecoverySlot(properties.bucketHash(bucket, slot), seconds) == 1) return true;
        }
        return false;
    }
}
