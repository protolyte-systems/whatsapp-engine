package com.whatsapp.engine.auth.service;

import com.whatsapp.engine.auth.Role;
import com.whatsapp.engine.auth.User;
import com.whatsapp.engine.auth.dto.AuthResponse;
import com.whatsapp.engine.auth.dto.ForgotPasswordRequest;
import com.whatsapp.engine.auth.dto.LoginRequest;
import com.whatsapp.engine.auth.dto.RegisterRequest;
import com.whatsapp.engine.auth.repository.UserRepository;
import com.whatsapp.engine.auth.PasswordResetChallengeRepository;
import com.whatsapp.engine.auth.PasswordResetChallenge;
import com.whatsapp.engine.auth.RegistrationOtpChallengeRepository;
import com.whatsapp.engine.auth.RegistrationOtpChallenge;
import com.whatsapp.engine.common.exception.ApplicationException;
import com.whatsapp.engine.organization.Organization;
import com.whatsapp.engine.organization.repository.OrganizationRepository;
import com.whatsapp.engine.security.JwtService;
import com.whatsapp.engine.messaging.client.MetaWhatsAppClient;
import com.whatsapp.engine.messaging.client.MetaWhatsAppProperties;
import com.whatsapp.engine.auth.dto.*;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final OrganizationRepository organizationRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final PasswordResetChallengeRepository resetRepository;
    private final MetaWhatsAppClient metaWhatsAppClient;
    private final RegistrationOtpChallengeRepository registrationOtpRepository;
    private final MetaWhatsAppProperties metaWhatsAppProperties;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            OrganizationRepository organizationRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            UserRepository userRepository, PasswordResetChallengeRepository resetRepository, MetaWhatsAppClient metaWhatsAppClient,
            RegistrationOtpChallengeRepository registrationOtpRepository, MetaWhatsAppProperties metaWhatsAppProperties
    ) {
        this.organizationRepository = organizationRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.resetRepository = resetRepository;
        this.metaWhatsAppClient = metaWhatsAppClient;
        this.registrationOtpRepository = registrationOtpRepository;
        this.metaWhatsAppProperties = metaWhatsAppProperties;
    }

    @Transactional
    public void requestRegistrationOtp(RequestRegistrationOtpRequest request) {
        String phone = normalizePhone(request.phoneNumber());
        if (metaWhatsAppProperties.getRegistrationPhoneNumberId() == null || metaWhatsAppProperties.getRegistrationAccessToken() == null) {
            throw new ApplicationException(HttpStatus.SERVICE_UNAVAILABLE, "REGISTRATION_WHATSAPP_NOT_CONFIGURED", "Registration WhatsApp delivery is not configured");
        }
        String otp = String.format("%06d", secureRandom.nextInt(1_000_000));
        RegistrationOtpChallenge challenge = new RegistrationOtpChallenge();
        challenge.setPhoneNumber(phone);
        challenge.setOtpHash(passwordEncoder.encode(otp));
        challenge.setExpiresAt(Instant.now().plus(Duration.ofMinutes(10)));
        registrationOtpRepository.save(challenge);
        metaWhatsAppClient.sendTextMessage(metaWhatsAppProperties.getRegistrationPhoneNumberId(), metaWhatsAppProperties.getRegistrationAccessToken(), phone,
                "Your Metalyte registration code is " + otp + ". It expires in 10 minutes.");
    }

    @Transactional(noRollbackFor = ApplicationException.class)
    public String verifyRegistrationOtp(VerifyRegistrationOtpRequest request) {
        String phone = normalizePhone(request.phoneNumber());
        RegistrationOtpChallenge challenge = registrationOtpRepository.findTopByPhoneNumberAndConsumedAtIsNullOrderByCreatedAtDesc(phone)
                .orElseThrow(() -> new ApplicationException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Invalid or expired OTP"));
        if (challenge.getExpiresAt().isBefore(Instant.now()) || challenge.getAttempts() >= 5 || !passwordEncoder.matches(request.otp(), challenge.getOtpHash())) {
            challenge.setAttempts(challenge.getAttempts() + 1);
            registrationOtpRepository.save(challenge);
            throw new ApplicationException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Invalid or expired OTP");
        }
        String token = UUID.randomUUID().toString();
        challenge.setVerifiedAt(Instant.now());
        challenge.setVerificationTokenHash(passwordEncoder.encode(token));
        challenge.setVerificationTokenExpiresAt(Instant.now().plus(Duration.ofMinutes(15)));
        registrationOtpRepository.save(challenge);
        return token;
    }

    @Transactional
    public void requestPasswordOtp(RequestPasswordOtpRequest request) {
        User user = userRepository.findByEmailIgnoreCase(normalizeEmail(request.email())).orElseThrow(this::invalidCredentialsException);
        if (!user.isEnabled() || user.getPhoneNumber() == null || user.getPhoneNumber().isBlank()) throw new ApplicationException(HttpStatus.BAD_REQUEST, "PHONE_NOT_CONFIGURED", "No registered WhatsApp number is configured for this account");
        String otp = String.format("%06d", secureRandom.nextInt(1_000_000));
        PasswordResetChallenge challenge = new PasswordResetChallenge(); challenge.setUser(user); challenge.setOtpHash(passwordEncoder.encode(otp)); challenge.setExpiresAt(Instant.now().plus(Duration.ofMinutes(10))); resetRepository.save(challenge);
        Organization org = user.getOrganization();
        metaWhatsAppClient.sendTextMessage(org.getWhatsappPhoneNumberId(), org.getWhatsappAccessToken(), user.getPhoneNumber(), "Your Metalyte password reset code is " + otp + ". It expires in 10 minutes.");
    }

    @Transactional(noRollbackFor = ApplicationException.class)
    public String verifyPasswordOtp(VerifyPasswordOtpRequest request) {
        PasswordResetChallenge challenge = resetRepository.findTopByUserEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc(normalizeEmail(request.email())).orElseThrow(() -> new ApplicationException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Invalid or expired OTP"));
        if (challenge.getExpiresAt().isBefore(Instant.now()) || challenge.getAttempts() >= 5 || !passwordEncoder.matches(request.otp(), challenge.getOtpHash())) { challenge.setAttempts(challenge.getAttempts() + 1); throw new ApplicationException(HttpStatus.BAD_REQUEST, "OTP_INVALID", "Invalid or expired OTP"); }
        String token = UUID.randomUUID().toString(); challenge.setVerifiedAt(Instant.now()); challenge.setResetTokenHash(passwordEncoder.encode(token)); challenge.setResetTokenExpiresAt(Instant.now().plus(Duration.ofMinutes(10))); resetRepository.save(challenge); return token;
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) throw new ApplicationException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "Passwords do not match");
        PasswordResetChallenge challenge = resetRepository.findAll().stream().filter(item -> item.getConsumedAt() == null && item.getResetTokenExpiresAt() != null && item.getResetTokenExpiresAt().isAfter(Instant.now()) && passwordEncoder.matches(request.resetToken(), item.getResetTokenHash())).findFirst().orElseThrow(() -> new ApplicationException(HttpStatus.BAD_REQUEST, "RESET_TOKEN_INVALID", "Reset session is invalid or expired"));
        User user = challenge.getUser(); user.setPassword(passwordEncoder.encode(request.newPassword())); challenge.setConsumedAt(Instant.now()); userRepository.save(user); resetRepository.save(challenge);
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        String slug = request.organizationSlug().trim().toLowerCase(Locale.ROOT);
        String phone = normalizePhone(request.phoneNumber());
        RegistrationOtpChallenge challenge = registrationOtpRepository.findTopByPhoneNumberAndConsumedAtIsNullOrderByCreatedAtDesc(phone)
                .filter(item -> item.getVerifiedAt() != null && item.getVerificationTokenExpiresAt() != null && item.getVerificationTokenExpiresAt().isAfter(Instant.now()) && passwordEncoder.matches(request.verificationToken(), item.getVerificationTokenHash()))
                .orElseThrow(() -> new ApplicationException(HttpStatus.BAD_REQUEST, "PHONE_NOT_VERIFIED", "Verify the WhatsApp number before registering"));

        if (organizationRepository.existsBySlugIgnoreCase(slug)) {
            throw new ApplicationException(
                    HttpStatus.CONFLICT,
                    "ORGANIZATION_EXISTS",
                    "Organization slug already exists"
            );
        }

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApplicationException(
                    HttpStatus.CONFLICT,
                    "USER_EXISTS",
                    "Email already exists"
            );
        }

        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setSlug(slug);
        organization.setOrganizationType(request.organizationType());
        organization.setActive(true);
        Organization savedOrganization = organizationRepository.save(organization);

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPhoneNumber(phone);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.ORG_ADMIN);
        user.setActive(true);
        user.setOrganization(savedOrganization);
        User savedUser = userRepository.save(user);
        challenge.setConsumedAt(Instant.now());
        registrationOtpRepository.save(challenge);

        return buildAuthResponse(savedUser);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> invalidCredentialsException());

        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPassword())) {
            throw invalidCredentialsException();
        }

        return buildAuthResponse(user);
    }

    /*
     * Forgot Password
     * Verifies the user ID, email, and account status before updating
     * the password directly in the users table.
     */
    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ApplicationException(
                        HttpStatus.NOT_FOUND,
                        "USER_NOT_FOUND",
                        "User not found"
                ));

        if (!user.getEmail().equalsIgnoreCase(request.email().trim())) {
            throw new ApplicationException(
                    HttpStatus.BAD_REQUEST,
                    "USER_EMAIL_MISMATCH",
                    "User ID and email do not match"
            );
        }

        if (!user.isEnabled()) {
            throw new ApplicationException(
                    HttpStatus.BAD_REQUEST,
                    "USER_INACTIVE",
                    "User account is not active"
            );
        }

        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new ApplicationException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "New password and confirm password must match"
            );
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
    }

    private AuthResponse buildAuthResponse(User user) {
        Organization organization = user.getOrganization();
        String token = jwtService.generateToken(user);

        return AuthResponse.bearer(
                token,
                jwtService.expirationMillis(),
                new AuthResponse.UserSummary(
                        user.getId(),
                        user.getFullName(),
                        user.getEmail(),
                        user.getRole()
                ),
                new AuthResponse.OrganizationSummary(
                        organization.getId(),
                        organization.getName(),
                        organization.getSlug(),
                        organization.getOrganizationType()
                )
        );
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizePhone(String phone) {
        return phone == null ? "" : phone.trim().replace("+", "").replaceAll("\\s", "");
    }

    private ApplicationException invalidCredentialsException() {
        return new ApplicationException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_CREDENTIALS",
                "Invalid email or password"
        );
    }
}
