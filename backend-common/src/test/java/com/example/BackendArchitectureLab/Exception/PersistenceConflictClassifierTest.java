package com.example.BackendArchitectureLab.Exception;

import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistenceConflictClassifierTest {

    static ConstraintViolationException createHibernateUniqueViolation(String constraintName) {
        return new ConstraintViolationException(
                "unique violation",
                new SQLException("duplicate"),
                ConstraintKind.UNIQUE,
                constraintName);
    }

    @Test
    void shouldClassifyOnlyUniqueConstraintsAsConflict() {
        DataIntegrityViolationException uniqueEx = new DataIntegrityViolationException(
                "wrapped",
                createHibernateUniqueViolation("uk_skill_name"));
        assertTrue(PersistenceConflictClassifier.isUniqueConstraintViolation(uniqueEx));

        ConstraintViolationException foreignKeyEx = new ConstraintViolationException(
                "fk violation",
                new SQLException("foreign key", "23503"),
                ConstraintKind.OTHER,
                "fk_skill_user");
        DataIntegrityViolationException nonUniqueEx = new DataIntegrityViolationException("wrapped", foreignKeyEx);
        assertFalse(PersistenceConflictClassifier.isUniqueConstraintViolation(nonUniqueEx));
    }
}
