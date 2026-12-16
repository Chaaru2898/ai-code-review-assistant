package com.chaaru.codereview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class ReviewApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String FLAWED_JAVA = """
            public class UserService {
                private String password = "admin123";
                public boolean isAdmin(String name) {
                    System.out.println(name);
                    return name == "admin";
                }
            }
            """;

    @Test
    void createReviewReturnsFindingsScoreAndOfflineMode() throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "title", "UserService review",
                "language", "java",
                "code", FLAWED_JAVA));

        mockMvc.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.language").value("java"))
                .andExpect(jsonPath("$.reviewMode").value("offline-rules"))
                .andExpect(jsonPath("$.aiSummary").isEmpty())
                .andExpect(jsonPath("$.score").isNumber())
                .andExpect(jsonPath("$.severityCounts.critical").value(1))
                .andExpect(jsonPath("$.findings[0].severity").value("critical"))
                .andExpect(jsonPath("$.findings[0].suggestion").isNotEmpty())
                .andExpect(jsonPath("$.metrics.totalLines").isNumber())
                .andExpect(jsonPath("$.testSuggestions").isNotEmpty());
    }

    @Test
    void uploadHistoryGetAndDeleteFlow() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "UserService.java", "text/plain", FLAWED_JAVA.getBytes());

        MvcResult created = mockMvc.perform(multipart("/api/reviews/upload").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("UserService.java"))
                .andExpect(jsonPath("$.language").value("java"))
                .andReturn();
        JsonNode json = objectMapper.readTree(created.getResponse().getContentAsString());
        long id = json.get("id").asLong();
        assertThat(json.get("findings").size()).isPositive();

        mockMvc.perform(get("/api/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").isNumber());

        mockMvc.perform(get("/api/reviews/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        mockMvc.perform(delete("/api/reviews/" + id))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/reviews/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("not_found"));
    }

    @Test
    void validationErrorsAreJson() throws Exception {
        mockMvc.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"language\":\"java\",\"code\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("validation_error"));

        mockMvc.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"cobol\",\"code\":\"DISPLAY 1.\"}"))
                .andExpect(status().isBadRequest());

        MockMultipartFile bad = new MockMultipartFile(
                "file", "evil.exe", "application/octet-stream", "MZ".getBytes());
        mockMvc.perform(multipart("/api/reviews/upload").file(bad))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("bad_request"));
    }

    @Test
    void autoDetectLanguageWhenOmitted() throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "code", "def greet(name):\n    print(name)\n    return name\n"));
        mockMvc.perform(post("/api/reviews")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.language").value("python"));
    }
}
