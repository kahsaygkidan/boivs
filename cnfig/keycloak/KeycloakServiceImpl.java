package com.dashenbanksc.jemlasystem.serviceimpl;

import com.dashenbanksc.jemlasystem.dto.KeycloakTokenResponse;
import com.dashenbanksc.jemlasystem.dto.KeycloakUserInfo;
import com.dashenbanksc.jemlasystem.exception.KeycloakException;
import com.dashenbanksc.jemlasystem.services.KeycloakService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Map;

@Service
@Slf4j
public class KeycloakServiceImpl implements KeycloakService {

    private final RestTemplate restTemplate;

    @Value("${spring.security.oauth2.client.provider.keycloak.token-uri}")
    private String tokenUri;

    @Value("${spring.security.oauth2.client.provider.keycloak.user-info-uri}")
    private String userInfoUri;

    @Value("${spring.security.oauth2.client.registration.keycloak.client-id}")
    private String clientId;

    @Value("${spring.security.oauth2.client.registration.keycloak.client-secret}")
    private String clientSecret;

    public KeycloakServiceImpl(RestTemplateBuilder restTemplateBuilder) {
        this.restTemplate = restTemplateBuilder
                .connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public KeycloakTokenResponse login(String username, String password) {
        log.info("Authenticating user with Keycloak: {}", username);

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> requestBody = new LinkedMultiValueMap<>();
            requestBody.add("grant_type", "password");
            requestBody.add("username", username);
            requestBody.add("password", password);
            requestBody.add("client_id", clientId);
            requestBody.add("client_secret", clientSecret);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(requestBody, headers);

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    tokenUri,
                    HttpMethod.POST,
                    entity,
                    new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            log.info("Keycloak token response status: {}", response.getStatusCode());

            Map<String, Object> responseBody = response.getBody();
            if (responseBody == null) {
                throw new KeycloakException("Empty authentication response", "AUTH_FAILED");
            }

            KeycloakTokenResponse tokenResponse = KeycloakTokenResponse.builder()
                    .accessToken((String) responseBody.get("access_token"))
                    .refreshToken((String) responseBody.get("refresh_token"))
                    .expiresIn((Integer) responseBody.get("expires_in"))
                    .refreshExpiresIn((Integer) responseBody.get("refresh_expires_in"))
                    .tokenType((String) responseBody.get("token_type"))
                    .sessionState((String) responseBody.get("session_state"))
                    .scope((String) responseBody.get("scope"))
                    .build();

            log.info("User authenticated successfully: {}", username);
            return tokenResponse;

        } catch (HttpClientErrorException e) {
            log.error("Keycloak authentication failed for user: {}. Status: {}", username, e.getStatusCode());
            throw new KeycloakException("Invalid username or password", "AUTH_FAILED");
        } catch (Exception e) {
            log.error("Error during Keycloak authentication", e);
            throw new KeycloakException("Failed to authenticate with Keycloak: " + e.getMessage(), "KEYCLOAK_ERROR");
        }
    }

    @Override
    public KeycloakTokenResponse refreshToken(String refreshToken) {
        log.info("Refreshing token with Keycloak");

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> requestBody = new LinkedMultiValueMap<>();
            requestBody.add("grant_type", "refresh_token");
            requestBody.add("refresh_token", refreshToken);
            requestBody.add("client_id", clientId);
            requestBody.add("client_secret", clientSecret);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(requestBody, headers);

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    tokenUri,
                    HttpMethod.POST,
                    entity,
                    new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            Map<String, Object> responseBody = response.getBody();
            if (responseBody == null) {
                throw new KeycloakException("Empty token refresh response", "REFRESH_FAILED");
            }

            KeycloakTokenResponse tokenResponse = KeycloakTokenResponse.builder()
                    .accessToken((String) responseBody.get("access_token"))
                    .refreshToken((String) responseBody.get("refresh_token"))
                    .expiresIn((Integer) responseBody.get("expires_in"))
                    .refreshExpiresIn((Integer) responseBody.get("refresh_expires_in"))
                    .tokenType((String) responseBody.get("token_type"))
                    .sessionState((String) responseBody.get("session_state"))
                    .scope((String) responseBody.get("scope"))
                    .build();

            log.info("Token refreshed successfully");
            return tokenResponse;

        } catch (Exception e) {
            log.error("Failed to refresh token", e);
            throw new KeycloakException("Failed to refresh token", "REFRESH_FAILED");
        }
    }

    @Override
    public void logout(String refreshToken) {
        log.info("Logging out from Keycloak");

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> requestBody = new LinkedMultiValueMap<>();
            requestBody.add("refresh_token", refreshToken);
            requestBody.add("client_id", clientId);
            requestBody.add("client_secret", clientSecret);

            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(requestBody, headers);

            String logoutUri = tokenUri.replace("/token", "/logout");
            restTemplate.postForEntity(logoutUri, entity, String.class);

            log.info("Logged out from Keycloak successfully");

        } catch (Exception e) {
            log.error("Failed to logout from Keycloak", e);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public KeycloakUserInfo getUserInfo(String accessToken) {
        log.info("Getting user info from Keycloak");

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            HttpEntity<?> entity = new HttpEntity<>(headers);

            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    userInfoUri,
                    HttpMethod.GET,
                    entity,
                    new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            Map<String, Object> userMap = response.getBody();
            if (userMap == null) {
                throw new KeycloakException("Empty user info response", "USER_INFO_FAILED");
            }

            KeycloakUserInfo userInfo = KeycloakUserInfo.builder()
                    .sub((String) userMap.get("sub"))
                    .name((String) userMap.get("name"))
                    .preferredUsername((String) userMap.get("preferred_username"))
                    .email((String) userMap.get("email"))
                    .emailVerified((Boolean) userMap.get("email_verified"))
                    .givenName((String) userMap.get("given_name"))
                    .familyName((String) userMap.get("family_name"))
                    .realmAccess((Map<String, Object>) userMap.get("realm_access"))
                    .resourceAccess((Map<String, Object>) userMap.get("resource_access"))
                    .build();

            log.info("User info retrieved successfully for: {}", userInfo.getPreferredUsername());
            return userInfo;

        } catch (Exception e) {
            log.error("Failed to get user info from Keycloak", e);
            throw new KeycloakException("Failed to get user info", "USER_INFO_FAILED");
        }
    }
}
