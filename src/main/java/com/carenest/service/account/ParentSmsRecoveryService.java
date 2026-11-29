package com.carenest.service.account;

public interface ParentSmsRecoveryService {
    void request(String phone, String clientIp);
}
