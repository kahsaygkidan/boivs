package com.dashenbanksc.jemlasystem.services;

import com.dashenbanksc.jemlasystem.dto.KeycloakTokenResponse;
import com.dashenbanksc.jemlasystem.dto.KeycloakUserInfo;

public interface KeycloakService {

    KeycloakTokenResponse login(String username, String password);

    KeycloakTokenResponse refreshToken(String refreshToken);

    void logout(String refreshToken);

    KeycloakUserInfo getUserInfo(String accessToken);
}
