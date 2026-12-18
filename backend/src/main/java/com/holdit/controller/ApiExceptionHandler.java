package com.holdit.controller;

import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.holdit.dto.ApiErrorResponse;
import com.holdit.service.IdempotencyKeyConflictException;
import com.holdit.service.HoldConfirmationConflictException;
import com.holdit.service.HoldNotFoundException;
import com.holdit.service.InsufficientStockException;
import com.holdit.service.InvalidConfirmationRequestException;
import com.holdit.service.ItemNotFoundException;
import com.holdit.service.OptimisticRetryExhaustedException;
import com.holdit.service.BenchmarkResultsReadException;
import com.holdit.service.SimulationExecutionException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(InsufficientStockException.class)
	public ResponseEntity<ApiErrorResponse> handleInsufficientStock(InsufficientStockException exception) {
		return error(HttpStatus.CONFLICT, exception.getMessage());
	}

	@ExceptionHandler(IdempotencyKeyConflictException.class)
	public ResponseEntity<ApiErrorResponse> handleIdempotencyConflict(IdempotencyKeyConflictException exception) {
		return error(HttpStatus.CONFLICT, exception.getMessage());
	}

	@ExceptionHandler(HoldConfirmationConflictException.class)
	public ResponseEntity<ApiErrorResponse> handleHoldConfirmationConflict(
			HoldConfirmationConflictException exception) {
		return error(HttpStatus.CONFLICT, exception.getMessage());
	}

	@ExceptionHandler(OptimisticRetryExhaustedException.class)
	public ResponseEntity<ApiErrorResponse> handleOptimisticRetryExhausted(
			OptimisticRetryExhaustedException exception) {
		return error(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
	}

	@ExceptionHandler(HoldNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleHoldNotFound(HoldNotFoundException exception) {
		return error(HttpStatus.NOT_FOUND, exception.getMessage());
	}

	@ExceptionHandler(InvalidConfirmationRequestException.class)
	public ResponseEntity<ApiErrorResponse> handleInvalidConfirmationRequest(
			InvalidConfirmationRequestException exception) {
		return error(HttpStatus.BAD_REQUEST, exception.getMessage());
	}

	@ExceptionHandler(MissingRequestHeaderException.class)
	public ResponseEntity<ApiErrorResponse> handleMissingRequestHeader(MissingRequestHeaderException exception) {
		return error(HttpStatus.BAD_REQUEST, exception.getHeaderName() + " header is required.");
	}

	@ExceptionHandler(ItemNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> handleItemNotFound(ItemNotFoundException exception) {
		return error(HttpStatus.NOT_FOUND, exception.getMessage());
	}

	@ExceptionHandler(SimulationExecutionException.class)
	public ResponseEntity<ApiErrorResponse> handleSimulationExecution(SimulationExecutionException exception) {
		return error(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage());
	}

	@ExceptionHandler(BenchmarkResultsReadException.class)
	public ResponseEntity<ApiErrorResponse> handleBenchmarkResultsRead(BenchmarkResultsReadException exception) {
		return error(HttpStatus.INTERNAL_SERVER_ERROR, exception.getMessage());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
		String message = exception.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.collect(Collectors.joining("; "));
		return error(HttpStatus.BAD_REQUEST, message);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException exception) {
		return error(HttpStatus.BAD_REQUEST, "Request body is missing or malformed.");
	}

	private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(new ApiErrorResponse(message));
	}
}
