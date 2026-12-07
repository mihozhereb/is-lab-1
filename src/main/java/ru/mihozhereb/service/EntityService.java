package ru.mihozhereb.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ru.mihozhereb.domain.Coordinates;
import ru.mihozhereb.domain.Product;
import ru.mihozhereb.repository.Repository;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Управление объектами любого класса модели (Product, Coordinates, Organization, Person, Address, Location).
 */
@ApplicationScoped
@Transactional
public class EntityService {
    public static final int MAX_PAGE_SIZE = 100;

    @Inject
    Repository repository;
    @Inject
    Validator validator;
    @Inject
    Event<EntityChange> events;

    public <T> Repository.Page<T> page(Class<T> type, int page, int size, String sort, boolean descending,
                                       Map<String, String> filters) {
        try {
            return repository.page(type, Math.max(1, page), Math.min(MAX_PAGE_SIZE, Math.max(1, size)), sort, descending, filters);
        } catch (IllegalArgumentException e) {
            throw AppException.badRequest("Неверный параметр сортировки или фильтра: " + e.getMessage());
        }
    }

    public <T> List<T> all(Class<T> type) {
        return repository.all(type);
    }

    public <T> T get(Class<T> type, long id) {
        return repository.find(type, id)
                .orElseThrow(() -> AppException.notFound(type.getSimpleName() + " с id " + id + " не найден"));
    }

    public <T> T create(T entity) {
        if (entity instanceof Product || entity instanceof Coordinates) {
            repository.useSerializableIsolation();
        }
        return persistNew(entity, null);
    }

    public int createProducts(List<Product> products) {
        repository.useSerializableIsolation();
        Set<BigDecimal> sums = products.stream().anyMatch(product -> newCoordinates(product) != null)
                ? coordinateSums(null) : null;
        int number = 0;
        for (Product product : products) {
            number++;
            try {
                persistNew(product, sums);
            } catch (AppException e) {
                throw e.atImportRecord(number);
            }
        }
        return number;
    }

    private <T> T persistNew(T entity, Set<BigDecimal> sums) {
        List<Object> created = prepare(entity, null, sums);
        repository.persist(entity);
        fireCreated(created);
        events.fire(EntityChange.of(entity, "created", repository.id(entity)));
        return entity;
    }

    public <T> T update(Class<T> type, long id, T input, Long expectedVersion) {
        isolateWrite(type);
        T entity = get(type, id);
        checkVersion(entity, expectedVersion);
        List<Object> created = prepare(input, id, null);
        created.forEach(repository::persist);
        repository.copyState(input, entity);
        repository.flush();
        fireCreated(created);
        events.fire(EntityChange.of(entity, "updated", id));
        return entity;
    }

    public void delete(Class<?> type, long id, Long expectedVersion) {
        isolateWrite(type);
        Object entity = get(type, id);
        checkVersion(entity, expectedVersion);
        List<String> usages = repository.usages(entity);
        if (!usages.isEmpty()) {
            throw AppException.conflict("Удаление отменено: с " + type.getSimpleName() + " #" + id
                    + " связаны другие объекты (" + String.join("; ", usages) + ")");
        }
        repository.remove(entity);
        events.fire(EntityChange.of(entity, "deleted", id));
    }

    private void isolateWrite(Class<?> type) {
        if (type == Product.class || type == Coordinates.class) {
            repository.useSerializableIsolation();
        }
    }

    private static void checkVersion(Object entity, Long expectedVersion) {
        if (expectedVersion != null && entity instanceof Product product && !expectedVersion.equals(product.getVersion())) {
            throw AppException.conflict("Товар уже изменён. Обновите данные и повторите операцию");
        }
    }

    /**
     * @return новые связанные объекты
     */
    private List<Object> prepare(Object entity, Long id, Set<BigDecimal> batchSums) {
        if (entity == null) {
            throw AppException.badRequest("Тело запроса не может быть пустым");
        }
        Map<String, Object> missing = new LinkedHashMap<>();
        List<Object> created = repository.resolveReferences(entity, "", missing);
        if (!missing.isEmpty()) {
            Map<String, String> errors = new LinkedHashMap<>();
            missing.forEach((path, missingId) -> errors.put(path, "объект с id " + missingId + " не найден"));
            throw AppException.badRequest("Связанный объект не найден", errors);
        }
        if (entity instanceof Product product && "".equals(product.getPartNumber())) {
            product.setPartNumber(null); // пустой partNumber — «не задан»
        }
        Coordinates coordinates = entity instanceof Coordinates direct ? direct
                : entity instanceof Product product ? newCoordinates(product) : null;
        String coordinatePath = entity instanceof Product ? "coordinates." : "";
        if (coordinates != null && !finite(coordinates)) {
            Map<String, String> fields = new LinkedHashMap<>();
            if (!Double.isFinite(coordinates.getX())) {
                fields.put(coordinatePath + "x", "значение должно быть конечным числом");
            }
            if (!Float.isFinite(coordinates.getY())) {
                fields.put(coordinatePath + "y", "значение должно быть конечным числом");
            }
            throw AppException.badRequest("Проверьте введённые значения", fields);
        }
        Map<String, String> errors = new TreeMap<>();
        for (ConstraintViolation<Object> violation : validator.validate(entity)) {
            errors.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage());
        }
        if (!errors.isEmpty()) {
            throw AppException.badRequest("Проверьте введённые значения", errors);
        }
        if (entity instanceof Product product && product.getManufacturer().getId() != null
                && repository.productExists(product.getName(), product.getManufacturer().getId(), id == null ? 0 : id)) {
            throw AppException.conflict("У этого производителя уже есть продукт с таким названием",
                    Map.of("name", "название уже используется у этого производителя"));
        }
        if (entity instanceof Product product && product.getPartNumber() != null) {
            repository.findBy(Product.class, "partNumber", product.getPartNumber())
                    .filter(other -> id == null || other.getId() != id)
                    .ifPresent(other -> {
                        throw AppException.badRequest("Проверьте введённые значения", Map.of("partNumber",
                                "значение должно быть уникальным: уже используется у Product #" + other.getId()));
                    });
        }
        if (coordinates != null) {
            Set<BigDecimal> sums = batchSums != null ? batchSums : coordinateSums(entity instanceof Coordinates ? id : null);
            if (!sums.add(coordinateSum(coordinates))) {
                throw AppException.conflict("Сумма координат уже используется",
                        Map.of(coordinatePath + "x", "сумма x и y должна быть уникальна"));
            }
        }
        return created;
    }

    private static Coordinates newCoordinates(Product product) {
        Coordinates coordinates = product.getCoordinates();
        return coordinates != null && coordinates.getId() == null ? coordinates : null;
    }

    private Set<BigDecimal> coordinateSums(Long excludedId) {
        Set<BigDecimal> sums = new HashSet<>();
        for (Coordinates coordinates : repository.all(Coordinates.class)) {
            if (!coordinates.getId().equals(excludedId) && finite(coordinates)) {
                sums.add(coordinateSum(coordinates));
            }
        }
        return sums;
    }

    private static boolean finite(Coordinates coordinates) {
        return Double.isFinite(coordinates.getX()) && Float.isFinite(coordinates.getY());
    }

    static BigDecimal coordinateSum(Coordinates coordinates) {
        return BigDecimal.valueOf(coordinates.getX())
                .add(new BigDecimal(Float.toString(coordinates.getY())))
                .stripTrailingZeros();
    }

    private void fireCreated(List<Object> created) {
        created.forEach(entity -> events.fire(EntityChange.of(entity, "created", repository.id(entity))));
    }
}
