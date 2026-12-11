package ru.farm.config;

import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import ru.farm.user.Role;
import ru.farm.user.UserRepository;
import ru.farm.user.UserService;

import java.util.TreeSet;
import java.util.stream.Collectors;

@Component
@Profile("!test")
public class InitialAdminBootstrap implements CommandLineRunner {
    private final UserRepository users;
    private final UserService userService;
    private final Validator validator;
    private final String username;
    private final String fullName;
    private final String email;
    private final String password;

    public InitialAdminBootstrap(
            UserRepository users,
            UserService userService,
            Validator validator,
            @Value("${INITIAL_ADMIN_USERNAME:}") String username,
            @Value("${INITIAL_ADMIN_FULL_NAME:}") String fullName,
            @Value("${INITIAL_ADMIN_EMAIL:}") String email,
            @Value("${INITIAL_ADMIN_PASSWORD:}") String password) {
        this.users = users;
        this.userService = userService;
        this.validator = validator;
        this.username = username;
        this.fullName = fullName;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(String... args) {
        if (users.count() > 0) return;

        UserService.CreateUserCommand request =
                new UserService.CreateUserCommand(username, fullName, email, password, Role.ADMIN);
        TreeSet<String> invalidProperties = validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toCollection(TreeSet::new));
        if (!invalidProperties.isEmpty()) {
            throw new IllegalStateException("Initial admin configuration is invalid; set INITIAL_ADMIN_* for an empty database: "
                    + String.join(", ", invalidProperties));
        }
        userService.create(request);
    }
}
