package ru.mihozhereb.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import ru.mihozhereb.domain.AppUser;
import ru.mihozhereb.domain.ImportOperation;
import ru.mihozhereb.domain.Product;
import ru.mihozhereb.repository.Repository;

import java.util.List;
import java.util.Map;

@ApplicationScoped
@Transactional
public class ProductImportService {
    @Inject
    Repository repository;
    @Inject
    EntityService entities;
    @Inject
    AuthService auth;

    public ImportOperation importProducts(String username, List<Product> products) {
        int count = entities.createProducts(products);
        ImportOperation operation = new ImportOperation(username, count);
        repository.persist(operation);
        return operation;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void recordFailure(String username) {
        repository.persist(new ImportOperation(username, null));
    }

    public Repository.Page<ImportOperation> history(String username, int page, int size) {
        AppUser user = auth.currentUser(username);
        Map<String, String> filters = user.getRole() == AppUser.Role.ADMIN
                ? Map.of() : Map.of("username", user.getUsername());
        int pageSize = Math.max(1, Math.min(size, EntityService.MAX_PAGE_SIZE));
        int pageNumber = Math.max(1, Math.min(page, Integer.MAX_VALUE / pageSize));
        return repository.page(ImportOperation.class, pageNumber, pageSize, "id", true, filters);
    }
}
