package com.carenest.repository.account;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class AuthSchemaIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("AUTH-07: trạng thái xác thực chỉ còn ở auth_tokens, không còn bảng cũ hay tên web_auth")
    void keepsOnlyAuthTokensTable() {
        assertThat(table("auth_tokens")).isTrue();
        for (String old : java.util.List.of(
                "web_auth_sessions",
                "web_auth_challenges",
                "web_auth_rate_limits",
                "password_tokens",
                "otp_send_limits",
                "parent_activation_codes",
                "revoked_web_sessions")) assertThat(table(old)).isFalse();
        assertThat(jdbc.queryForObject(
                        "select count(*) from pg_indexes where schemaname='public' and indexname like '%web_auth%'",
                        Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace"
                                + " where n.nspname='public' and c.conname like '%web_auth%'",
                        Long.class))
                .isZero();
    }

    @Test
    @DisplayName(
            "AUTH-07: V5 xóa bảng phiên, V6 đổi tên, auth_tokens gộp lại; tài khoản, token mật khẩu, giới hạn OTP giữ nguyên")
    void upgradeFromV4PreservesRecoveryStateAndAccounts() {
        String schema = "v5_upgrade_check";
        var flyway = org.flywaydb.core.Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(schema)
                .locations("classpath:db/migration");
        flyway.target("4").load().migrate();
        jdbc.update("insert into " + schema
                + ".user_accounts(keycloak_user_id,username,full_name) values ('kc-v5','v5.user','Demo')");
        Long userId =
                jdbc.queryForObject("select id from " + schema + ".user_accounts where username='v5.user'", Long.class);
        jdbc.update(
                "insert into " + schema
                        + ".web_auth_sessions(token_hash,user_id,keycloak_user_id,access_cipher,refresh_cipher,"
                        + "access_expires_at,created_at,expires_at,idle_expires_at,remember) values (?,?,'kc-v5','a','r',now(),now(),"
                        + "now()+interval '10 hours',now()+interval '30 minutes',true)",
                "a".repeat(64),
                userId);
        jdbc.update(
                "insert into " + schema
                        + ".web_auth_challenges(token_hash,purpose,lookup_hash,otp_hmac,created_at,expires_at,"
                        + "resend_available_at,attempts) values (?, 'OTP', ?, ?, now(), now()+interval '5 minutes', now(), 0)",
                "b".repeat(64),
                "c".repeat(64),
                "d".repeat(64));
        jdbc.update(
                "insert into " + schema
                        + ".web_auth_rate_limits(bucket_hash,used,expires_at) values (?,2,now()+interval '1 minute')",
                "e".repeat(64));
        flyway.target("latest").load().migrate();
        assertThat(jdbc.queryForObject(
                        "select count(*) from information_schema.tables where table_schema=? and table_name='web_auth_sessions'",
                        Long.class,
                        schema))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from pg_indexes where schemaname=? and indexname='idx_web_auth_challenges_lookup'",
                        Long.class,
                        schema))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from " + schema + ".user_accounts", Long.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "select lookup_hash from " + schema + ".auth_tokens where kind='PASSWORD' and token_key=?",
                        String.class,
                        "b".repeat(64)))
                .isEqualTo("c".repeat(64));
        assertThat(jdbc.queryForObject(
                        "select attempts from " + schema + ".auth_tokens where kind='OTP_LIMIT' and token_key=?",
                        Integer.class,
                        "e".repeat(64)))
                .isEqualTo(2);
        jdbc.execute("drop schema " + schema + " cascade");
    }

    private boolean table(String name) {
        return jdbc.queryForObject(
                        "select count(*) from information_schema.tables where table_schema='public' and table_name=?",
                        Long.class,
                        name)
                == 1;
    }

    @Test
    void recoveryDecoyCanExistWithoutAccountButPasswordCapabilityCannot() {
        assertThatNoException().isThrownBy(() -> jdbc.update("""
            insert into auth_tokens(token_key,kind,purpose,lookup_hash,secret_hash,created_at,expires_at,resend_available_at,attempts)
            values (?, 'PASSWORD', 'OTP', ?, ?, now(), now()+interval '5 minutes', now()+interval '60 seconds', 0)
            """, "a".repeat(64), "b".repeat(64), "c".repeat(64)));
        assertThatThrownBy(() -> jdbc.update("""
            insert into auth_tokens(token_key,kind,purpose,created_at,expires_at,attempts)
            values (?, 'PASSWORD', 'RESET', now(), now()+interval '10 minutes', 0)
            """, "d".repeat(64)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        jdbc.update("delete from auth_tokens where kind='PASSWORD'");
    }

    @Test
    void rateLimitClaimIsAtomicAndNeverExceedsItsBudget() {
        assertThatNoException().isThrownBy(() -> {
            for (int index = 0; index < 8; index++) jdbc.update("""
                insert into auth_tokens(token_key,kind,attempts,expires_at) values (?,'OTP_LIMIT',1,now()+interval '1 minute')
                on conflict(token_key) do update set attempts=auth_tokens.attempts+1
                where auth_tokens.kind='OTP_LIMIT' and auth_tokens.attempts<5
                """, "e".repeat(64));
            assertThat(jdbc.queryForObject(
                            "select attempts from auth_tokens where kind='OTP_LIMIT' and token_key=?",
                            Integer.class,
                            "e".repeat(64)))
                    .isEqualTo(5);
        });
        jdbc.update("delete from auth_tokens where kind='OTP_LIMIT'");
    }

    @Test
    @DisplayName("AUTH-18/AUTH-28: mã kích hoạt khóa theo id tài khoản; phiên thu hồi phải có lý do hợp lệ")
    void activationAndRevokedSessionRowsAreConstrained() {
        Long userId = jdbc.queryForObject(
                "insert into user_accounts(keycloak_user_id,username,full_name) values ('kc-act','act.user','Demo')"
                        + " returning id",
                Long.class);
        assertThatNoException().isThrownBy(() -> jdbc.update("""
            insert into auth_tokens(token_key,kind,user_id,secret_hash,sent_at,expires_at)
            values (?, 'ACTIVATION', ?, ?, now(), now()+interval '72 hours')
            """, userId.toString(), userId, "a".repeat(64)));
        assertThatThrownBy(() -> jdbc.update("""
            insert into auth_tokens(token_key,kind,user_id,secret_hash,sent_at,expires_at)
            values ('other', 'ACTIVATION', ?, ?, now(), now()+interval '72 hours')
            """, userId, "a".repeat(64)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
            insert into auth_tokens(token_key,kind,purpose,keycloak_user_id,expires_at)
            values ('sid-1', 'REVOKED_SESSION', 'OTHER', 'kc-act', now()+interval '5 minutes')
            """))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        jdbc.update("delete from user_accounts where id=?", userId);
        assertThat(jdbc.queryForObject("select count(*) from auth_tokens where user_id=?", Long.class, userId))
                .isZero();
    }
}
