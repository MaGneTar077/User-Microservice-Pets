package user.microservice.pets.domain.exceptions;

public class CurrentPasswordIncorrectException extends RuntimeException {
    public CurrentPasswordIncorrectException() {
        super("Current password is incorrect");
    }
}
