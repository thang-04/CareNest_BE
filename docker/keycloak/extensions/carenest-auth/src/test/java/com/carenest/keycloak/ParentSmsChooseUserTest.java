package com.carenest.keycloak;

import static org.mockito.Mockito.*;

import jakarta.ws.rs.core.MultivaluedHashMap;
import org.junit.jupiter.api.Test;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.forms.login.LoginFormsProvider;

class ParentSmsChooseUserTest {
    private final AuthenticationFlowContext context = mock(AuthenticationFlowContext.class, RETURNS_DEEP_STUBS);
    private final ParentSmsChooseUser recovery = new ParentSmsChooseUser("http://localhost", "test".repeat(8));

    @Test
    void smsFormIsAvailableForBothAppClients() {
        when(context.getRealm().getName()).thenReturn("carenest");
        var form = context.form();
        for (String client : new String[] {"carenest-mobile", "carenest-pwa"}) {
            when(context.getAuthenticationSession().getClient().getClientId()).thenReturn(client);
            recovery.authenticate(context);
        }
        verify(form, times(2)).createForm("carenest-parent-recovery.ftl");
        verify(context, never()).success();
    }

    @Test
    void staffCanStillChooseTheKeycloakEmailForm() {
        when(context.getRealm().getName()).thenReturn("carenest");
        when(context.getAuthenticationSession().getClient().getClientId()).thenReturn("carenest-pwa");
        var fields = new MultivaluedHashMap<String, String>();
        fields.putSingle("recoveryChannel", "email");
        when(context.getHttpRequest().getDecodedFormParameters()).thenReturn(fields);
        LoginFormsProvider form = context.form();
        recovery.action(context);
        verify(form).createPasswordReset();
        verify(context, never()).success();
    }
}
