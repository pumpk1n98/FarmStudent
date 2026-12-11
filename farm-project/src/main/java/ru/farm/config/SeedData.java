package ru.farm.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.farm.field.*;
import ru.farm.user.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Configuration
@Profile("test")
public class SeedData {
    @Bean
    CommandLineRunner seedFarmData(UserRepository users, FieldRepository fields, PasswordEncoder encoder) {
        return args -> {
            if (users.count() > 0) return;
            User admin = user(users, encoder, "admin", "Администратор фермы", "admin@farm.local", Role.ADMIN);
            User manager = user(users, encoder, "manager", "Иван Петров", "manager@farm.local", Role.MANAGER);
            User worker = user(users, encoder, "worker", "Мария Сидорова", "worker@farm.local", Role.WORKER);
            field(fields, "Северное", "Северный сектор", "42.50", CropType.WHEAT, FieldStatus.ACTIVE, worker);
            field(fields, "Речное", "У реки", "28.00", CropType.SUNFLOWER, FieldStatus.PREPARATION, worker);
            field(fields, "Садовое", "Западный сектор", "17.75", CropType.POTATO, FieldStatus.FALLOW, manager);
            field(fields, "Южное", "Южный сектор", "14.20", CropType.CORN, FieldStatus.HARVESTED, manager);
        };
    }

    private User user(UserRepository repo, PasswordEncoder encoder, String login, String name, String email, Role role) {
        User user = new User();
        user.setUsername(login);
        user.setFullName(name);
        user.setEmail(email);
        user.setPassword(encoder.encode("farm1234"));
        user.setRole(role);
        return repo.save(user);
    }

    private void field(FieldRepository repo, String name, String location, String hectares,
                       CropType crop, FieldStatus status, User worker) {
        Field field = new Field();
        field.setName(name);
        field.setLocation(location);
        field.setAreaHectares(new BigDecimal(hectares));
        field.setCrop(crop);
        field.setStatus(status);
        field.setPlantingDate(LocalDate.now().minusMonths(1));
        field.setExpectedHarvestDate(LocalDate.now().plusMonths(3));
        if (status == FieldStatus.HARVESTED) field.setYieldCentnersPerHectare(new BigDecimal("31.40"));
        field.setWorker(worker);
        repo.save(field);
    }
}
