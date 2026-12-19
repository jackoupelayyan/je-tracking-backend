package com.ordertracker.exceptions

import com.fasterxml.jackson.databind.exc.InvalidFormatException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import java.time.LocalDateTime

open class ApiException(val status: HttpStatus, message: String) : RuntimeException(message)
class NotFoundException(message: String) : ApiException(HttpStatus.NOT_FOUND, message)
class ForbiddenException(message: String) : ApiException(HttpStatus.FORBIDDEN, message)
class ConflictException(message: String) : ApiException(HttpStatus.CONFLICT, message)
class BadRequestException(message: String) : ApiException(HttpStatus.BAD_REQUEST, message)
class UnauthorizedException(message: String) : ApiException(HttpStatus.UNAUTHORIZED, message)

data class ErrorResponse(
    val status: Int,
    val error: String,
    val message: String,
    val fieldErrors: Map<String, String> = emptyMap(),
    val timestamp: LocalDateTime = LocalDateTime.now()
)

@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    private fun build(status: HttpStatus, message: String, fieldErrors: Map<String, String> = emptyMap()) =
        ResponseEntity.status(status).body(ErrorResponse(status.value(), status.reasonPhrase, message, fieldErrors))

    @ExceptionHandler(ApiException::class)
    fun handleApi(e: ApiException) = build(e.status, e.message ?: e.status.reasonPhrase)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(e: MethodArgumentNotValidException): ResponseEntity<ErrorResponse> {
        val fields = e.bindingResult.fieldErrors.associate { it.field to (it.defaultMessage ?: "Invalid value") }
        val first = fields.entries.firstOrNull()?.let { "${it.key}: ${it.value}" } ?: "Validation failed"
        return build(HttpStatus.BAD_REQUEST, first, fields)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadable(e: HttpMessageNotReadableException): ResponseEntity<ErrorResponse> {
        val cause = e.cause
        val msg = if (cause is InvalidFormatException) {
            "Invalid value '${cause.value}' for field '${cause.path.joinToString(".") { it.fieldName ?: "?" }}'"
        } else "Malformed or missing request body"
        return build(HttpStatus.BAD_REQUEST, msg)
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(e: MethodArgumentTypeMismatchException) =
        build(HttpStatus.BAD_REQUEST, "Invalid value for parameter '${e.name}'")

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception): ResponseEntity<ErrorResponse> {
        log.error("Unhandled error", e)
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.")
    }
}
