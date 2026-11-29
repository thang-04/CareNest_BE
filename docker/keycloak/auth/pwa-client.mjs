import { validateOrigin } from './bootstrap.mjs';

export function createPwaClient(origin) {
  origin = validateOrigin(origin);
  return {
    clientId: 'carenest-pwa',
    name: 'CareNest PWA Dev',
    enabled: true,
    protocol: 'openid-connect',
    publicClient: true,
    standardFlowEnabled: true,
    implicitFlowEnabled: false,
    directAccessGrantsEnabled: false,
    serviceAccountsEnabled: false,
    redirectUris: [`${origin}/oauth/callback`],
    webOrigins: [origin],
    attributes: { 'pkce.code.challenge.method': 'S256' },
    protocolMappers: [{
      name: 'carenest-api-audience',
      protocol: 'openid-connect',
      protocolMapper: 'oidc-audience-mapper',
      consentRequired: false,
      config: {
        'included.custom.audience': 'carenest-api',
        'id.token.claim': 'false',
        'access.token.claim': 'true',
        'introspection.token.claim': 'true',
      },
    }],
  };
}
