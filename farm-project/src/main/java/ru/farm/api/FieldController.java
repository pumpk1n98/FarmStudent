package ru.farm.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import ru.farm.field.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/fields")
@Validated
@Tag(name = "Участки", description = "Просмотр и управление сельскохозяйственными участками")
@SecurityRequirement(name = "bearerAuth")
public class FieldController {
    private final FieldService fieldService;

    public FieldController(FieldService fieldService) {
        this.fieldService = fieldService;
    }

    @GetMapping
    @Operation(summary = "Получить список участков",
            description = "Возвращает страницу участков с поиском, фильтрами и разрешённой сортировкой.")
    public PageResponse<FieldView> list(@AuthenticationPrincipal UserDetails principal,
                                        @RequestParam(required = false) @Parameter(description = "Поиск по названию или коду участка") String q,
                                        @RequestParam(required = false) @Parameter(description = "Фильтр по статусу участка") FieldStatus status,
                                        @RequestParam(required = false) @Parameter(description = "Фильтр по выращиваемой культуре") CropType crop,
                                        @RequestParam(required = false) @Parameter(description = "Фильтр по идентификатору назначенного работника") Long workerId,
                                        @RequestParam(defaultValue = "0") @Min(0) @Parameter(description = "Номер страницы, начиная с нуля") int page,
                                        @RequestParam(defaultValue = "10") @Min(1) @Max(100) @Parameter(description = "Размер страницы (от 1 до 100)") int size,
                                        @RequestParam(defaultValue = "name") @Parameter(description = "Поле сортировки из разрешённого списка") String sort,
                                        @RequestParam(defaultValue = "asc") @Parameter(description = "Направление сортировки: asc или desc") String direction) {
        Page<Field> result = fieldService.list(principal.getUsername(), q, status, crop, workerId,
                page, size, sort, direction);
        Page<FieldView> views = result.map(FieldView::of);
        return new PageResponse<>(views.getContent(), views.getNumber(), views.getSize(),
                views.getTotalElements(), views.getTotalPages(), views.hasNext());
    }

    @GetMapping("/mine")
    @Operation(summary = "Получить назначенные участки",
            description = "Возвращает участки, назначенные текущему пользователю.")
    public List<FieldView> mine(@AuthenticationPrincipal UserDetails principal) {
        return fieldService.mine(principal.getUsername()).stream().map(FieldView::of).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Получить участок по идентификатору")
    public FieldView get(@PathVariable Long id, @AuthenticationPrincipal UserDetails principal) {
        return FieldView.of(fieldService.get(id, principal.getUsername()));
    }

    @PostMapping
    @Operation(summary = "Создать участок", description = "Доступно менеджеру и администратору.")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public FieldView create(@Valid @RequestBody FieldService.FieldCommand request) {
        return FieldView.of(fieldService.create(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Изменить участок", description = "Доступно менеджеру и администратору.")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    public FieldView update(@PathVariable Long id, @Valid @RequestBody FieldService.FieldCommand request) {
        return FieldView.of(fieldService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Удалить участок", description = "Выполняет логическое удаление; доступно менеджеру и администратору.")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        fieldService.delete(id);
    }

    @GetMapping("/stats")
    @Operation(summary = "Получить сводную статистику",
            description = "Возвращает показатели участков текущего пользователя.")
    public Stats stats(@AuthenticationPrincipal UserDetails principal) {
        FieldService.FieldStats stats = fieldService.stats(principal.getUsername());
        return new Stats(stats.fieldCount(), stats.userCount(), stats.totalArea(), stats.averageYield(),
                stats.activeCount(), stats.fallowCount(), stats.byStatus(), stats.byCrop());
    }

    public record FieldView(Long id, String code, String name, String location, BigDecimal areaHectares,
                            BigDecimal yieldCentnersPerHectare,
                            CropType crop, FieldStatus status, LocalDate plantingDate,
                            LocalDate expectedHarvestDate, String notes, Long workerId,
                            String workerName) {
        static FieldView of(Field f) {
            return new FieldView(f.getId(), f.getCode(), f.getName(), f.getLocation(), f.getAreaHectares(),
                    f.getYieldCentnersPerHectare(),
                    f.getCrop(), f.getStatus(), f.getPlantingDate(), f.getExpectedHarvestDate(),
                    f.getNotes(), f.getWorker() == null ? null : f.getWorker().getId(),
                    f.getWorker() == null ? null : f.getWorker().getFullName());
        }
    }

    public record Stats(long fieldCount, long userCount, BigDecimal totalArea, BigDecimal averageYield,
                        long activeCount, long fallowCount,
                        Map<String, Long> byStatus, Map<String, Long> byCrop) {}

    public record PageResponse<T>(List<T> content, int number, int size, long totalElements,
                                  int totalPages, boolean hasNext) {}
}
