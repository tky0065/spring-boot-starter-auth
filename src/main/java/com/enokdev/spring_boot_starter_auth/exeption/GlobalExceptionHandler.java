package com.enokdev.spring_boot_starter_auth.exeption;

import com.enokdev.spring_boot_starter_auth.dtos.ErrorResponse;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Échec d'émission d'un access token (erreur de l'application hôte, ex. un {@code JwtClaimsCustomizer}) :
     * 500 générique, le détail ne va que dans les logs.
     */
    @ExceptionHandler(AccessTokenIssuanceException.class)
    public ResponseEntity<ErrorResponse> handleAccessTokenIssuance(AccessTokenIssuanceException ex) {
        log.error("Access token issuance failed", ex);
        return new ResponseEntity<>(new ErrorResponse("An internal error occurred while issuing the access token"),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException ex) {
        ErrorResponse error = new ErrorResponse(

                ex.getMessage()
        );
        return new ResponseEntity<>(error, HttpStatus.BAD_REQUEST);
    }


}