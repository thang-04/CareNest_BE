package com.carenest.service.account;

import com.carenest.dto.account.MobileAuthRequests;
import com.carenest.dto.account.MobileAuthResponses;

public interface MobileAuthService {
    MobileAuthResponses.Session login(MobileAuthRequests.Login request);

    MobileAuthResponses.Session refresh(MobileAuthRequests.Refresh request);

    void logout(MobileAuthRequests.Refresh request);

    void setup(MobileAuthRequests.Setup request);
}
