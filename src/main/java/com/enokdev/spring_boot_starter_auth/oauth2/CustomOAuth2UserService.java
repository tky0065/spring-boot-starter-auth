package com.enokdev.spring_boot_starter_auth.oauth2;

import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.EmailAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.util.StringUtils;

import java.util.*;

@RequiredArgsConstructor
@Slf4j
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final UserRepository userRepository;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);

        try {
            return processOAuth2User(userRequest, oAuth2User);
        } catch (AuthenticationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InternalAuthenticationServiceException(ex.getMessage(), ex.getCause());
        }
    }

    private OAuth2User processOAuth2User(OAuth2UserRequest userRequest, OAuth2User oAuth2User) {
        OAuth2UserInfo oAuth2UserInfo = OAuth2UserInfoFactory.getOAuth2UserInfo(
                userRequest.getClientRegistration().getRegistrationId(),
                oAuth2User.getAttributes());

        if (!StringUtils.hasText(oAuth2UserInfo.getEmail())) {
            throw new OAuth2AuthenticationException("Email not found from OAuth2 provider");
        }

        Optional<AuthUser> userOptional = userRepository.findByEmail(oAuth2UserInfo.getEmail());
        AuthUser user;

        if (userOptional.isPresent()) {
            user = userOptional.get();
            if (user.getProvider() != AuthProvider.valueOf(userRequest.getClientRegistration().getRegistrationId().toUpperCase())) {
                throw new EmailAlreadyExistsException("Vous êtes déjà inscrit avec " + user.getProvider() +
                        ". Veuillez utiliser votre compte " + user.getProvider() + " pour vous connecter.");
            }
            user = updateExistingUser(user, oAuth2UserInfo);
        } else {
            user = registerNewUser(userRequest, oAuth2UserInfo);
        }

        return OAuth2UserPrincipal.create(user, oAuth2User.getAttributes());
    }

    private AuthUser registerNewUser(OAuth2UserRequest userRequest, OAuth2UserInfo oAuth2UserInfo) {
        AuthUser user = new AuthUser();

        user.setProvider(AuthProvider.valueOf(userRequest.getClientRegistration().getRegistrationId().toUpperCase()));
        user.setProviderId(oAuth2UserInfo.getId());
        // Sujet des access tokens et clé du filtre JWT : l'e-mail, unique, sert d'identifiant.
        user.setUsername(oAuth2UserInfo.getEmail());
        user.setName(oAuth2UserInfo.getName());
        user.setEmail(oAuth2UserInfo.getEmail());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        user.setEnabled(true);
        user.setEmailVerified(true);
        user.setRoles(Set.of("USER"));

        return userRepository.save(user);
    }

    private AuthUser updateExistingUser(AuthUser user, OAuth2UserInfo oAuth2UserInfo) {
        if (!StringUtils.hasText(user.getUsername())) {
            // Comptes OAuth2 créés en 1.x sans identifiant : leurs access tokens n'auraient pas de sujet.
            user.setUsername(user.getEmail());
        }
        user.setName(oAuth2UserInfo.getName());
        user.setImageUrl(oAuth2UserInfo.getImageUrl());
        return userRepository.save(user);
    }
}
