package com.enokdev.spring_boot_starter_auth.oauth2;

import java.util.Map;

public abstract class OAuth2UserInfo {
    protected Map<String, Object> attributes;

    public OAuth2UserInfo(Map<String, Object> attributes) {
        this.attributes = attributes;
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public abstract String getId();

    public abstract String getName();

    public abstract String getEmail();

    public abstract String getImageUrl();

    /**
     * {@code true} seulement si le fournisseur atteste que l'e-mail est vérifié.
     */
    public boolean isEmailVerified() {
        return false;
    }
}
