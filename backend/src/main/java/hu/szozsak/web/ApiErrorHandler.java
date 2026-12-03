package hu.szozsak.web;

import hu.szozsak.discord.DiscordUnavailableException;
import hu.szozsak.discord.InvalidCodeException;
import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.puzzle.NoAnswerWordsException;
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

	@ExceptionHandler(NoAnswerWordsException.class)
	@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
	ApiError noAnswerWords(NoAnswerWordsException e) {
		return new ApiError("NO_ANSWER_WORDS", e.getMessage());
	}

	@ExceptionHandler(InvalidCodeException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	ApiError invalidCode(InvalidCodeException e) {
		return new ApiError("INVALID_CODE", e.getMessage());
	}

	@ExceptionHandler(DiscordUnavailableException.class)
	@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
	ApiError discordUnavailable(DiscordUnavailableException e) {
		return new ApiError("DISCORD_UNAVAILABLE", e.getMessage());
	}
}
