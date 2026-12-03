package hu.szozsak.web;

import hu.szozsak.account.AccountRejectedException;
import hu.szozsak.account.InvalidCodeException;
import hu.szozsak.account.ProviderUnavailableException;
import hu.szozsak.domain.GameOverException;
import hu.szozsak.domain.InvalidWordException;
import hu.szozsak.game.AttemptConflictException;
import hu.szozsak.game.NotInWordListException;
import hu.szozsak.game.PuzzleExpiredException;
import hu.szozsak.match.MatchRejectedException;
import hu.szozsak.puzzle.NoAnswerWordsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

	@ExceptionHandler(ProviderUnavailableException.class)
	@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
	ApiError providerUnavailable(ProviderUnavailableException e) {
		return new ApiError("PROVIDER_UNAVAILABLE", "A bejelentkezési szolgáltatás nem válaszol. Próbáld újra később.");
	}

	@ExceptionHandler(NotInWordListException.class)
	@ResponseStatus(HttpStatus.UNPROCESSABLE_CONTENT)
	ApiError notInWordList(NotInWordListException e) {
		return new ApiError("NOT_IN_WORD_LIST", e.getMessage());
	}

	@ExceptionHandler(GameOverException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	ApiError gameOver(GameOverException e) {
		return new ApiError("GAME_OVER", "A mai játéknak vége.");
	}

	@ExceptionHandler(PuzzleExpiredException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	ApiError puzzleExpired(PuzzleExpiredException e) {
		return new ApiError("PUZZLE_EXPIRED", e.getMessage());
	}

	@ExceptionHandler(AccountRejectedException.class)
	ResponseEntity<ApiError> accountRejected(AccountRejectedException e) {
		return ResponseEntity.status(e.reason().status()).body(new ApiError(e.reason().name(), e.getMessage()));
	}

	@ExceptionHandler(MatchRejectedException.class)
	ResponseEntity<ApiError> matchRejected(MatchRejectedException e) {
		return ResponseEntity.status(e.reason().status()).body(new ApiError(e.reason().name(), e.getMessage()));
	}

	@ExceptionHandler(AttemptConflictException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	ApiError attemptConflict(AttemptConflictException e) {
		return new ApiError("ATTEMPT_CONFLICT", e.getMessage());
	}
}
