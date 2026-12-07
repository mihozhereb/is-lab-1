package ru.mihozhereb.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import ru.mihozhereb.domain.Product;
import ru.mihozhereb.service.AppException;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class ProductImportFile {
    private static final int MAX_MIB = 10;
    private static final int MAX_BYTES = MAX_MIB * 1024 * 1024;

    private static final ObjectReader FILE_READER = JsonConfig.MAPPER.reader()
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final ObjectReader PRODUCT_READER = JsonConfig.MAPPER.readerFor(Product.class)
            .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);

    private final JsonNode rows;

    private ProductImportFile(JsonNode rows) {
        this.rows = rows;
    }

    static ProductImportFile read(InputStream file, long contentLength) {
        checkSize(contentLength);
        JsonNode rows = readJson(file);
        if (rows == null || !rows.isArray() || rows.isEmpty()) {
            throw AppException.badRequest("Файл должен содержать непустой JSON-массив товаров");
        }
        return new ProductImportFile(rows);
    }

    List<Product> products() {
        List<Product> products = new ArrayList<>(rows.size());
        for (JsonNode row : rows) {
            int number = products.size() + 1;
            try {
                validateRow(row);
                products.add(PRODUCT_READER.readValue(row));
            } catch (AppException e) {
                throw e.atImportRecord(number);
            } catch (JsonMappingException e) {
                String field = ErrorMapper.jsonPath(e);
                Map<String, String> fields = field.isEmpty() ? Map.of() : Map.of(field, ErrorMapper.jsonMessage(e));
                throw AppException.badRequest("Некорректное значение в JSON", fields).atImportRecord(number);
            } catch (IOException e) {
                throw AppException.badRequest("Некорректный объект JSON").atImportRecord(number);
            }
        }
        return products;
    }

    private static JsonNode readJson(InputStream file) {
        if (file == null) {
            throw AppException.badRequest("Выберите JSON-файл для импорта");
        }
        try {
            byte[] bytes = file.readNBytes(MAX_BYTES + 1);
            checkSize(bytes.length);
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            return FILE_READER.readTree(json.startsWith("\uFEFF") ? json.substring(1) : json);
        } catch (CharacterCodingException e) {
            throw AppException.badRequest("Файл должен быть сохранён в UTF-8");
        } catch (JsonProcessingException e) {
            String line = e.getLocation() == null ? "" : " Строка " + e.getLocation().getLineNr() + ".";
            throw AppException.badRequest("Некорректный JSON." + line);
        } catch (IOException e) {
            throw AppException.badRequest("Не удалось прочитать файл");
        }
    }

    private static void checkSize(long size) {
        if (size > MAX_BYTES) {
            throw AppException.payloadTooLarge("Размер файла превышает " + MAX_MIB + " МиБ");
        }
    }

    private static void validateRow(JsonNode row) {
        if (!row.isObject()) {
            throw AppException.badRequest("Каждая запись должна быть объектом JSON");
        }
        for (String generated : List.of("id", "creationDate", "version")) {
            if (row.has(generated)) {
                throw invalid(generated, "поле заполняется сервером");
            }
        }
        number(row, "manufactureCost", "", false);
        number(row, "rating", "", true);

        JsonNode coordinates = row.path("coordinates");
        if (isNew(coordinates, "coordinates")) {
            number(coordinates, "x", "coordinates.", false);
            number(coordinates, "y", "coordinates.", true);
        }
        JsonNode manufacturer = row.path("manufacturer");
        if (isNew(manufacturer, "manufacturer")) {
            address(manufacturer.path("postalAddress"), "manufacturer.postalAddress");
            address(manufacturer.path("officialAddress"), "manufacturer.officialAddress");
        }
        JsonNode owner = row.path("owner");
        if (isNew(owner, "owner")) {
            location(owner.path("location"), "owner.location");
        }
    }

    private static boolean isNew(JsonNode node, String path) {
        if (!node.isObject()) {
            return false;
        }
        JsonNode id = node.path("id");
        if (id.isMissingNode() || id.isNull()) {
            return true;
        }
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0) {
            throw invalid(path + ".id", "ожидается целое положительное число");
        }
        return false;
    }

    private static void address(JsonNode node, String path) {
        if (isNew(node, path)) {
            location(node.path("town"), path + ".town");
        }
    }

    private static void location(JsonNode node, String path) {
        if (isNew(node, path)) {
            number(node, "x", path + ".", true);
            number(node, "y", path + ".", true);
        }
    }

    private static void number(JsonNode node, String field, String path, boolean singlePrecision) {
        try {
            BigDecimal number = new BigDecimal(node.path(field).asText());
            if (singlePrecision ? Float.isFinite(number.floatValue()) : Double.isFinite(number.doubleValue())) {
                return;
            }
        } catch (NumberFormatException ignored) {
            // Не задано или число имеет неверный формат.
        }
        throw invalid(path + field, "ожидается конечное число");
    }

    private static AppException invalid(String field, String error) {
        return AppException.badRequest("Проверьте введённые значения", Map.of(field, error));
    }
}
