package ru.farm.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Service
public class UserService {
    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private final UserRepository users;
    private final PasswordEncoder passwords;

    public UserService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    public List<User> list() {
        return users.findAll();
    }

    public User create(CreateUserCommand request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByUsername(username) || users.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Логин или email уже используется");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Пароль не должен превышать 72 байта в кодировке UTF-8");
        }

        User user = new User();
        user.setUsername(username);
        user.setFullName(request.fullName().trim());
        user.setEmail(email);
        user.setPassword(passwords.encode(request.password()));
        user.setRole(request.role());
        User created = users.save(user);
        log.info("User account created with role {}", created.getRole());
        return created;
    }

    @Transactional
    public User updateRole(Long id, Role role) {
        User user = users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        if (user.isEnabled() && user.getRole() == Role.ADMIN && role != Role.ADMIN
                && users.findActiveByRoleForUpdate(Role.ADMIN).size() <= 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Нельзя понизить роль последнего активного администратора");
        }
        user.setRole(role);
        User updated = users.save(user);
        log.info("User role updated to {}", updated.getRole());
        return updated;
    }

    public void changePassword(String username, String currentPassword, String newPassword,
                               String confirmPassword) {
        User user = users.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        if (currentPassword.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(currentPassword, user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Текущий пароль указан неверно");
        }

        int passwordBytes = newPassword.getBytes(StandardCharsets.UTF_8).length;
        if (passwordBytes < 8 || passwordBytes > 72) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Новый пароль должен занимать от 8 до 72 байт в кодировке UTF-8");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Новый пароль и подтверждение не совпадают");
        }

        user.setPassword(passwords.encode(newPassword));
        users.save(user);
        log.info("Password changed for authenticated account");
    }

    public record CreateUserCommand(@NotBlank @Size(max = 60) String username,
                                    @NotBlank @Size(max = 120) String fullName,
                                    @NotBlank @Email @Size(max = 160) String email,
                                    @NotBlank @Size(min = 8, max = 72) String password,
                                    @NotNull Role role) {}
}
