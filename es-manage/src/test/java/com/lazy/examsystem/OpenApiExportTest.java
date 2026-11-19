package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@EnabledIfSystemProperty(named = "exam.openapi.output", matches = ".+")
@SpringBootTest(
    properties = {
      "springdoc.paths-to-match=/api/**",
      "exam.auth.mode=session",
      "springdoc.use-fqn=true",
      "springdoc.api-docs.version=openapi_3_0",
      "springdoc.override-with-generic-response=false",
      "spring.datasource.url=jdbc:h2:mem:openapi;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
@AutoConfigureMockMvc(addFilters = false)
class OpenApiExportTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  RequestMappingHandlerMapping mappings;

  @Test
  void exportMappedControllers() throws Exception {
    var response =
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse();
    var documented = new HashSet<String>();
    var paths = json.readTree(response.getContentAsByteArray()).path("paths");
    paths
        .fields()
        .forEachRemaining(
            path ->
                path.getValue()
                    .fieldNames()
                    .forEachRemaining(
                        method ->
                            documented.add(
                                method.toUpperCase(java.util.Locale.ROOT) + " " + path.getKey())));
    Set<String> mapped = new HashSet<>();
    for (var mapping : mappings.getHandlerMethods().keySet()) {
      for (String pattern : mapping.getPatternValues()) {
        if (!pattern.startsWith("/api/")) continue;
        mapping
            .getMethodsCondition()
            .getMethods()
            .forEach(method -> mapped.add(method.name() + " " + pattern));
      }
    }
    assertEquals(mapped, documented);
    Files.write(
        Path.of(System.getProperty("exam.openapi.output")), response.getContentAsByteArray());
  }
}
