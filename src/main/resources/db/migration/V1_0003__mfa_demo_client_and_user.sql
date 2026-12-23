-- Demo data for the MFA flow (/mfa page and /api/v1/mfa). Additive only.
-- Client "mfa-client" (secret: secret) requires one OTP factor, chosen from SMS_OTP or EMAIL_OTP: mfa.required=1 is 2FA, 2 would be MFA.
-- User "MfaUser" (password: password) is the user to sign in with. Codes are only logged unless an OtpSender is configured.

INSERT IGNORE INTO oauth2_authorization_server.users(first_name, last_name, phone_number, email, username, password,
                                                     account_non_expired, account_non_locked, credentials_non_expired,
                                                     enabled)
VALUES ('Mfa', 'User', '90123456783', 'mfa@user.com', 'MfaUser',
        '$2a$10$Vs0szjjJRXdIIdik/Kpg/eE7eXo97vA.vHW0PF9bLaGvEyyO2IuY6', true, true, true, true);

INSERT INTO oauth2_authorization_server.users_authorities(users_id, authorities_id)
SELECT u.id, a.id
FROM oauth2_authorization_server.users u
         JOIN oauth2_authorization_server.authorities a ON a.authority = 'ROLE_USER'
WHERE u.username = 'MfaUser'
  AND NOT EXISTS (SELECT 1
                  FROM oauth2_authorization_server.users_authorities ua
                  WHERE ua.users_id = u.id
                    AND ua.authorities_id = a.id);

INSERT IGNORE INTO oauth2_authorization_server.client(id, authorization_grant_types, client_authentication_methods,
                                                      client_id, client_id_issued_at, client_name, client_secret,
                                                      client_secret_expires_at, client_settings, redirect_uris, scopes,
                                                      token_settings)
VALUES ('3f5c1d7e-8a42-4b1e-9c55-2f0d6a1b7e90',
        'refresh_token,client_credentials,authorization_code',
        'client_secret_basic', 'mfa-client', null, '3f5c1d7e-8a42-4b1e-9c55-2f0d6a1b7e90',
        '$2a$10$lcGI9Fp6GLfk7wjyOK0VqORQqMtsQRoC3J7i/V023SgQv9JZLZ01K', null,
        '{"@class":"java.util.Collections$UnmodifiableMap","settings.client.require-proof-key":true,"settings.client.require-authorization-consent":true,"mfa.factors":"SMS_OTP,EMAIL_OTP","mfa.required":1}',
        'https://insomnia,http://127.0.0.1:8080/login/oauth2/code/mfa-client',
        'read,write,openid,profile',
        '{"@class":"java.util.Collections$UnmodifiableMap","settings.token.reuse-refresh-tokens":true,"settings.token.id-token-signature-algorithm":["org.springframework.security.oauth2.jose.jws.SignatureAlgorithm","RS256"],"settings.token.access-token-time-to-live":["java.time.Duration",86400.000000000],"settings.token.access-token-format":{"@class":"org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat","value":"self-contained"},"settings.token.refresh-token-time-to-live":["java.time.Duration",3600.000000000],"settings.token.authorization-code-time-to-live":["java.time.Duration",300.000000000],"settings.token.device-code-time-to-live":["java.time.Duration",300.000000000],"settings.token.x509-certificate-bound-access-tokens":false}');
