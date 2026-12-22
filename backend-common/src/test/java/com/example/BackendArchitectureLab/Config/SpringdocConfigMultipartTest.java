package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = SpringdocConfigMultipartTest.TestApplication.class,
        properties = {
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.discovery.register-enabled=false"
        }
)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class SpringdocConfigMultipartTest {

    @Autowired
    private MockMvc mockMvc;

    @Configuration
    @EnableAutoConfiguration(
            excludeName = {
                    "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration",
                    "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration",
                    "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
                    "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration",
                    "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration",
                    "org.redisson.spring.starter.RedissonAutoConfigurationV2",
                    "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration",
                    "org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration",
                    "org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration",
                    "org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration",
                    "com.alibaba.cloud.nacos.discovery.NacosDiscoveryAutoConfiguration",
                    "com.alibaba.cloud.nacos.NacosServiceAutoConfiguration",
                    "com.alibaba.cloud.nacos.endpoint.NacosDiscoveryEndpointAutoConfiguration",
                    "com.alibaba.cloud.nacos.registry.NacosServiceRegistryAutoConfiguration"
            }
    )
    @Import({SpringdocConfig.class, ApiResolverWebMvcConfig.class, SampleMultipartController.class})
    static class TestApplication {
    }

    @RestController
    @RequestMapping("/test-multipart")
    @ApiControllerTag(name = "Multipart契約測試", description = "驗證 @ApiQuery MultipartFile OpenAPI 與執行期綁定")
    static class SampleMultipartController {

        @PostMapping(value = "/catalog", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        @ApiOperationAuth(summary = "雙檔案搭配查詢參數上傳", description = "模擬 CatalogCheck 上傳契約")
        public String uploadCatalog(
                @ApiQuery(name = "baseline", description = "基準清單 CSV") MultipartFile baseline,
                @ApiQuery(name = "candidate", description = "待匯入清單 CSV") MultipartFile candidate,
                @ApiQuery(name = "priceType", description = "價格種類", example = "SELLING_PRICE") String priceType) {
            String baseName = baseline != null ? baseline.getOriginalFilename() : "none";
            String candName = candidate != null ? candidate.getOriginalFilename() : "none";
            return baseName + "|" + candName + "|" + priceType;
        }

        @PostMapping(value = "/required-single", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        @ApiOperationAuth(summary = "單一必填檔案上傳", description = "模擬語音辨識必填檔案契約")
        public String uploadRequired(
                @ApiQuery(description = "必填音訊檔", required = true) MultipartFile audioFile) {
            return audioFile.getOriginalFilename();
        }
    }

    @Test
    @DisplayName("GroupedOpenApi 應將 @ApiQuery MultipartFile 移出 query 參數並掛載至 multipart/form-data RequestBody")
    void groupedOpenApi_movesMultipartFileFromQueryToMultipartRequestBody() throws Exception {
        mockMvc.perform(get("/v3/api-docs/BackendArchitectureLab"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.parameters", hasSize(1)))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.parameters[0].name").value("priceType"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.parameters[0].in").value("query"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.type").value("object"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.properties.baseline.type").value("string"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.properties.baseline.format").value("binary"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.properties.baseline.description").value("基準清單 CSV"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.properties.candidate.type").value("string"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.properties.candidate.format").value("binary"))
                .andExpect(jsonPath("$.paths['/test-multipart/catalog'].post.requestBody.content['multipart/form-data'].schema.required").doesNotExist())
                .andExpect(jsonPath("$.paths['/test-multipart/required-single'].post.parameters").doesNotExist())
                .andExpect(jsonPath("$.paths['/test-multipart/required-single'].post.requestBody.required").value(true))
                .andExpect(jsonPath("$.paths['/test-multipart/required-single'].post.requestBody.content['multipart/form-data'].schema.required", contains("audioFile")))
                .andExpect(jsonPath("$.paths['/test-multipart/required-single'].post.requestBody.content['multipart/form-data'].schema.properties.audioFile.format").value("binary"))
                .andExpect(jsonPath("$.paths['/test-multipart/required-single'].post.requestBody.content['multipart/form-data'].schema.properties.audioFile.description").value("必填音訊檔"));
    }

    @Test
    @DisplayName("Swagger UI 送出之 multipart/form-data 檔案搭配 URL 查詢參數應由 ApiQueryArgumentResolver 正常綁定")
    void runtimeMultipartBinding_matchesGeneratedOpenApiContract() throws Exception {
        MockMultipartFile baseline = new MockMultipartFile(
                "baseline", "baseline.csv", "text/csv", "sku,name,price\nA,杯,100".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile candidate = new MockMultipartFile(
                "candidate", "candidate.csv", "text/csv", "sku,name,price\nA,杯,120".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/test-multipart/catalog")
                        .file(baseline)
                        .file(candidate)
                        .queryParam("priceType", "SELLING_PRICE"))
                .andExpect(status().isOk())
                .andExpect(content().string("baseline.csv|candidate.csv|SELLING_PRICE"));
    }
}
