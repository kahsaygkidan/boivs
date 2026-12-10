package com.dashenbanksc.jemlasystem.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KeycloakUserInfo {

    private String sub;
    private String name;

    @JsonProperty("preferred_username")
    private String preferredUsername;

    private String email;


    @JsonProperty("email_verified")
    private Boolean emailVerified;

    @JsonProperty("given_name")
    private String givenName;

    @JsonProperty("family_name")
    private String familyName;

    @JsonProperty("realm_access")
    private Map<String, Object> realmAccess;

    @JsonProperty("resource_access")
    private Map<String, Object> resourceAccess;

    private String role;

    private String branchCode;
}
