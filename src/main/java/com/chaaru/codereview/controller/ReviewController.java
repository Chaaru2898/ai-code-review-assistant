package com.chaaru.codereview.controller;

import com.chaaru.codereview.dto.Dtos.CreateReviewRequest;
import com.chaaru.codereview.dto.Dtos.ReviewResponse;
import com.chaaru.codereview.dto.Dtos.ReviewSummary;
import com.chaaru.codereview.service.LanguageDetector;
import com.chaaru.codereview.service.ReviewService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private static final long MAX_UPLOAD_BYTES = 200_000;
    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of(".java", ".py", ".js", ".jsx", ".ts", ".tsx", ".sql", ".txt");

    private final ReviewService reviewService;
    private final LanguageDetector languageDetector;

    public ReviewController(ReviewService reviewService, LanguageDetector languageDetector) {
        this.reviewService = reviewService;
        this.languageDetector = languageDetector;
    }

    @PostMapping
    public ResponseEntity<ReviewResponse> create(@Valid @RequestBody CreateReviewRequest request) {
        ReviewResponse response = reviewService.createReview(
                request.title(), request.language(), request.code());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/upload")
    public ResponseEntity<ReviewResponse> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "language", required = false) String language) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file must not be empty");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("file must be at most 200 KB");
        }
        String filename = file.getOriginalFilename() == null
                ? "uploaded-code.txt" : file.getOriginalFilename();
        String lower = filename.toLowerCase();
        boolean allowed = ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
        if (!allowed) {
            throw new IllegalArgumentException(
                    "unsupported file type; upload a .java, .py, .js, .ts, .sql or .txt file");
        }
        String code = new String(file.getBytes(), StandardCharsets.UTF_8);
        String effectiveLanguage = (language == null || language.isBlank()
                || language.equalsIgnoreCase("auto"))
                ? languageDetector.fromExtension(filename) : language;
        String effectiveTitle = (title == null || title.isBlank()) ? filename : title;
        ReviewResponse response = reviewService.createReview(
                effectiveTitle, effectiveLanguage, code);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<ReviewSummary> history() {
        return reviewService.history();
    }

    @GetMapping("/{id}")
    public ReviewResponse get(@PathVariable Long id) {
        return reviewService.getReview(id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        reviewService.deleteReview(id);
        return ResponseEntity.noContent().build();
    }
}
