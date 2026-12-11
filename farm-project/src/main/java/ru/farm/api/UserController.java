package ru.farm.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ru.farm.user.Role;
import ru.farm.user.UserService;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
@Tag(name = "Пользователи", description = "Просмотр сотрудников и администрирование учётных записей")
@SecurityRequirement(name = "bearerAuth")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(summary = "Получить список пользователей", description = "Доступно менеджеру и администратору.")
    public List<AuthController.UserView> list() {
        return userService.list().stream().map(AuthController.UserView::of).toList();
    }

    @PostMapping
    @Operation(summary = "Создать пользователя", description = "Доступно только администратору.")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthController.UserView create(@Valid @RequestBody UserService.CreateUserCommand request) {
        return AuthController.UserView.of(userService.create(request));
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Изменить роль пользователя", description = "Доступно только администратору.")
    @PreAuthorize("hasRole('ADMIN')")
    public AuthController.UserView updateRole(@PathVariable Long id, @Valid @RequestBody RoleRequest request) {
        return AuthController.UserView.of(userService.updateRole(id, request.role()));
    }

    public record RoleRequest(@NotNull Role role) {}
}
