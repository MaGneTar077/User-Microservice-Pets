package user.microservice.pets.domain.ports.in;

import java.util.UUID;

public interface ChangePasswordUseCase {
    void execute(UUID userId, String currentPassword, String newPassword);
}
