package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiFieldContractTest {

    @ApiDto(description = "父層請求物件")
    static class BaseContractRequest {
        @ApiField(description = "父層必填代碼（未標註 Jakarta NotBlank）", example = "BASE-01", required = true)
        private String baseCode;

        @ApiField(description = "父層選填備註", example = "備註")
        @Size(max = 10, message = "備註長度不得超過 10")
        private String optionalNote;

        public String getBaseCode() {
            return baseCode;
        }

        public void setBaseCode(String baseCode) {
            this.baseCode = baseCode;
        }

        public String getOptionalNote() {
            return optionalNote;
        }

        public void setOptionalNote(String optionalNote) {
            this.optionalNote = optionalNote;
        }
    }

    @ApiDto(description = "巢狀項目請求物件")
    static class NestedItemRequest {
        @ApiField(description = "項目名稱（僅標註 ApiField required）", example = "項目A", required = true)
        private String itemName;

        @ApiField(description = "項目數量（僅標註 ApiField required 搭配範圍約束）", example = "2", required = true)
        @Min(value = 1, message = "數量至少為 1")
        @Max(value = 99, message = "數量最多為 99")
        private Integer quantity;

        public String getItemName() {
            return itemName;
        }

        public void setItemName(String itemName) {
            this.itemName = itemName;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(Integer quantity) {
            this.quantity = quantity;
        }
    }

    @ApiDto(description = "子層複合請求物件")
    static class CompositeContractRequest extends BaseContractRequest {
        @ApiField(description = "子層必填標題（未標註 Jakarta NotBlank）", example = "主標題", required = true)
        private String title;

        @ApiField(description = "選填標籤清單（允許省略或空陣列）")
        private List<String> tags;

        @ApiField(description = "必填項目清單（允許空陣列，元素內部亦受 ApiField required 約束）", required = true)
        private List<NestedItemRequest> items;

        @ApiField(description = "選填單一巢狀物件")
        private NestedItemRequest primaryItem;

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public List<String> getTags() {
            return tags;
        }

        public void setTags(List<String> tags) {
            this.tags = tags;
        }

        public List<NestedItemRequest> getItems() {
            return items;
        }

        public void setItems(List<NestedItemRequest> items) {
            this.items = items;
        }

        public NestedItemRequest getPrimaryItem() {
            return primaryItem;
        }

        public void setPrimaryItem(NestedItemRequest primaryItem) {
            this.primaryItem = primaryItem;
        }
    }

    @ApiDto(description = "Record 契約請求物件")
    record RecordContractRequest(
            @ApiField(description = "Record 必填識別名", example = "rec-1", required = true)
            String slug,
            @ApiField(description = "Record 選填說明", example = "說明")
            String summary
    ) {
    }

    @RestController
    @RequestMapping("/contract-test")
    @ApiControllerTag(name = "ContractTest", description = "ApiField 契約測試端點")
    static class ContractTestController {

        private final AtomicInteger invocationCount = new AtomicInteger();

        @PostMapping("/composite")
        @ApiOperationBadRequest(summary = "複合契約測試", description = "驗證父子類別、巢狀與集合之 ApiField required")
        public ResponseType<String> postComposite(@ApiBody(description = "複合請求") CompositeContractRequest request) {
            invocationCount.incrementAndGet();
            return ResponseType.Success(request.getBaseCode() + ":" + request.getTitle());
        }

        @PostMapping("/record")
        @ApiOperationBadRequest(summary = "Record 契約測試", description = "驗證 Java Record 之 ApiField required")
        public ResponseType<String> postRecord(@ApiBody(description = "Record 請求") RecordContractRequest request) {
            invocationCount.incrementAndGet();
            return ResponseType.Success(request.slug());
        }

        @PostMapping("/list")
        @ApiOperationBadRequest(summary = "頂層集合契約測試", description = "驗證頂層 List 請求與元素 ApiField required")
        public ResponseType<Integer> postList(@ApiBody(description = "項目集合") List<NestedItemRequest> items) {
            invocationCount.incrementAndGet();
            return ResponseType.Success(items.size());
        }

        @GetMapping("/query")
        @ApiOperationBadRequest(summary = "必填查詢參數測試", description = "驗證必填 ApiQuery 拒絕空字串")
        public ResponseType<String> getQuery(
                @ApiQuery(name = "keyword", required = true, description = "必填關鍵字", example = "java") String keyword) {
            invocationCount.incrementAndGet();
            return ResponseType.Success(keyword);
        }
    }

    @Configuration
    @EnableWebMvc
    @Import({
            SpringDocConfiguration.class,
            SpringDocConfigProperties.class,
            SpringDocWebMvcConfiguration.class,
            SwaggerUiConfigProperties.class,
            SpringdocConfig.class,
            ApiResolverWebMvcConfig.class,
            GlobalExceptionHandler.class,
            ContractTestController.class
    })
    static class OpenApiContractSlice {
    }

    @Test
    void apiFieldRequiredEnforcesPresenceNonNullAndNonBlankAcrossHierarchyRecordsNestedAndCollections() throws Exception {
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            ContractTestController controller = new ContractTestController();
            MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setCustomArgumentResolvers(
                            new ApiBodyArgumentResolver(new ObjectMapper(), validator),
                            new ApiQueryArgumentResolver()
                    )
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .build();

            for (String invalidBody : List.of(
                    "",
                    "null",
                    "{}",
                    "{\"baseCode\":\"B1\",\"items\":[]}",
                    "{\"baseCode\":\"   \",\"title\":\"T1\",\"items\":[]}",
                    "{\"baseCode\":\"B1\",\"title\":\"\\t\",\"items\":[]}",
                    "{\"baseCode\":\"B1\",\"title\":null,\"items\":[]}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":null}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[null]}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[{\"itemName\":\"  \",\"quantity\":1}]}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[{\"itemName\":\"Pen\",\"quantity\":null}]}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[{\"itemName\":\"Pen\",\"quantity\":0}]}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[],\"primaryItem\":{\"itemName\":\"\",\"quantity\":2}}",
                    "{\"baseCode\":\"B1\",\"title\":\"T1\",\"items\":[],\"optionalNote\":\"01234567890\"}"
            )) {
                mvc.perform(post("/contract-test/composite")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(invalidBody))
                        .andExpect(status().isBadRequest());
            }

            for (String invalidRecord : List.of("{}", "{\"slug\":null}", "{\"slug\":\" \"}")) {
                mvc.perform(post("/contract-test/record")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(invalidRecord))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errorType").value("VALIDATION_ERROR"));
            }

            for (String invalidList : List.of("null", "[null]", "[{\"itemName\":\"\",\"quantity\":1}]", "[{\"itemName\":\"A\",\"quantity\":100}]")) {
                mvc.perform(post("/contract-test/list")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(invalidList))
                        .andExpect(status().isBadRequest());
            }

            mvc.perform(get("/contract-test/query")).andExpect(status().isBadRequest());
            mvc.perform(get("/contract-test/query").param("keyword", "   ")).andExpect(status().isBadRequest());

            assertThat(controller.invocationCount.get()).isZero();

            // 選填欄位省略、null、空字串不誤判，且空集合在未標 NotEmpty 時合法
            mvc.perform(post("/contract-test/composite")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"baseCode\":\"B1\",\"title\":\"T1\",\"optionalNote\":\"\",\"tags\":null,\"items\":[]}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value("B1:T1"));

            mvc.perform(post("/contract-test/record")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"slug\":\"ok-slug\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value("ok-slug"));

            mvc.perform(post("/contract-test/list")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("[{\"itemName\":\"Book\",\"quantity\":3}]"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(1));

            mvc.perform(get("/contract-test/query").param("keyword", "spring"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value("spring"));

            assertThat(controller.invocationCount.get()).isEqualTo(4);
        }
    }

    @Test
    void openApiSchemaReflectsApiFieldRequiredWithoutJakartaNotNullOrNotBlank() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(OpenApiContractSlice.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
                    String body = mvc.perform(get("/v3/api-docs"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString();

                    JsonNode schemas = new ObjectMapper().readTree(body).path("components").path("schemas");

                    JsonNode composite = schemas.path(CompositeContractRequest.class.getSimpleName());
                    assertThat(composite.path("required")).extracting(JsonNode::asText)
                            .containsExactlyInAnyOrder("baseCode", "title", "items");

                    JsonNode nested = schemas.path(NestedItemRequest.class.getSimpleName());
                    assertThat(nested.path("required")).extracting(JsonNode::asText)
                            .containsExactlyInAnyOrder("itemName", "quantity");

                    JsonNode recordSchema = schemas.path(RecordContractRequest.class.getSimpleName());
                    assertThat(recordSchema.path("required")).extracting(JsonNode::asText)
                            .containsExactly("slug");
                });
    }
}
