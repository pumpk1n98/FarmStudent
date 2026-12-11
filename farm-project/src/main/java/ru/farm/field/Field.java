package ru.farm.field;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;
import ru.farm.user.User;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "fields")
@SQLRestriction("deleted = false")
@Getter @Setter @NoArgsConstructor
public class Field {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotBlank @Column(nullable = false, length = 100)
    private String name;
    @NotBlank @Column(nullable = false, length = 120)
    private String location;
    @Column(unique = true, length = 24)
    private String code;
    @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2)
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal areaHectares;
    @DecimalMin("0.00") @Digits(integer = 3, fraction = 2)
    @Column(precision = 5, scale = 2)
    private BigDecimal yieldCentnersPerHectare;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private CropType crop;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private FieldStatus status = FieldStatus.ACTIVE;
    private LocalDate plantingDate;
    private LocalDate expectedHarvestDate;
    @Column(length = 1000)
    private String notes;
    @Column(nullable = false)
    private boolean deleted;
    private LocalDate deletedAt;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "worker_id")
    private User worker;
}
