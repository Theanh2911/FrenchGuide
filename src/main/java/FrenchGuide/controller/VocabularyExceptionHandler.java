package FrenchGuide.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import FrenchGuide.exception.InvalidVocabularyException;
import FrenchGuide.exception.VocabularyNotFoundException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice(assignableTypes = VocabularyController.class)
public class VocabularyExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(VocabularyNotFoundException.class)
	public ProblemDetail notFound(VocabularyNotFoundException exception) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
	}

	@ExceptionHandler(InvalidVocabularyException.class)
	public ProblemDetail invalidVocabulary(InvalidVocabularyException exception) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
	}

	@ExceptionHandler(DuplicateKeyException.class)
	public ProblemDetail duplicateVocabulary() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "A vocabulary with this _id or this word and part of speech already exists");
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Invalid vocabulary document");
		Map<String, String> errors = new LinkedHashMap<>();
		exception.getBindingResult().getFieldErrors().forEach(error ->
				errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
		problem.setProperty("errors", errors);
		return handleExceptionInternal(exception, problem, headers, status, request);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "Malformed JSON or invalid field type");
		return handleExceptionInternal(exception, problem, headers, status, request);
	}
}
