package ru.farm.config;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;
import ru.farm.user.UserRepository;
import ru.farm.user.UserService;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InitialAdminBootstrapTests {
    @Test
    void createsFirstAdminWithNormalizedIdentity() throws Exception {
        UserRepository users = mock(UserRepository.class);
        UserService userService = mock(UserService.class);
        when(users.count()).thenReturn(0L);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            new InitialAdminBootstrap(users, userService, factory.getValidator(),
                    " admin ", " Farm Administrator ", "ADMIN@EXAMPLE.ORG", "strong-password").run();
        }

        var command = org.mockito.ArgumentCaptor.forClass(UserService.CreateUserCommand.class);
        verify(userService).create(command.capture());
        assertEquals(" admin ", command.getValue().username());
        assertEquals(" Farm Administrator ", command.getValue().fullName());
        assertEquals("ADMIN@EXAMPLE.ORG", command.getValue().email());
        assertEquals("strong-password", command.getValue().password());
    }

    @Test
    void startsWithoutBootstrapCredentialsWhenUsersAlreadyExist() throws Exception {
        UserRepository users = mock(UserRepository.class);
        UserService userService = mock(UserService.class);
        when(users.count()).thenReturn(1L);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            new InitialAdminBootstrap(users, userService, factory.getValidator(), "", "", "", "").run();
        }

        verifyNoInteractions(userService);
    }

    @Test
    void rejectsEmptyDatabaseWithoutBootstrapCredentials() {
        UserRepository users = mock(UserRepository.class);
        when(users.count()).thenReturn(0L);
        UserService userService = mock(UserService.class);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> new InitialAdminBootstrap(users, userService,
                            factory.getValidator(), "", "", "", "").run());
            assertTrue(error.getMessage().contains("INITIAL_ADMIN_*"));
            assertTrue(error.getMessage().contains("username"));
            assertTrue(error.getMessage().contains("password"));
        }

        verifyNoInteractions(userService);
    }

    @Test
    void rejectsMissingOrInvalidBootstrapCredentialsWithoutLeakingValues() {
        UserRepository users = mock(UserRepository.class);
        when(users.count()).thenReturn(0L);
        UserService userService = mock(UserService.class);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> new InitialAdminBootstrap(users, userService,
                            factory.getValidator(), "", "", "bad-email", "short-secret").run());
            assertTrue(error.getMessage().contains("username"));
            assertTrue(error.getMessage().contains("email"));
            assertFalse(error.getMessage().contains("short-secret"));
        }

        verifyNoInteractions(userService);
    }
}
