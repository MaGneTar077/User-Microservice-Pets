package user.microservice.pets.domain.exceptions;

public class TooManyPasswordAttemptsException extends RuntimeException {
    public TooManyPasswordAttemptsException() {
        super("Too many incorrect attempts. Try again later");
    }
}
