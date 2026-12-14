package user.microservice.pets.application.services;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import user.microservice.pets.domain.enums.AuthProvider;
import user.microservice.pets.domain.exceptions.CurrentPasswordIncorrectException;
import user.microservice.pets.domain.exceptions.InvalidUserDataException;
import user.microservice.pets.domain.exceptions.PasswordNotSetException;
import user.microservice.pets.domain.exceptions.TooManyPasswordAttemptsException;
import user.microservice.pets.domain.model.User;
import user.microservice.pets.domain.ports.out.EmailSenderPort;
import user.microservice.pets.domain.ports.out.UserRepositoryPort;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ChangePasswordServiceTest {

    private UserRepositoryPort userRepositoryPort;
    private PasswordEncoder passwordEncoder;
    private EmailSenderPort emailSenderPort;
    private RefreshTokenService refreshTokenService;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private ChangePasswordService service;

    private UUID userId;
    private User localUser;

    @BeforeEach
    void setUp() {
        userRepositoryPort = mock(UserRepositoryPort.class);
        passwordEncoder = mock(PasswordEncoder.class);
        emailSenderPort = mock(EmailSenderPort.class);
        refreshTokenService = mock(RefreshTokenService.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        service = new ChangePasswordService(
                userRepositoryPort, passwordEncoder, emailSenderPort, refreshTokenService, redisTemplate);

        userId = UUID.randomUUID();
        localUser = User.builder()
                .id(userId)
                .email("user@test.com")
                .username("testuser")
                .password("old-hash")
                .authProvider(AuthProvider.LOCAL)
                .build();

        when(userRepositoryPort.findById(userId)).thenReturn(Optional.of(localUser));
        when(valueOperations.get(anyString())).thenReturn(null);
    }

    @Test
    @DisplayName("wrong current password throws the uniform CurrentPasswordIncorrectException and counts as an attempt")
    void wrongCurrentPasswordShouldFailUniformly() {
        when(passwordEncoder.matches("WrongPass1!", "old-hash")).thenReturn(false);
        when(valueOperations.increment(anyString())).thenReturn(1L);

        assertThatThrownBy(() -> service.execute(userId, "WrongPass1!", "NewPass123!"))
                .isInstanceOf(CurrentPasswordIncorrectException.class)
                .hasMessage("Current password is incorrect");

        verify(userRepositoryPort, never()).save(any());
        verify(refreshTokenService, never()).revokeAllForUser(any());
    }

    @Test
    @DisplayName("Google-only account (no password) responds PASSWORD_NOT_SET and never saves a password")
    void googleOnlyAccountShouldBeRejected() {
        localUser.setPassword(null);
        localUser.setAuthProvider(AuthProvider.GOOGLE);

        assertThatThrownBy(() -> service.execute(userId, "whatever", "NewPass123!"))
                .isInstanceOf(PasswordNotSetException.class);

        verify(userRepositoryPort, never()).save(any());
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    @DisplayName("new password equal to current is rejected")
    void newPasswordEqualToCurrentShouldBeRejected() {
        // currentPassword y newPassword son iguales: ambas comparaciones matchean el mismo hash.
        when(passwordEncoder.matches("OldPass123!", "old-hash")).thenReturn(true);

        assertThatThrownBy(() -> service.execute(userId, "OldPass123!", "OldPass123!"))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessageContaining("different from current password");

        verify(userRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("new password must comply with PasswordPolicy")
    void newPasswordMustComplyWithPolicy() {
        when(passwordEncoder.matches("OldPass123!", "old-hash")).thenReturn(true);

        assertThatThrownBy(() -> service.execute(userId, "OldPass123!", "weak"))
                .isInstanceOf(InvalidUserDataException.class);

        verify(userRepositoryPort, never()).save(any());
    }

    @Test
    @DisplayName("too many failed attempts locks out further tries with 429")
    void tooManyAttemptsShouldLockOut() {
        when(valueOperations.get(anyString())).thenReturn("5");

        assertThatThrownBy(() -> service.execute(userId, "AnyPass123!", "NewPass123!"))
                .isInstanceOf(TooManyPasswordAttemptsException.class);

        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    @DisplayName("successful change revokes all other refresh tokens and sends the confirmation email once")
    void successfulChangeRevokesTokensAndSendsEmailOnce() {
        when(passwordEncoder.matches("OldPass123!", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("NewPass123!")).thenReturn("new-hash");

        service.execute(userId, "OldPass123!", "NewPass123!");

        verify(userRepositoryPort).save(localUser);
        assertThat(localUser.getPassword()).isEqualTo("new-hash");
        verify(refreshTokenService).revokeAllForUser(userId);
        verify(emailSenderPort, org.mockito.Mockito.times(1)).sendEmail(
                eq("user@test.com"),
                eq("Tu contraseña de MyAnimaLog fue cambiada"),
                anyString());
    }

    @Test
    @DisplayName("neither the raw password nor the hash are ever logged")
    void passwordAndHashShouldNeverAppearInLogs() {
        Logger logger = (Logger) LoggerFactory.getLogger(ChangePasswordService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        try {
            when(passwordEncoder.matches("OldPass123!", "old-hash")).thenReturn(true);
            when(passwordEncoder.encode("NewPass123!")).thenReturn("new-hash");

            service.execute(userId, "OldPass123!", "NewPass123!");

            for (ILoggingEvent event : appender.list) {
                assertThat(event.getFormattedMessage())
                        .doesNotContain("OldPass123!", "NewPass123!", "old-hash", "new-hash");
            }
        } finally {
            logger.detachAppender(appender);
        }
    }
}
