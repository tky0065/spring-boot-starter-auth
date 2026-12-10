package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.api.IAuthService;
import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.config.IPUtils;
import com.enokdev.spring_boot_starter_auth.dtos.AuthResponse;
import com.enokdev.spring_boot_starter_auth.dtos.LoginRequest;
import com.enokdev.spring_boot_starter_auth.dtos.RegisterRequest;
import com.enokdev.spring_boot_starter_auth.dtos.AuthUserDTO;
import com.enokdev.spring_boot_starter_auth.dtos.UserProfileUpdateDto;
import com.enokdev.spring_boot_starter_auth.oauth2.AuthProvider;
import com.enokdev.spring_boot_starter_auth.entities.LoginHistory;
import com.enokdev.spring_boot_starter_auth.entities.AuthUser;
import com.enokdev.spring_boot_starter_auth.exeption.AccessTokenIssuanceException;
import com.enokdev.spring_boot_starter_auth.exeption.EmailAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.exeption.EmailNotVerifiedException;
import com.enokdev.spring_boot_starter_auth.exeption.InvalidRefreshTokenException;
import com.enokdev.spring_boot_starter_auth.exeption.InvalidTokenException;
import com.enokdev.spring_boot_starter_auth.exeption.TokenExpiredException;
import com.enokdev.spring_boot_starter_auth.exeption.UserNotFoundException;
import com.enokdev.spring_boot_starter_auth.exeption.UsernameAlreadyExistsException;
import com.enokdev.spring_boot_starter_auth.repositories.LoginHistoryRepository;
import com.enokdev.spring_boot_starter_auth.repositories.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;


// Implémentation
@Slf4j
public class AuthService implements IAuthService {

    private static final int MAX_FAILED_ATTEMPTS = 3;
    private static final long LOCK_TIME_DURATION = 24; // en heures
    private static final String FAILURE_BAD_CREDENTIALS = "BAD_CREDENTIALS";
    private static final String FAILURE_ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    private static final String FAILURE_ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    private static final String FAILURE_EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED";
    /** Rôle par défaut de tout nouveau compte, local ou OAuth2 ({@code hasRole("USER")}). */
    private static final String DEFAULT_ROLE = "ROLE_USER";
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    private  final LoginHistoryRepository loginHistoryRepository;
    private final IEmailService emailService;


    private  final IPUtils ipUtils;
    private final RefreshTokenService refreshTokenService;
    private final boolean requireEmailVerification;

    /**
     * Confirmation d'e-mail exigée (défaut de {@code registration.require-email-verification}).
     */
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, AuthenticationManager authenticationManager, LoginHistoryRepository loginHistoryRepository, IEmailService emailService, IPUtils ipUtils,
                       RefreshTokenService refreshTokenService
    ) {
        this(userRepository, passwordEncoder, jwtService, authenticationManager, loginHistoryRepository, emailService,
                ipUtils, refreshTokenService, true);
    }

    /**
     * @param requireEmailVerification un compte local dont l'e-mail n'est pas confirmé ne peut ni se connecter ni
     *                                 faire de refresh ({@code registration.require-email-verification})
     */
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, AuthenticationManager authenticationManager, LoginHistoryRepository loginHistoryRepository, IEmailService emailService, IPUtils ipUtils,
                       RefreshTokenService refreshTokenService, boolean requireEmailVerification
    ) {
        this.requireEmailVerification = requireEmailVerification;
        this.refreshTokenService = refreshTokenService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.loginHistoryRepository = loginHistoryRepository;
        this.emailService = emailService;
        this.ipUtils = ipUtils;
    }




    /**
     * Le mot de passe est vérifié avant l'état du compte : un compte inactif, verrouillé ou dont l'e-mail n'est pas
     * confirmé n'est signalé ({@link DisabledException} / {@link LockedException} / {@link EmailNotVerifiedException},
     * 403) qu'avec le bon mot de passe. Sinon, comme pour un
     * utilisateur inconnu, {@link BadCredentialsException} (401) : la réponse ne révèle ni l'existence ni l'état
     * du compte. Toute autre erreur est propagée (500 générique côté contrôleur).
     */
    @Override
    public AuthResponse login(LoginRequest request) {
        AuthUser user = userRepository.findByUsername(request.getUsername()).orElse(null);

        // Un verrouillage échu est levé avant la tentative, pour que ce mot de passe compte normalement.
        if (user != null && !user.isAccountNonLocked()) {
            unlockWhenTimeExpired(user);
        }

        Authentication authentication;
        try {
            // Aussi pour un utilisateur inconnu : le DaoAuthenticationProvider le masque en
            // BadCredentialsException et égalise le temps de réponse.
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
        } catch (AuthenticationException e) {
            if (user != null) {
                recordFailedLogin(user, FAILURE_BAD_CREDENTIALS);
            }
            throw new BadCredentialsException("Invalid username or password");
        }

        if (user == null) {
            // Authentifié par un provider de l'hôte sans utilisateur du starter : rien à émettre.
            throw new BadCredentialsException("Invalid username or password");
        }
        if (!user.isEnabled()) {
            log.warn("Login attempt for inactive account: {}", request.getUsername());
            recordFailedLogin(user, FAILURE_ACCOUNT_DISABLED);
            throw new DisabledException("Account is not activated");
        }
        if (!user.isAccountNonLocked()) {
            log.warn("Login attempt for locked account: {}", request.getUsername());
            recordFailedLogin(user, FAILURE_ACCOUNT_LOCKED);
            throw new LockedException("Account is locked");
        }
        if (awaitsEmailVerification(user)) {
            log.warn("Login attempt with unverified email: {}", request.getUsername());
            recordFailedLogin(user, FAILURE_EMAIL_NOT_VERIFIED);
            throw new EmailNotVerifiedException("Email not verified");
        }

        // Émettre l'access token d'abord : si un JwtClaimsCustomizer échoue, rien n'est enregistré
        // (ni succès de connexion, ni lignée ouverte, ni contexte de sécurité).
        String accessToken = jwtService.generateToken(user);

        SecurityContextHolder.getContext().setAuthentication(authentication);
        recordLoginAttempt(user.getEmail(), true);

        // Ouvrir une lignée : access token + refresh token
        return tokenPair(user, accessToken, refreshTokenService.open(user));
    }

    /**
     * Rotation et émission de l'access token dans une seule transaction : si l'émission échoue
     * ({@link AccessTokenIssuanceException}), la rotation est annulée et le refresh token présenté reste valide.
     * Les rejets ({@link InvalidRefreshTokenException}) ne l'annulent pas : une révocation pour réutilisation
     * reste acquise (ADR-0001).
     */
    @Override
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResponse refresh(String refreshToken) {
        RefreshTokenService.IssuedRefreshToken issued = refreshTokenService.rotate(refreshToken, this::mayRefresh);
        return tokenPair(issued.user(), jwtService.generateToken(issued.user()), issued);
    }

    /**
     * Un utilisateur désactivé, verrouillé ou dont l'e-mail n'est pas confirmé ne fait pas de refresh ; un
     * verrouillage échu est levé comme au login.
     */
    private boolean mayRefresh(AuthUser user) {
        if (!user.isEnabled() || awaitsEmailVerification(user)) {
            return false;
        }
        if (!user.isAccountNonLocked()) {
            unlockWhenTimeExpired(user);
        }
        return user.isAccountNonLocked();
    }

    /**
     * Seuls les comptes locaux confirment leur e-mail : un compte OAuth2 (GitHub n'atteste pas l'e-mail, Google est
     * refusé s'il ne l'atteste pas) n'est pas concerné.
     */
    private boolean awaitsEmailVerification(AuthUser user) {
        return requireEmailVerification && user.isLocal() && !user.isEmailVerified();
    }

    private AuthResponse tokenPair(AuthUser user, String accessToken,
                                   RefreshTokenService.IssuedRefreshToken refreshToken) {
        return AuthResponse.builder()
                .token(accessToken)
                .refreshToken(refreshToken.value())
                .expiresIn(jwtService.getAccessTokenTtl().toSeconds())
                .refreshExpiresIn(refreshTokenService.getRefreshTokenTtl().toSeconds())
                .type("Bearer")
                .id(user.getId())
                .username(user.getUsername())
                .roles(user.getRoles())
                .build();
    }

    @Override
    public AuthUserDTO getCurrentUser() {
        try {
            // Récupérer l'authentification courante
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

            // Vérifier si l'authentification existe
            if (authentication == null) {
                log.error("No authentication found in SecurityContext");
                throw new UserNotFoundException("No authentication found");

            }


            // Tenter de trouver l'utilisateur par username ET email
            AuthUser user = userRepository.findByUsernameOrEmail(authentication.getName(), authentication.getName())
                    .orElseThrow(() -> {
                        log.error("User not found for authenticated username/email: {}", authentication.getName());
                        return new UserNotFoundException("User not found for authenticated session");
                    });

            log.info("Successfully retrieved current user: {}", user.getUsername());

            return AuthUserDTO.builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .email(user.getEmail())
                    .roles(user.getRoles())
                    .firstName(user.getFirstName())
                    .lastName(user.getLastName())
                    .enabled(user.isEnabled())
                    .accountNonLocked(user.isAccountNonLocked())
                    .lastLogin(user.getLastLogin())
                    .build();

        } catch (UserNotFoundException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error getting current user", e);
            throw new RuntimeException("Error retrieving current user information", e);
        }
    }



    @Override
    public void logout(String refreshToken) {
        refreshTokenService.revokeLineageOf(refreshToken, getCurrentUser().getId());
        SecurityContextHolder.clearContext();
    }
    /**
     * Une seule transaction : si l'émission de l'access token (un {@code JwtClaimsCustomizer} qui échoue,
     * {@link AccessTokenIssuanceException}) ou l'envoi de l'e-mail de confirmation échoue, le compte n'est pas créé.
     * L'access token est émis avant l'envoi de l'e-mail ; tant que l'e-mail doit être confirmé, aucun n'est émis
     * (les customizers ne sont pas appelés).
     *
     * @throws EmailAlreadyExistsException    e-mail déjà inscrit (400)
     * @throws UsernameAlreadyExistsException identifiant déjà pris (400)
     */
    @Override
    @Transactional
    public AuthResponse register(RegisterRequest registrationDto) {
        log.debug("Starting registration process for email: {}", registrationDto.getEmail());

        if (userRepository.findByEmail(registrationDto.getEmail()).isPresent()) {
            log.warn("Registration attempt with existing email: {}", registrationDto.getEmail());
            throw new EmailAlreadyExistsException("Email already registered");
        }
        if (userRepository.existsByUsername(registrationDto.getUsername())) {
            log.warn("Registration attempt with existing username: {}", registrationDto.getUsername());
            throw new UsernameAlreadyExistsException("Username already taken");
        }

        AuthUser user = new AuthUser();
        user.setEmail(registrationDto.getEmail());
        user.setUsername(registrationDto.getUsername());
        user.setPassword(passwordEncoder.encode(registrationDto.getPassword()));
        user.setFirstName(registrationDto.getFirstName());
        user.setLastName(registrationDto.getLastName());
        user.setProvider(AuthProvider.LOCAL);
        user.setEnabled(true);
        user.setEmailVerified(false);
        user.setCreatedAt(LocalDateTime.now());
        Set<String> roles = new HashSet<>();
        roles.add(DEFAULT_ROLE);
        user.setRoles(roles);
        String confirmationToken = generateToken();
        user.setEmailConfirmationToken(confirmationToken);

        AuthUser savedUser = userRepository.save(user);

        // Pas d'access token tant que l'e-mail doit être confirmé : le compte ne peut pas encore se connecter.
        // Sinon, l'émettre avant l'envoi de l'e-mail : un échec annule l'inscription sans e-mail envoyé.
        String jwtToken = awaitsEmailVerification(savedUser) ? null : jwtService.generateToken(savedUser);

        if (jwtToken == null) {
            // Le compte n'est utilisable qu'une fois l'e-mail confirmé : sans e-mail, pas d'inscription.
            emailService.sendConfirmationEmail(savedUser.getEmail(), confirmationToken);
        } else {
            // Confirmation facultative : une panne d'e-mail ne doit pas bloquer les inscriptions.
            try {
                emailService.sendConfirmationEmail(savedUser.getEmail(), confirmationToken);
            } catch (RuntimeException e) {
                log.error("Confirmation email could not be sent to user {}; registration kept", savedUser.getId(), e);
            }
        }
        log.info("User registered successfully: {}", savedUser.getEmail());

        return AuthResponse.builder()
                .token(jwtToken)
                .type("Bearer")
                .id(savedUser.getId())
                .username(savedUser.getUsername())
                .roles(savedUser.getRoles())
                .email(savedUser.getEmail())
                .firstName(savedUser.getFirstName())
                .lastName(savedUser.getLastName())
                .build();
    }

    public void confirmEmail(String token) {
        AuthUser user = userRepository.findByEmailConfirmationToken(token)
                .orElseThrow(() -> new InvalidTokenException("Invalid confirmation token"));

        // `enabled` reste l'interrupteur administrateur : confirmer l'e-mail ne réactive pas un compte désactivé.
        user.setEmailVerified(true);
        user.setEmailConfirmationToken(null);
        userRepository.save(user);
    }

    /**
     * Ne révèle jamais si un compte existe : aucune exception pour un e-mail inconnu, un compte OAuth2, un compte
     * désactivé ou un échec d'envoi (journalisé). Le token et l'e-mail ne concernent qu'un compte local actif.
     */
    public void initiatePasswordReset(String email) {
        AuthUser user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            log.debug("Password reset requested for an unknown email; nothing sent");
            return;
        }
        if (user.getProvider() != null && user.getProvider() != AuthProvider.LOCAL) {
            // Compte OAuth2 : pas de mot de passe local, lui en créer un ouvrirait un second moyen de connexion.
            log.debug("Password reset requested for OAuth2 account {} ({}); nothing sent", user.getId(), user.getProvider());
            return;
        }
        if (!user.isEnabled()) {
            log.debug("Password reset requested for disabled account {}; nothing sent", user.getId());
            return;
        }

        String resetToken = generateToken();
        user.setResetToken(resetToken);
        user.setResetTokenExpiry(LocalDateTime.now().plusHours(24));

        userRepository.save(user);
        try {
            emailService.sendPasswordResetEmail(user.getEmail(), resetToken);
        } catch (RuntimeException e) {
            // Même réponse qu'en cas de succès : un échec visible révélerait l'existence du compte.
            log.error("Failed to send password reset email for account {}", user.getId(), e);
        }
    }

    public void resetPassword(String token, String newPassword) {
        AuthUser user = userRepository.findByResetToken(token)
                .orElseThrow(() -> new InvalidTokenException("Invalid reset token"));

        if (user.getResetTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new TokenExpiredException("Reset token has expired");
        }

        // Révoquer d'abord : un échec ensuite oblige seulement à se reconnecter, jamais l'inverse.
        refreshTokenService.revokeAllLineages(user);

        user.setPassword(passwordEncoder.encode(newPassword));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);

        userRepository.save(user);
    }
    @Override

    public AuthUser updateProfile(Long userId, UserProfileUpdateDto updateDto) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        if (updateDto.getFirstName() != null) {
            user.setFirstName(updateDto.getFirstName());
        }
        if (updateDto.getLastName() != null) {
            user.setLastName(updateDto.getLastName());
        }

        userRepository.save(user);
        return user;
    }
    @Override
    public void recordLoginAttempt(String email, boolean success) {
        AuthUser user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found"));
        if (success) {
            saveHistory(user, true, null);
            user.setFailedAttempts(0);
            userRepository.save(user);
        } else {
            recordFailedLogin(user, FAILURE_BAD_CREDENTIALS);
        }
    }

    /**
     * Enregistre un échec dans l'historique. Seul un mauvais mot de passe sur un compte actif et non verrouillé
     * compte pour le verrouillage : un compte déjà verrouillé ne voit ni son verrouillage prolongé ni l'e-mail
     * renvoyé.
     */
    private void recordFailedLogin(AuthUser user, String reason) {
        saveHistory(user, false, reason);
        if (!FAILURE_BAD_CREDENTIALS.equals(reason) || !user.isEnabled() || !user.isAccountNonLocked()) {
            return;
        }
        if (user.getFailedAttempts() + 1 >= MAX_FAILED_ATTEMPTS) {
            lockUser(user);
        } else {
            user.setFailedAttempts(user.getFailedAttempts() + 1);
            userRepository.save(user);
        }
    }

    private void saveHistory(AuthUser user, boolean success, String failureReason) {
        LoginHistory loginHistory = new LoginHistory();
        loginHistory.setUser(user);
        loginHistory.setTimestamp(LocalDateTime.now());
        loginHistory.setSuccess(success);
        loginHistory.setFailureReason(failureReason);
        loginHistory.setIpAddress(ipUtils.getCurrentIpAddress());
        loginHistoryRepository.save(loginHistory);
    }

    @Override
    public List<LoginHistory> getLoginHistory(Long userId) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found with ID: " + userId));

        try {
            return loginHistoryRepository.findByUserOrderByTimestampDesc(user);
        } catch (Exception e) {
            log.error("Failed to retrieve login history for user ID: {}", userId, e);
            throw new RuntimeException("Failed to retrieve login history", e);
        }
    }


    private void lockUser(AuthUser user) {
        user.setAccountNonLocked(false);
        user.setLockTime(LocalDateTime.now());
        userRepository.save(user);

        // Le verrouillage est acquis ; un échec d'envoi de la notification ne change pas la réponse du login.
        try {
            emailService.sendAccountLockedEmail(user.getEmail());
        } catch (RuntimeException e) {
            log.error("Failed to send account locked email to: {}", user.getEmail(), e);
        }
    }
    @Override
    public void unlockWhenTimeExpired(AuthUser user) {
        if (user.getLockTime() != null && user.getLockTime().plusHours(LOCK_TIME_DURATION)
                .isBefore(LocalDateTime.now())) {
            user.setAccountNonLocked(true);
            user.setLockTime(null);
            user.setFailedAttempts(0);
            userRepository.save(user);
        }
    }

    private String generateToken() {
        return UUID.randomUUID().toString();
    }



}