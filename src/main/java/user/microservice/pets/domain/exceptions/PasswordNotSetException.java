package user.microservice.pets.domain.exceptions;

/** Cuenta sin password local (alta por Google): no se puede cambiar lo que no existe. */
public class PasswordNotSetException extends RuntimeException {
    public PasswordNotSetException() {
        super("This account doesn't have a local password set");
    }
}
