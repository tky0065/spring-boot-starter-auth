package com.enokdev.spring_boot_starter_auth.oauth2;

import java.util.Map;

public class GoogleOAuth2UserInfo extends OAuth2UserInfo {

    public GoogleOAuth2UserInfo(Map<String, Object> attributes) {
        super(attributes);
    }

    @Override
    public String getId() {
        return (String) attributes.get("sub");
    }

    @Override
    public String getName() {
        return (String) attributes.get("name");
    }

    @Override
    public String getEmail() {
        return (String) attributes.get("email");
    }

    /** Claim OpenID Connect {@code email_verified} (booléen, ou chaîne selon l'endpoint). */
    @Override
    public boolean isEmailVerified() {
        Object verified = attributes.get("email_verified");
        return Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(String.valueOf(verified));
    }

    @Override
    public String getImageUrl() {
        return (String) attributes.get("picture");
    }
}
