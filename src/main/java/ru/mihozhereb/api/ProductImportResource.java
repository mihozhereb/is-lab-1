package ru.mihozhereb.api;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import ru.mihozhereb.domain.ImportOperation;
import ru.mihozhereb.repository.Repository;
import ru.mihozhereb.service.AuthService;
import ru.mihozhereb.service.ProductImportService;

import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

@Path("/imports")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class ProductImportResource {
    private static final Logger LOG = Logger.getLogger(ProductImportResource.class.getName());

    @Inject
    ProductImportService imports;
    @Inject
    AuthService auth;
    @Context
    HttpServletRequest request;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response upload(InputStream file) {
        String username = auth.currentUser(AuthResource.sessionUsername(request)).getUsername();
        try {
            ProductImportFile upload = ProductImportFile.read(file, request.getContentLengthLong());
            ImportOperation operation = SerializationRetry.create(() -> imports.importProducts(username, upload.products()));
            return Response.status(Response.Status.CREATED).entity(operation).build();
        } catch (RuntimeException error) {
            try {
                imports.recordFailure(username);
            } catch (Exception failure) {
                LOG.log(Level.WARNING, "Не удалось записать неуспешную попытку импорта", failure);
            }
            throw error;
        }
    }

    @GET
    public Repository.Page<ImportOperation> history(@QueryParam("page") @DefaultValue("1") int page,
                                                    @QueryParam("size") @DefaultValue("10") int size) {
        return imports.history(AuthResource.sessionUsername(request), page, size);
    }
}
