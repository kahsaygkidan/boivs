package com.dashenbanksc.jemlasystem.controller;

import com.dashenbanksc.jemlasystem.dto.ApiResponse;
import com.dashenbanksc.jemlasystem.dto.KeycloakLoginRequest;
import com.dashenbanksc.jemlasystem.dto.KeycloakTokenResponse;
import com.dashenbanksc.jemlasystem.dto.KeycloakUserInfo;
import com.dashenbanksc.jemlasystem.services.KeycloakService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    private final KeycloakService keycloakService;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<KeycloakTokenResponse>> login(@Valid @RequestBody KeycloakLoginRequest request) {
        log.info("Login request for user: {}", request.getUsername());

        try {
            KeycloakTokenResponse response = keycloakService.login(request.getUsername(), request.getPassword());
            log.info("Login successful for user: {}", request.getUsername());
            return ResponseEntity.ok(ApiResponse.success(response, "Login successful"));
        } catch (Exception e) {
            log.error("Login failed for user: {}", request.getUsername(), e);
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Invalid username or password", "AUTH_FAILED", 401));
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<KeycloakTokenResponse>> refreshToken(@RequestBody Map<String, String> request) {
        log.info("Token refresh request");

        String refreshToken = request.get("refreshToken");

        try {
            KeycloakTokenResponse response = keycloakService.refreshToken(refreshToken);
            log.info("Token refreshed successfully");
            return ResponseEntity.ok(ApiResponse.success(response, "Token refreshed"));
        } catch (Exception e) {
            log.error("Token refresh failed", e);
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Invalid refresh token", "REFRESH_FAILED", 401));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@RequestHeader("Authorization") String token) {
        log.info("Logout request");

        String accessToken = token.startsWith("Bearer ") ? token.substring(7) : token;

        try {
            keycloakService.logout(accessToken);
            log.info("User logged out successfully");
            return ResponseEntity.ok(ApiResponse.success(null, "Logged out successfully"));
        } catch (Exception e) {
            log.error("Logout failed", e);
            return ResponseEntity.ok(ApiResponse.success(null, "Logged out"));
        }
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<KeycloakUserInfo>> getCurrentUser(@RequestHeader("Authorization") String token) {
        log.info("Get current user request");

        String accessToken = token.startsWith("Bearer ") ? token.substring(7) : token;

        try {
            KeycloakUserInfo userInfo = keycloakService.getUserInfo(accessToken);

            String role = "USER";
            if (userInfo.getRealmAccess() != null) {
                Map<String, Object> realmAccess = userInfo.getRealmAccess();
                if (realmAccess.containsKey("roles")) {
                    @SuppressWarnings("unchecked")
                    java.util.List<String> roles = (java.util.List<String>) realmAccess.get("roles");
                    if (!roles.isEmpty()) {
                        role = roles.get(0).toUpperCase();
                    }
                }
            }

            userInfo.setRole(role);

            return ResponseEntity.ok(ApiResponse.success(userInfo, "User info retrieved"));
        } catch (Exception e) {
            log.error("Failed to get user info", e);
            return ResponseEntity.status(401)
                    .body(ApiResponse.error("Failed to get user info", "USER_INFO_FAILED", 401));
        }
    }
}
