package com.chaaru.codereview.repository;

import com.chaaru.codereview.model.ReviewEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<ReviewEntity, Long> {

    List<ReviewEntity> findAllByOrderByCreatedAtDesc();
}
