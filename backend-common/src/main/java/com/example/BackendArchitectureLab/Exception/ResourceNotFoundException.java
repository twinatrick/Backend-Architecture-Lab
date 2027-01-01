package com.example.BackendArchitectureLab.Exception;

/**
 * 領域資源查無例外，統一映射為 HTTP 404 NOT_FOUND。
 */
public class ResourceNotFoundException extends AppException {

    public ResourceNotFoundException(String message) {
        super("NOT_FOUND", message, 404);
    }

    public ResourceNotFoundException(String errorType, String message) {
        super(errorType, message, 404);
    }
}
