package ru.farm.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.farm.security.AuthenticationService;
import ru.farm.security.JwtService;
import ru.farm.user.UserService;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Аутентификация", description = "Вход в систему и управление паролем учётной записи")
public class AuthController {
    private final AuthenticationService authenticationService;
    private final JwtService jwtService;
    private final UserService userService;

    public AuthController(AuthenticationService authenticationService, JwtService jwtService,
                          UserService userService) {
        this.authenticationService = authenticationService;
        this.jwtService = jwtService;
        this.userService = userService;
    }

    @PostMapping("/login")
    @Operation(summary = "Войти в систему", description = "Проверяет учётные данные и возвращает JWT.")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        var user = authenticationService.authenticate(request.username(), request.password());
        return new LoginResponse(jwtService.issue(user.getUsername(), user.getRole().name()),
                UserView.of(user));
    }

    @PutMapping("/password")
    @Operation(summary = "Изменить свой пароль",
            description = "Требует текущий пароль и подтверждение нового.",
            security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               java.security.Principal principal) {
        userService.changePassword(principal.getName(), request.currentPassword(), request.newPassword(),
                request.confirmPassword());
        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank String newPassword,
                                        @NotBlank String confirmPassword) {}
    public record LoginResponse(String token, UserView user) {}
    public record UserView(Long id, String username, String fullName, String email, String role) {
        public static UserView of(ru.farm.user.User user) {
            return new UserView(user.getId(), user.getUsername(), user.getFullName(), user.getEmail(),
                    user.getRole().name());
        }
    }
}
