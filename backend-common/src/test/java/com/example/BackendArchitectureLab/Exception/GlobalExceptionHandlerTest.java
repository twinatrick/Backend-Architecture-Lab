package com.example.BackendArchitectureLab.Exception;

import com.example.BackendArchitectureLab.Vo.ResponseType;
import feign.FeignException;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import feign.RetryableException;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void resourceNotFoundAndConflictShouldUseExplicitDomainExceptionsWithoutStringSniffing() {
        ResponseEntity<ResponseType<?>> notFound = handler.handleAppException(
                new ResourceNotFoundException("找不到指定的技能"));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
        assertNotNull(notFound.getBody());
        assertEquals(404, notFound.getBody().getCode());
        assertEquals("NOT_FOUND", notFound.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> duplicateName = handler.handleAppException(
                ResourceConflictException.duplicateName("Name already exists"));
        assertEquals(HttpStatus.CONFLICT, duplicateName.getStatusCode());
        assertNotNull(duplicateName.getBody());
        assertEquals(409, duplicateName.getBody().getCode());
        assertEquals("DUPLICATE_NAME", duplicateName.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> generalConflict = handler.handleAppException(
                new ResourceConflictException("Skill level is already in use"));
        assertEquals(HttpStatus.CONFLICT, generalConflict.getStatusCode());
        assertNotNull(generalConflict.getBody());
        assertEquals(409, generalConflict.getBody().getCode());
        assertEquals("RESOURCE_CONFLICT", generalConflict.getBody().getErrorType());

        // 移除硬編碼字串比對後，IllegalArgumentException 一律維持 400 參數驗證語意
        ResponseEntity<ResponseType<?>> illegalArg = handler.handleIllegalArgument(
                new IllegalArgumentException("Name already exists"));
        assertEquals(HttpStatus.BAD_REQUEST, illegalArg.getStatusCode());
        assertNotNull(illegalArg.getBody());
        assertEquals(400, illegalArg.getBody().getCode());
        assertEquals("VALIDATION_ERROR", illegalArg.getBody().getErrorType());
    }

    @Test
    void handleIllegalArgument_shouldReturn400WithOriginalMessage_whenValidationError() {
        IllegalArgumentException ex = new IllegalArgumentException("Level value must be greater than 0");

        ResponseEntity<ResponseType<?>> response = handler.handleIllegalArgument(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getCode());
        assertEquals("VALIDATION_ERROR", response.getBody().getErrorType());
        assertEquals("Level value must be greater than 0", response.getBody().getMessage());
    }

    @Test
    void handleFramework4xxAndSecurityExceptions_shouldNotFallInto500() throws Exception {
        ResponseEntity<ResponseType<?>> methodNotAllowed = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("GET"));
        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, methodNotAllowed.getStatusCode());
        assertEquals(405, methodNotAllowed.getBody().getCode());

        ResponseEntity<ResponseType<?>> malformedBody = handler.handleMessageNotReadable(
                new HttpMessageNotReadableException("Invalid JSON"));
        assertEquals(HttpStatus.BAD_REQUEST, malformedBody.getStatusCode());
        assertEquals("MALFORMED_REQUEST_BODY", malformedBody.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> unsupportedMedia = handler.handleMediaTypeNotSupported(
                new HttpMediaTypeNotSupportedException("application/xml"));
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, unsupportedMedia.getStatusCode());
        assertEquals(415, unsupportedMedia.getBody().getCode());

        ResponseEntity<ResponseType<?>> notAcceptable = handler.handleMediaTypeNotAcceptable(
                new HttpMediaTypeNotAcceptableException(List.of(MediaType.APPLICATION_JSON)));
        assertEquals(HttpStatus.NOT_ACCEPTABLE, notAcceptable.getStatusCode());
        assertEquals(406, notAcceptable.getBody().getCode());

        ResponseEntity<ResponseType<?>> typeMismatch = handler.handleInvalidParameter(
                new TypeMismatchException("not-a-uuid", UUID.class));
        assertEquals(HttpStatus.BAD_REQUEST, typeMismatch.getStatusCode());
        assertEquals("VALIDATION_ERROR", typeMismatch.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> constraintViolation = handler.handleConstraintViolation(
                new ConstraintViolationException("page must be >= 0", Set.of()));
        assertEquals(HttpStatus.BAD_REQUEST, constraintViolation.getStatusCode());
        assertEquals("VALIDATION_ERROR", constraintViolation.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> missingHeader = handler.handleInvalidParameter(
                new MissingRequestHeaderException("X-Tenant-Id",
                        new MethodParameter(
                                SampleController.class.getDeclaredMethod("ping", String.class), 0)));
        assertEquals(HttpStatus.BAD_REQUEST, missingHeader.getStatusCode());

        ResponseEntity<ResponseType<?>> noResource = handler.handleNotFound(
                new NoResourceFoundException(HttpMethod.GET, "unknown/path"));
        assertEquals(HttpStatus.NOT_FOUND, noResource.getStatusCode());
        assertEquals("NOT_FOUND", noResource.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> unauthenticated = handler.handleAuthenticationException(
                new BadCredentialsException("bad token"));
        assertEquals(HttpStatus.UNAUTHORIZED, unauthenticated.getStatusCode());
        assertEquals("AUTH_ERROR", unauthenticated.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> forbidden = handler.handleAccessDenied(
                new AccessDeniedException("not owner"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
        assertEquals("FORBIDDEN", forbidden.getBody().getErrorType());
    }

    @Test
    void databaseUniqueAndOptimisticLockShouldReturn409WhileOtherIntegrityFailuresRemain500() {
        ResponseEntity<ResponseType<?>> duplicateKey = handler.handleDataIntegrityViolation(
                new DuplicateKeyException("duplicate key value violates unique constraint users_email_key"));
        assertEquals(HttpStatus.CONFLICT, duplicateKey.getStatusCode());
        assertEquals("RESOURCE_CONFLICT", duplicateKey.getBody().getErrorType());
        assertFalse(duplicateKey.getBody().getMessage().contains("users_email_key"));

        DataIntegrityViolationException sqlStateUnique = new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException("Unique index or primary key violation: uk_role_name", "23505"));
        ResponseEntity<ResponseType<?>> unique23505 = handler.handleDataIntegrityViolation(sqlStateUnique);
        assertEquals(HttpStatus.CONFLICT, unique23505.getStatusCode());
        assertEquals("RESOURCE_CONFLICT", unique23505.getBody().getErrorType());
        assertFalse(unique23505.getBody().getMessage().contains("uk_role_name"));

        ResponseEntity<ResponseType<?>> hibernateUniqueResp = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException(
                        "wrapped",
                        PersistenceConflictClassifierTest.createHibernateUniqueViolation("uk_skill_name")));
        assertEquals(HttpStatus.CONFLICT, hibernateUniqueResp.getStatusCode());
        assertEquals("RESOURCE_CONFLICT", hibernateUniqueResp.getBody().getErrorType());

        // 非唯一鍵（如 23502 NOT NULL、22001 長度溢位）不可盲映射成 409，且不外洩底層 SQL
        DataIntegrityViolationException notNullViolation = new DataIntegrityViolationException(
                "not-null property references a null value",
                new SQLException("null value in column secret_table.col violates not-null constraint", "23502"));
        ResponseEntity<ResponseType<?>> nonUniqueResp = handler.handleDataIntegrityViolation(notNullViolation);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, nonUniqueResp.getStatusCode());
        assertEquals("INTERNAL_ERROR", nonUniqueResp.getBody().getErrorType());
        assertFalse(nonUniqueResp.getBody().getMessage().contains("secret_table"));

        ResponseEntity<ResponseType<?>> springOptimistic = handler.handleOptimisticLockConflict(
                new ObjectOptimisticLockingFailureException("Project", UUID.randomUUID()));
        assertEquals(HttpStatus.CONFLICT, springOptimistic.getStatusCode());
        assertEquals("CONCURRENT_MODIFICATION", springOptimistic.getBody().getErrorType());

        ResponseEntity<ResponseType<?>> jpaOptimistic = handler.handleOptimisticLockConflict(
                new OptimisticLockException("Row was updated or deleted by another transaction"));
        assertEquals(HttpStatus.CONFLICT, jpaOptimistic.getStatusCode());
        assertEquals("CONCURRENT_MODIFICATION", jpaOptimistic.getBody().getErrorType());
    }

    @Test
    void feignDownstreamFailuresShouldBeIsolatedAtServiceBoundaryWithoutLeaking4xxOrBody() {
        Request feignReq = Request.create(
                Request.HttpMethod.GET,
                "http://iam-service/users/inner/exists/123",
                Map.of(),
                null,
                new RequestTemplate());

        FeignException downstream404 = FeignException.errorStatus("exists", Response.builder()
                .status(404)
                .reason("Not Found")
                .request(feignReq)
                .headers(Map.of())
                .body("internal stacktrace details", StandardCharsets.UTF_8)
                .build());
        ResponseEntity<ResponseType<?>> unmapped4xx = handler.handleUpstreamFailure(downstream404);
        assertEquals(HttpStatus.BAD_GATEWAY, unmapped4xx.getStatusCode());
        assertEquals("UPSTREAM_ERROR", unmapped4xx.getBody().getErrorType());
        assertFalse(unmapped4xx.getBody().getMessage().contains("stacktrace"));

        RetryableException connectFailure = new RetryableException(
                -1,
                "Connection refused",
                Request.HttpMethod.GET,
                new ConnectException("Connection refused"),
                (Long) null,
                feignReq);
        ResponseEntity<ResponseType<?>> unavailable = handler.handleUpstreamFailure(connectFailure);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, unavailable.getStatusCode());
        assertEquals("UPSTREAM_UNAVAILABLE", unavailable.getBody().getErrorType());
        assertFalse(unavailable.getBody().getMessage().contains("iam-service"));
    }

    private static final class SampleController {
        @SuppressWarnings("unused")
        void ping(String header) {
        }
    }
}
