package ru.mihozhereb.api;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;

/** Повторяет создание с новым входом и новой транзакцией после отката PostgreSQL. */
final class SerializationRetry {
    private static final int MAX_ATTEMPTS = 4;

    private SerializationRetry() {
    }

    static <T> T create(Supplier<T> operation) {
        for (int attempt = 1; ; attempt++) {
            try {
                return operation.get();
            } catch (Exception error) {
                if (attempt == MAX_ATTEMPTS || !hasSqlState(error, "40001")) {
                    if (error instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    throw new IllegalStateException(error);
                }
            }
        }
    }

    static boolean hasSqlState(Throwable error, String... states) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Throwable> pending = new ArrayDeque<>();
        pending.add(error);
        while (!pending.isEmpty()) {
            Throwable current = pending.removeFirst();
            if (!visited.add(current)) {
                continue;
            }
            if (current instanceof SQLException sql) {
                if (Arrays.asList(states).contains(sql.getSQLState())) {
                    return true;
                }
                if (sql.getNextException() != null) {
                    pending.add(sql.getNextException());
                }
            }
            if (current.getCause() != null) {
                pending.add(current.getCause());
            }
            // WildFly может поместить ошибку JDBC при фиксации в suppressed у RollbackException.
            Collections.addAll(pending, current.getSuppressed());
        }
        return false;
    }
}
