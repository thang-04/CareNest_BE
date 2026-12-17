package com.carenest.service.account;

import com.carenest.dto.account.AuthRequests;
import com.carenest.dto.account.AuthResponses;

public interface MobileRecoveryService {
    AuthResponses.OtpRequest forgot(String identifier, String ip);

    AuthResponses.OtpRequest resend(String requestId, String ip);

    AuthResponses.ResetToken verify(String requestId, String otp);

    void reset(AuthRequests.Reset request);
}
