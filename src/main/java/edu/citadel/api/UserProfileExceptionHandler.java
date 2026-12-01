package edu.citadel.api;

import edu.citadel.api.response.ApiError;
import edu.citadel.auth.DuplicateUserException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders failures from {@link UserProfileEndpoints} in the shared
 * {@link ApiError} envelope.
 *
 * <p>Scoped with {@code assignableTypes} for the same reason
 * {@link AuthExceptionHandler} and {@link UserActivityExceptionHandler} are: a
 * repository-wide advice would quietly change the error bodies of every other
 * controller. The four advices never overlap, so none of them has to know about
 * the others.
 *
 * <p>The handlers themselves are deliberately the same four as the activity
 * advice, with the 409 from the auth advice added, so a client sees one error
 * shape and one set of status codes whichever user-facing route it called. The
 * duplication between the advices is the price of keeping each one unable to
 * reach another controller; a shared base class would re-couple them.
 */
@RestControllerAdvice(assignableTypes = UserProfileEndpoints.class)
public class UserProfileExceptionHandler {

    /** Bean-validation failures on the request body -- a missing field is one. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationFailure(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            // First message per field; later ones would just overwrite with noise.
            fields.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "The request body is missing required fields or contains invalid values.",
                fields));
    }

    /** An absent, empty or syntactically broken JSON body. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiError(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "A JSON request body is required."));
    }

    /**
     * A username or email address already held by another account.
     *
     * <p>Same exception and same wording as registration, so a client does not
     * have to tell a collision on create apart from a collision on edit.
     */
    @ExceptionHandler(DuplicateUserException.class)
    public ResponseEntity<ApiError> handleDuplicateUser(DuplicateUserException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                ex.getMessage()));
    }

    /**
     * The 400s and 404s the controller raises by hand. The reason text is
     * written in this codebase and never echoed from the request, so it is safe
     * to return.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleResponseStatus(ResponseStatusException ex) {
        HttpStatusCode statusCode = ex.getStatusCode();
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String reasonPhrase = status == null ? "Error" : status.getReasonPhrase();

        return ResponseEntity.status(statusCode).body(new ApiError(
                statusCode.value(),
                reasonPhrase,
                ex.getReason() == null ? reasonPhrase : ex.getReason()));
    }
}
