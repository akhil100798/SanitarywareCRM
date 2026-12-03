package com.sanitaryware.crm.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class AuthResponse {
    private String token;
    private String type = "Bearer";
    private Long id;
    private String username;
    private String email;
    private String fullName;
    private String phoneNumber;
    private String role;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String refreshToken;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean requiresTwoFactor;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String challengeToken;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Boolean totpEnabled;

    public AuthResponse(String token, Long id, String username, String email, String fullName, String phoneNumber, String role) {
        this.token = token;
        this.id = id;
        this.username = username;
        this.email = email;
        this.fullName = fullName;
        this.phoneNumber = phoneNumber;
        this.role = role;
    }

    public static AuthResponse twoFactorChallenge(String challengeToken, UserSummary summary) {
        AuthResponse res = new AuthResponse(null, summary.id(), summary.username(), summary.email(),
                summary.fullName(), summary.phoneNumber(), summary.role());
        res.setType(null);
        res.setRequiresTwoFactor(true);
        res.setChallengeToken(challengeToken);
        res.setTotpEnabled(true);
        return res;
    }

    public record UserSummary(Long id, String username, String email, String fullName, String phoneNumber, String role) {}
}
