package com.example.BackendArchitectureLab.Exception;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DuplicateKeyException;

import java.sql.SQLException;

/**
 * 區分資料庫唯一鍵衝突與其他非唯一鍵資料完整性錯誤（如 NOT NULL、長度溢位、檢查約束）。
 */
final class PersistenceConflictClassifier {

    private static final String SQL_STATE_UNIQUE_VIOLATION = "23505";
    private static final String SQL_STATE_INTEGRITY_VIOLATION = "23000";
    private static final int H2_UNIQUE_ERROR_CODE = 23505;
    private static final int MAX_CAUSE_DEPTH = 16;

    private PersistenceConflictClassifier() {
    }

    static boolean isUniqueConstraintViolation(Throwable throwable) {
        if (throwable instanceof DuplicateKeyException) {
            return true;
        }
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth < MAX_CAUSE_DEPTH) {
            if (current instanceof ConstraintViolationException hibernateViolation) {
                ConstraintViolationException.ConstraintKind kind = hibernateViolation.getKind();
                if (kind == ConstraintViolationException.ConstraintKind.UNIQUE) {
                    return true;
                }
                if (kind != null && kind != ConstraintViolationException.ConstraintKind.OTHER) {
                    return false;
                }
                if (isUniqueSqlState(hibernateViolation.getSQLState(), hibernateViolation.getErrorCode())) {
                    return true;
                }
            }
            if (current instanceof SQLException sqlException
                    && isUniqueSqlState(sqlException.getSQLState(), sqlException.getErrorCode())) {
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

    private static boolean isUniqueSqlState(String sqlState, int errorCode) {
        if (SQL_STATE_UNIQUE_VIOLATION.equals(sqlState)) {
            return true;
        }
        return SQL_STATE_INTEGRITY_VIOLATION.equals(sqlState) && errorCode == H2_UNIQUE_ERROR_CODE;
    }
}
