package com.findparty.api.dto.response.auth;

public record TokenResponse(String accessToken,
                            String tokenType,
                            long expiresIn,
                            String refreshToken,
                            long refreshExpiresIn) {

    public static TokenResponse bearer(String accessToken, long expiresIn, String refreshToken, long refreshExpiresIn) {
        return new TokenResponse(accessToken, "Bearer", expiresIn, refreshToken, refreshExpiresIn);
    }

    @Override
    public String toString() {
        return "TokenResponse[***]";
    }
}
