package com.carenest.repository.account;

import com.carenest.entity.account.OtpSendLimit;
import java.time.Instant;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface OtpSendLimitRepository extends JpaRepository<OtpSendLimit, String> {
    // Một slot được cấp lại đúng sau thời gian chờ, kể cả khi job dọn rác chưa chạy.
    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query(value = """
        insert into auth_tokens(token_key,kind,attempts,expires_at)
        values (:hash,'OTP_LIMIT',1,statement_timestamp() + :seconds * interval '1 second')
        on conflict(token_key) do update set attempts=1, expires_at=excluded.expires_at
        where auth_tokens.kind='OTP_LIMIT' and auth_tokens.expires_at <= statement_timestamp()
        """, nativeQuery = true)
    int claimRecoverySlot(@Param("hash") String hash, @Param("seconds") int seconds);

    @Modifying
    @Query(value = """
        insert into auth_tokens(token_key,kind,attempts,expires_at) values (:hash,'OTP_LIMIT',1,:expiry)
        on conflict(token_key) do update set attempts=auth_tokens.attempts+1
        where auth_tokens.kind='OTP_LIMIT' and auth_tokens.attempts<:budget
        """, nativeQuery = true)
    int take(@Param("hash") String hash, @Param("expiry") Instant expiry, @Param("budget") int budget);

    @Modifying
    @Query("delete from OtpSendLimit r where r.expiresAt<:now")
    int deleteExpired(@Param("now") Instant now);
}
