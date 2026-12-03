package com.sanitaryware.crm.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("qa")
class OpenApiContractGenerationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void apiDocsGeneratesValidOpenApiSpecWithCoreSchemas() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String rawJson = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(rawJson);

        assertThat(root.path("openapi").asText()).startsWith("3.");
        assertThat(root.path("paths").size()).isGreaterThanOrEqualTo(20);
        assertThat(root.path("components").path("schemas").size()).isGreaterThanOrEqualTo(15);
        assertThat(root.path("paths").has("/api/auth/login")).isTrue();
        assertThat(root.path("paths").has("/api/products")).isTrue();
        assertThat(root.path("paths").has("/api/orders")).isTrue();
        assertThat(root.path("paths").has("/api/quotations")).isTrue();
        assertThat(root.path("paths").has("/api/brands")).isTrue();

        Path frontendOpenApi = resolveFrontendOpenApiPath();
        if (frontendOpenApi != null) {
            Files.createDirectories(frontendOpenApi.getParent());
            ObjectMapper pretty = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
            String formatted = pretty.writeValueAsString(root).replace("\r\n", "\n") + "\n";
            Files.writeString(frontendOpenApi, formatted, StandardCharsets.UTF_8);
        }
    }

    private Path resolveFrontendOpenApiPath() {
        Path direct = Paths.get("..", "frontend", "openapi", "openapi.json").normalize();
        if (Files.exists(direct.getParent().getParent())) {
            return direct;
        }
        Path rootRelative = Paths.get("frontend", "openapi", "openapi.json").normalize();
        if (Files.exists(rootRelative.getParent().getParent())) {
            return rootRelative;
        }
        return null;
    }
}
