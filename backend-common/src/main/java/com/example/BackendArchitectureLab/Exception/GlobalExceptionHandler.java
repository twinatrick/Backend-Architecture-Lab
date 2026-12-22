package com.example.BackendArchitectureLab.Exception;

import com.example.BackendArchitectureLab.Vo.ResponseType;
import feign.FeignException;
import feign.RetryableException;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.UnsatisfiedServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

@RestControllerAdvice
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final int MAX_CAUSE_DEPTH = 16;

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ResponseType<?>> handleAuthenticationException(AuthenticationException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                ResponseType.Fail("AUTH_ERROR", "Unauthorized", 401));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ResponseType<?>> handleAccessDenied(AccessDeniedException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                ResponseType.Fail("FORBIDDEN", "Forbidden", 403));
    }

    @ExceptionHandler(FeignException.class)
    public ResponseEntity<ResponseType<?>> handleUpstreamFailure(FeignException exception) {
        if (isUpstreamUnavailable(exception)) {
            log.warn("上游服務暫時無法連線或逾時: status={}", exception.status());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                    ResponseType.Fail("UPSTREAM_UNAVAILABLE", "上游服務暫時無法使用", 503));
        }
        log.warn("上游服務回應非預期錯誤: status={}", exception.status());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(
                ResponseType.Fail("UPSTREAM_ERROR", "上游服務回應異常", 502));
    }

    @ExceptionHandler({
            MissingServletRequestPartException.class,
            MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class,
            MissingRequestCookieException.class,
            UnsatisfiedServletRequestParameterException.class,
            ServletRequestBindingException.class,
            MethodArgumentTypeMismatchException.class,
            TypeMismatchException.class
    })
    public ResponseEntity<ResponseType<?>> handleInvalidParameter(Exception exception) {
        return ResponseEntity.badRequest().body(
                ResponseType.Fail("VALIDATION_ERROR", "必要參數缺漏或格式不正確", 400));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ResponseType<?>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        String message = "HTTP method " + ex.getMethod() + " is not supported for this endpoint";
        ResponseType<?> response = ResponseType.Fail("METHOD_NOT_ALLOWED", message, HttpStatus.METHOD_NOT_ALLOWED.value());
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(response);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ResponseType<?>> handleMessageNotReadable(HttpMessageNotReadableException ex) {
        ResponseType<?> response = ResponseType.Fail("MALFORMED_REQUEST_BODY", "Malformed JSON request body", HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ResponseType<?>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        ResponseType<?> response = ResponseType.Fail("UNSUPPORTED_MEDIA_TYPE", "Content type is not supported", HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(response);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ResponseType<?>> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex) {
        ResponseType<?> response = ResponseType.Fail("NOT_ACCEPTABLE", "Requested media type is not acceptable", HttpStatus.NOT_ACCEPTABLE.value());
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE).body(response);
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ResponseType<?>> handleAppException(AppException ex) {
        ResponseType<?> response = ResponseType.Fail(ex.getErrorType(), ex.getMessage(), ex.getHttpStatus());
        return ResponseEntity.status(ex.getHttpStatus()).body(response);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<ResponseType<?>> handleValidationException(BindException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .findFirst()
                .or(() -> ex.getBindingResult().getAllErrors().stream()
                        .map(ObjectError::getDefaultMessage)
                        .findFirst())
                .orElse("Validation failed");
        ResponseType<?> response = ResponseType.Fail("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ResponseType<?>> handleMethodValidation(HandlerMethodValidationException ex) {
        String message = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream())
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()
                .orElse("必要參數缺漏或格式不正確");
        return ResponseEntity.badRequest().body(
                ResponseType.Fail("VALIDATION_ERROR", message, 400));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ResponseType<?>> handleConstraintViolation(ConstraintViolationException ex) {
        String message = ex.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()
                .orElse("必要參數缺漏或格式不正確");
        return ResponseEntity.badRequest().body(
                ResponseType.Fail("VALIDATION_ERROR", message, 400));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ResponseType<?>> handleIllegalArgument(IllegalArgumentException ex) {
        String message = ex.getMessage() == null ? "Invalid request" : ex.getMessage();
        ResponseType<?> response = ResponseType.Fail("VALIDATION_ERROR", message, HttpStatus.BAD_REQUEST.value());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(CompensationConflictException.class)
    public ResponseEntity<ResponseType<?>> handleCompensationConflict(CompensationConflictException ex) {
        log.warn("Compensation conflict occurred: {}", ex.getMessage());
        ResponseType<?> response = ResponseType.Fail("COMPENSATION_CONFLICT", ex.getMessage(), HttpStatus.CONFLICT.value());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ResponseType<?>> handleOptimisticLockConflict(Exception ex) {
        log.warn("樂觀鎖併發衝突: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(
                ResponseType.Fail("CONCURRENT_MODIFICATION", "資料已被其他操作修改，請重新讀取後再試", 409));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ResponseType<?>> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        if (PersistenceConflictClassifier.isUniqueConstraintViolation(ex)) {
            log.warn("資料庫唯一鍵衝突: {}", ex.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                    ResponseType.Fail("RESOURCE_CONFLICT", "資料唯一性衝突，資源已存在", 409));
        }
        log.error("非唯一鍵資料庫完整性例外", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                ResponseType.Fail("INTERNAL_ERROR", "Internal server error", 500));
    }

    @ExceptionHandler({EntityNotFoundException.class, NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ResponseType<?>> handleNotFound(Exception ex) {
        ResponseType<?> response = ResponseType.Fail("NOT_FOUND", "Not found", HttpStatus.NOT_FOUND.value());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ResponseType<?>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        ResponseType<?> response = ResponseType.Fail("FILE_TOO_LARGE", "上傳檔案超過大小限制 (最大 50MB)", HttpStatus.PAYLOAD_TOO_LARGE.value());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(response);
    }

    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsable(AsyncRequestNotUsableException ex) {
        if (log.isDebugEnabled()) {
            log.debug("Client disconnected: {}", ex.getMessage());
        }
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResponseType<?>> handleException(Exception ex) {
        ResponseType<?> response = ResponseType.Fail("INTERNAL_ERROR", "Internal server error", HttpStatus.INTERNAL_SERVER_ERROR.value());
        log.error("Unexpected error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    private boolean isUpstreamUnavailable(FeignException ex) {
        if (ex instanceof RetryableException
                || ex instanceof FeignException.ServiceUnavailable
                || ex instanceof FeignException.GatewayTimeout) {
            return true;
        }
        Throwable current = ex;
        int depth = 0;
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (current instanceof ConnectException
                    || current instanceof SocketTimeoutException
                    || current instanceof NoRouteToHostException
                    || current instanceof UnknownHostException) {
                return true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
            depth++;
        }
        return false;
    }
}
