package ru.farm.field;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.farm.user.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class FieldService {
    private static final Logger log = LoggerFactory.getLogger(FieldService.class);
    private final FieldRepository fields;
    private final UserRepository users;

    public FieldService(FieldRepository fields, UserRepository users) {
        this.fields = fields;
        this.users = users;
    }

    public Page<Field> list(String username, String q, FieldStatus status, CropType crop, Long workerId,
                            int page, int size, String sort, String direction) {
        String sortProperty = switch (sort) {
            case "code", "name", "areaHectares", "location", "status", "crop", "plantingDate",
                    "expectedHarvestDate" -> sort;
            default -> "name";
        };
        Sort.Direction order = "desc".equalsIgnoreCase(direction) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Specification<Field> spec = (root, query, cb) -> cb.conjunction();
        if (q != null && !q.isBlank()) {
            String pattern = "%" + escapeLike(q.trim().toLowerCase(Locale.ROOT)) + "%";
            spec = spec.and((root, query, cb) -> cb.or(cb.like(cb.lower(root.get("name")), pattern, '\\'),
                    cb.like(cb.lower(root.get("code")), pattern, '\\')));
        }
        if (status != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        if (crop != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("crop"), crop));
        if (workerId != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("worker").get("id"), workerId));
        User user = current(username);
        if (user.getRole() == Role.WORKER) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("worker").get("id"), user.getId()));
        }
        return fields.findAll(spec, PageRequest.of(page, size, Sort.by(order, sortProperty)));
    }

    public List<Field> mine(String username) {
        return fields.findByWorkerId(current(username).getId());
    }

    public Field get(Long id, String username) {
        Field field = find(id);
        User user = current(username);
        if (user.getRole() == Role.WORKER
                && (field.getWorker() == null || !field.getWorker().getId().equals(user.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Нет доступа к этому участку");
        }
        return field;
    }

    public Field create(FieldCommand request) {
        Field created = save(new Field(), request);
        log.info("Field created");
        return created;
    }

    public Field update(Long id, FieldCommand request) {
        Field updated = save(find(id), request);
        log.info("Field updated");
        return updated;
    }

    public void delete(Long id) {
        Field field = find(id);
        field.setDeleted(true);
        field.setDeletedAt(LocalDate.now());
        fields.save(field);
        log.info("Field soft-deleted");
    }

    public FieldStats stats(String username) {
        User user = current(username);
        List<Field> owned = user.getRole() == Role.WORKER ? fields.findByWorkerId(user.getId()) : fields.findAll();
        BigDecimal total = owned.stream().map(Field::getAreaHectares).reduce(BigDecimal.ZERO, BigDecimal::add);
        long active = owned.stream().filter(f -> f.getStatus() == FieldStatus.ACTIVE).count();
        Map<String, Long> statusCounts = java.util.Arrays.stream(FieldStatus.values()).collect(
                Collectors.toMap(Enum::name,
                        status -> owned.stream().filter(field -> field.getStatus() == status).count()));
        Map<String, Long> cropCounts = java.util.Arrays.stream(CropType.values()).collect(
                Collectors.toMap(Enum::name,
                        crop -> owned.stream().filter(field -> field.getCrop() == crop).count()));
        List<BigDecimal> yields = owned.stream().map(Field::getYieldCentnersPerHectare)
                .filter(Objects::nonNull).toList();
        BigDecimal averageYield = yields.isEmpty() ? null : yields.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(yields.size()), 2, java.math.RoundingMode.HALF_UP);
        return new FieldStats(owned.size(), users.count(), total, averageYield, active,
                owned.stream().filter(f -> f.getStatus() == FieldStatus.FALLOW).count(), statusCounts, cropCounts);
    }

    private Field save(Field field, FieldCommand request) {
        field.setName(request.name().trim());
        field.setLocation(request.location().trim());
        field.setAreaHectares(request.areaHectares());
        field.setCrop(request.crop());
        field.setStatus(request.status());
        field.setPlantingDate(request.plantingDate());
        field.setExpectedHarvestDate(request.expectedHarvestDate());
        field.setYieldCentnersPerHectare(request.yieldCentnersPerHectare());
        if (request.workerId() == null) field.setWorker(null);
        else {
            User worker = users.findById(request.workerId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Сотрудник не найден"));
            if (worker.getRole() != Role.WORKER) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ответственным может быть только работник");
            }
            field.setWorker(worker);
        }
        Field saved = fields.save(field);
        if (saved.getCode() == null) {
            saved.setCode("F-" + String.format("%06d", saved.getId()));
            saved = fields.save(saved);
        }
        return fields.findById(saved.getId()).orElseThrow();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private Field find(Long id) {
        return fields.findById(id).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Участок не найден"));
    }

    private User current(String username) {
        return users.findByUsername(username).orElseThrow();
    }

    public record FieldCommand(@NotBlank @Size(max = 100) String name,
                               @NotBlank @Size(max = 120) String location,
                               @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal areaHectares,
                               @NotNull CropType crop, @NotNull FieldStatus status,
                               LocalDate plantingDate, LocalDate expectedHarvestDate,
                               @DecimalMin("0.00") @Digits(integer = 3, fraction = 2)
                               BigDecimal yieldCentnersPerHectare, Long workerId) {
        @AssertTrue(message = "Дата ожидаемого сбора не может предшествовать дате посева")
        @JsonIgnore
        public boolean isDateRangeValid() {
            boolean orderedDates = plantingDate == null || expectedHarvestDate == null
                    || !expectedHarvestDate.isBefore(plantingDate);
            boolean yieldMatchesStatus = yieldCentnersPerHectare == null || status == FieldStatus.HARVESTED;
            return orderedDates && yieldMatchesStatus;
        }
    }

    public record FieldStats(long fieldCount, long userCount, BigDecimal totalArea, BigDecimal averageYield,
                             long activeCount, long fallowCount,
                             Map<String, Long> byStatus, Map<String, Long> byCrop) {}
}
