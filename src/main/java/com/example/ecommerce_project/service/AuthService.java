package com.example.ecommerce_project.service;

import com.example.ecommerce_project.constants.Role;
import com.example.ecommerce_project.dto.AuthRequest;
import com.example.ecommerce_project.dto.AuthResponse;
import com.example.ecommerce_project.dto.ChangePasswordRequest;
import com.example.ecommerce_project.exception.ResourceNotFoundException;
import com.example.ecommerce_project.exception.UserAlreadyExistsException;
import com.example.ecommerce_project.model.User;
import com.example.ecommerce_project.repository.UserRepository;
import com.example.ecommerce_project.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final JavaMailSender mailSender;
    private final MfaService mfaService;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    @Transactional
    public AuthResponse register(AuthRequest request) {
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new UserAlreadyExistsException("მომხმარებელი ამ ელ. ფოსტით უკვე არსებობს!");
        }

        var user = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .role(Role.USER)
                .mfaEnabled(false)
                .build();

        userRepository.save(user);
        var jwtToken = jwtService.generateToken(user);
        return new AuthResponse(jwtToken);
    }

    @Transactional
    public AuthResponse login(AuthRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getEmail(),
                        request.getPassword()
                )
        );

        var user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("მომხმარებელი ვერ მოიძებნა!"));

        boolean isMfaActive = Boolean.TRUE.equals(user.getMfaEnabled());

        if (isMfaActive || user.getRole() == Role.ADMIN) {
            if (!isMfaActive) {
                String secret = user.getMfaSecret();

                if (secret == null || secret.trim().isEmpty()) {
                    secret = mfaService.generateSecretKey();
                    user.setMfaSecret(secret);
                    userRepository.save(user);
                }

                String qrCodeUri = mfaService.generateQrCodeImageUri(secret, user.getEmail());

                return AuthResponse.builder()
                        .token("")
                        .mfaRequired(true)
                        .isSetup(true)
                        .qrCodeUri(qrCodeUri)
                        .message("დაასკანერეთ QR კოდი Authenticator-ით!")
                        .build();
            }

            return AuthResponse.builder()
                    .token("")
                    .mfaRequired(true)
                    .isSetup(false)
                    .message("შეიყვანეთ Authenticator-ის 6-ნიშნა კოდი!")
                    .build();
        }

        var jwtToken = jwtService.generateToken(user);
        return new AuthResponse(jwtToken, false, "ავტორიზაცია წარმატებულია!");
    }

    @Transactional
    public AuthResponse verify2fa(String email, String code) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("მომხმარებელი ვერ მოიძებნა!"));

        if (user.getMfaSecret() == null) {
            throw new IllegalArgumentException("MFA Secret ვერ მოიძებნა!");
        }

        boolean isValid = mfaService.isCodeValid(user.getMfaSecret(), code);

        if (!isValid) {
            throw new IllegalArgumentException("არასწორი ან ვადაგასული 2FA კოდი!");
        }

        if (!Boolean.TRUE.equals(user.getMfaEnabled())) {
            user.setMfaEnabled(true);
            userRepository.save(user);
        }

        var jwtToken = jwtService.generateToken(user);
        return new AuthResponse(jwtToken, false, "ავტორიზაცია წარმატებულია!");
    }

    @Transactional
    public Map<String, String> setup2fa(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("მომხმარებელი ვერ მოიძებნა!"));

        String secret = mfaService.generateSecretKey();
        user.setMfaSecret(secret);
        userRepository.save(user);

        String qrCodeUri = mfaService.generateQrCodeImageUri(secret, user.getEmail());
        return Map.of("qrCodeUri", qrCodeUri, "secret", secret);
    }

    @Transactional
    public void verifyAndEnable2fa(String email, String code) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("მომხმარებელი ვერ მოიძებნა!"));

        if (!mfaService.isCodeValid(user.getMfaSecret(), code)) {
            throw new IllegalArgumentException("არასწორი 2FA კოდი!");
        }

        user.setMfaEnabled(true);
        userRepository.save(user);
    }

    @Transactional
    public void processForgotPassword(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("ელ. ფოსტის მითითება სავალდებულოა!");
        }

        String normalizedEmail = email.trim().toLowerCase();
        var userOpt = userRepository.findByEmail(normalizedEmail);
        if (userOpt.isEmpty()) {
            return;
        }

        User user = userOpt.get();
        String token = UUID.randomUUID().toString();
        user.setResetToken(token);
        user.setResetTokenExpiry(LocalDateTime.now().plusMinutes(15));
        userRepository.save(user);

        String baseUrl = frontendUrl.endsWith("/")
                ? frontendUrl.substring(0, frontendUrl.length() - 1)
                : frontendUrl;
        String resetLink = baseUrl + "/reset-password?token=" + token;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(user.getEmail());
        message.setSubject("პაროლის აღდგენა - 3D Studio");
        message.setText("გამარჯობა, პაროლის აღდგენისთვის გადადით მოცემულ ლინკზე (ვადა 15 წუთი):\n" + resetLink);

        mailSender.send(message);
    }

    @Transactional
    public void updatePassword(String token, String newPassword) {
        if (newPassword == null || newPassword.length() < 6) {
            throw new IllegalArgumentException("ახალი პაროლი უნდა შედგებოდეს მინიმუმ 6 სიმბოლოსგან!");
        }

        User user = userRepository.findByResetToken(token)
                .orElseThrow(() -> new IllegalArgumentException("არავალიდური ან ვადაგასული ტოკენი!"));

        if (user.getResetTokenExpiry() == null || user.getResetTokenExpiry().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("ტოკენს ვადა გაუვიდა!");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
        userRepository.save(user);
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("მომხმარებელი ვერ მოიძებნა!"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            throw new IllegalArgumentException("მიმდინარე პაროლი არასწორია!");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
    }
}