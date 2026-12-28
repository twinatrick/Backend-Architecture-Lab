package com.example.BackendArchitectureLab.Exception;

/**
 * 領域資源狀態或唯一性衝突例外，統一映射為 HTTP 409 Conflict。
 */
public class ResourceConflictException extends AppException {

    public ResourceConflictException(String message) {
        super("RESOURCE_CONFLICT", message, 409);
    }

    public ResourceConflictException(String errorType, String message) {
        super(errorType, message, 409);
    }

    public static ResourceConflictException duplicateName(String message) {
        return new ResourceConflictException("DUPLICATE_NAME", message);
    }
}
