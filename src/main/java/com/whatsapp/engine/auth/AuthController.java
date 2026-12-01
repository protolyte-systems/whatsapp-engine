package com.whatsapp.engine.auth;

import com.whatsapp.engine.auth.dto.AuthResponse;
import com.whatsapp.engine.auth.dto.LoginRequest;
import com.whatsapp.engine.auth.dto.RegisterRequest;
import com.whatsapp.engine.auth.service.AuthService;
import com.whatsapp.engine.common.api.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(ApiResponse.success("Organization registered successfully", authService.register(request)));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Login successful", authService.login(request)));
    }

    @PostMapping("/forgot-password/request-otp")
    public ResponseEntity<ApiResponse<Void>> requestPasswordOtp(@Valid @RequestBody com.whatsapp.engine.auth.dto.RequestPasswordOtpRequest request) {
        authService.requestPasswordOtp(request);
        return ResponseEntity.ok(ApiResponse.success("If the account is eligible, a WhatsApp OTP has been sent", null));
    }

    @PostMapping("/register/request-otp")
    public ResponseEntity<ApiResponse<Void>> requestRegistrationOtp(@Valid @RequestBody com.whatsapp.engine.auth.dto.RequestRegistrationOtpRequest request) {
        authService.requestRegistrationOtp(request);
        return ResponseEntity.ok(ApiResponse.success("WhatsApp verification code sent", null));
    }

    @PostMapping("/register/verify-otp")
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> verifyRegistrationOtp(@Valid @RequestBody com.whatsapp.engine.auth.dto.VerifyRegistrationOtpRequest request) {
        return ResponseEntity.ok(ApiResponse.success("WhatsApp number verified", java.util.Map.of("verificationToken", authService.verifyRegistrationOtp(request))));
    }

    @PostMapping("/forgot-password/verify-otp")
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> verifyPasswordOtp(@Valid @RequestBody com.whatsapp.engine.auth.dto.VerifyPasswordOtpRequest request) {
        return ResponseEntity.ok(ApiResponse.success("OTP verified", java.util.Map.of("resetToken", authService.verifyPasswordOtp(request))));
    }

    @PostMapping("/forgot-password/reset")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody com.whatsapp.engine.auth.dto.ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.success("Password updated successfully", null));
    }
}
