package user.microservice.pets.application.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import user.microservice.pets.domain.exceptions.CurrentPasswordIncorrectException;
import user.microservice.pets.domain.exceptions.InvalidUserDataException;
import user.microservice.pets.domain.exceptions.PasswordNotSetException;
import user.microservice.pets.domain.exceptions.TooManyPasswordAttemptsException;
import user.microservice.pets.domain.exceptions.UserNotFoundException;
import user.microservice.pets.domain.model.User;
import user.microservice.pets.domain.policies.PasswordPolicy;
import user.microservice.pets.domain.ports.in.ChangePasswordUseCase;
import user.microservice.pets.domain.ports.out.EmailSenderPort;
import user.microservice.pets.domain.ports.out.UserRepositoryPort;

import java.time.Duration;
import java.util.UUID;

/** Cambio de contraseña con sesion activa (pide la contraseña actual). */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangePasswordService implements ChangePasswordUseCase {

    private static final String ATTEMPTS_PREFIX = "auth:change-password:attempts:";
    private static final Duration ATTEMPTS_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_ATTEMPTS = 5;

    private final UserRepositoryPort userRepositoryPort;
    private final PasswordEncoder passwordEncoder;
    private final EmailSenderPort emailSenderPort;
    private final RefreshTokenService refreshTokenService;
    private final StringRedisTemplate redisTemplate;

    @Override
    public void execute(UUID userId, String currentPassword, String newPassword) {
        User user = userRepositoryPort.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User not found"));

        if (user.getPassword() == null) {
            throw new PasswordNotSetException();
        }

        String attemptsKey = ATTEMPTS_PREFIX + userId;
        String currentAttempts = redisTemplate.opsForValue().get(attemptsKey);
        long attempts = currentAttempts != null ? Long.parseLong(currentAttempts) : 0L;
        if (attempts >= MAX_ATTEMPTS) {
            throw new TooManyPasswordAttemptsException();
        }

        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            Long newCount = redisTemplate.opsForValue().increment(attemptsKey);
            if (newCount != null && newCount == 1) {
                redisTemplate.expire(attemptsKey, ATTEMPTS_WINDOW);
            }
            throw new CurrentPasswordIncorrectException();
        }

        PasswordPolicy.validate(newPassword);

        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new InvalidUserDataException("New password must be different from current password");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepositoryPort.save(user);

        // Contraseña correcta: ya no cuenta como intento fallido para la siguiente vez.
        redisTemplate.delete(attemptsKey);

        refreshTokenService.revokeAllForUser(userId);

        try {
            emailSenderPort.sendEmail(
                    user.getEmail(),
                    "Tu contraseña de MyAnimaLog fue cambiada",
                    buildConfirmationEmailBody(user.getUsername()));
        } catch (Exception e) {
            log.error("Failed to send password change confirmation to {}: {}", user.getEmail(), e.getMessage());
        }

        log.info("Password changed for user: {}", userId);
    }

    private String buildConfirmationEmailBody(String username) {
        return """
            Hola %s,

            La contraseña de tu cuenta de MyAnimaLog fue cambiada correctamente.

            Si no realizaste este cambio, restablece tu contraseña de inmediato
            y contáctanos respondiendo a este correo.

            Saludos,
            El equipo de MyAnimaLog
            """.formatted(username != null ? username : "");
    }
}
