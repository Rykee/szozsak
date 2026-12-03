package hu.szozsak.web;

import hu.szozsak.domain.InvalidWordException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiErrorHandler {

	@ExceptionHandler(InvalidWordException.class)
	@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
	ApiError invalidWord(InvalidWordException e) {
		return new ApiError("INVALID_WORD", e.getMessage());
	}
}
