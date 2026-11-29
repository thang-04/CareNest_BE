package com.carenest.keycloak;

import jakarta.ws.rs.core.MultivaluedMap;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.authenticators.resetcred.ResetCredentialChooseUser;
import org.keycloak.models.utils.FormMessage;
import org.keycloak.util.JsonSerialization;

public final class ParentSmsChooseUser extends ResetCredentialChooseUser {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final String FORM = "carenest-parent-recovery.ftl";
    private static final String UNAVAILABLE = "Chưa thể tiếp nhận yêu cầu. Vui lòng thử lại.";
    private static final String ACCEPTED =
            "Nếu số điện thoại này thuộc tài khoản phụ huynh đang hoạt động, bạn sẽ nhận được mật khẩu tạm qua SMS.";
    private final String endpoint;
    private final String secret;

    public ParentSmsChooseUser() {
        this(System.getenv("CARENEST_RECOVERY_URL"), System.getenv("CARENEST_RECOVERY_SECRET"));
    }

    ParentSmsChooseUser(String endpoint, String secret) {
        this.endpoint = endpoint;
        this.secret = secret;
    }

    @Override
    public int order() {
        return 10;
    }

    private boolean supports(AuthenticationFlowContext context) {
        var session = context.getAuthenticationSession();
        return endpoint != null
                && !endpoint.isBlank()
                && secret != null
                && secret.length() >= 32
                && "carenest".equals(context.getRealm().getName())
                && Set.of("carenest-mobile", "carenest-pwa")
                        .contains(session.getClient().getClientId())
                && session.getAuthNote("ACTION_TOKEN_USER") == null
                && session.getAuthNote("EXISTING_USER_INFO") == null;
    }

    @Override
    public void authenticate(AuthenticationFlowContext context) {
        if (supports(context)) context.challenge(context.form().createForm(FORM));
        else super.authenticate(context);
    }

    @Override
    public void action(AuthenticationFlowContext context) {
        MultivaluedMap<String, String> fields = context.getHttpRequest().getDecodedFormParameters();
        if (!supports(context) || fields.getFirst("recoveryChannel") == null) {
            super.action(context);
            return;
        }
        if ("email".equals(fields.getFirst("recoveryChannel"))) {
            context.challenge(context.form().createPasswordReset());
            return;
        }
        String phone = fields.getFirst("phone");
        if (phone == null || phone.isBlank() || phone.length() > 40) {
            showError(context, "Vui lòng nhập số điện thoại đã đăng ký.");
            return;
        }
        try {
            var request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .header("X-CareNest-Recovery-Key", secret)
                    .header("X-CareNest-Client-IP", context.getConnection().getRemoteAddr())
                    .POST(HttpRequest.BodyPublishers.ofString(
                            JsonSerialization.writeValueAsString(Map.of("phone", phone))))
                    .build();
            int status =
                    HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 202) context.forkWithSuccessMessage(new FormMessage(null, ACCEPTED));
            else showError(context, status == 400 ? "Số điện thoại chưa đúng định dạng." : UNAVAILABLE);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            showError(context, UNAVAILABLE);
        } catch (IOException | IllegalArgumentException ex) {
            showError(context, UNAVAILABLE);
        }
    }

    private void showError(AuthenticationFlowContext context, String error) {
        context.challenge(context.form().setError(error).createForm(FORM));
    }
}
