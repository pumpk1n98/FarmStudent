package ru.farm.field;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import java.util.List;
import java.util.Optional;

public interface FieldRepository extends JpaRepository<Field, Long>, JpaSpecificationExecutor<Field> {
    @Override
    @EntityGraph(attributePaths = "worker")
    Optional<Field> findById(Long id);

    @Override
    @EntityGraph(attributePaths = "worker")
    Page<Field> findAll(Specification<Field> spec, Pageable pageable);

    @EntityGraph(attributePaths = "worker")
    List<Field> findByWorkerId(Long workerId);
}
