package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IJobPostingService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JobPostingInputContractTest {
    private static final String JOB_ID = "00000000-0000-0000-0000-000000000001";

    @Test
    void invalidUpdateValuesNeverReachService() throws Exception {
        IJobPostingService service = mock(IJobPostingService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            for (String body : List.of("null", "{\"companyId\":\"not-a-uuid\"}", "{\"postedDate\":\"not-a-date\"}")) {
                mvc.perform(put("/job-posting/{id}", JOB_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(put("/job-posting/{id}", JOB_ID).contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(service);
        }
    }

    @Test
    void updateNeedsNoOutputFieldsAndCannotOverridePathIdentity() throws Exception {
        IJobPostingService service = mock(IJobPostingService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            mvc.perform(put("/job-posting/{id}", JOB_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"forged\",\"companyName\":\"forged\",\"createdBy\":\"forged\",\"title\":\"後端工程師\"}"))
                    .andExpect(status().isOk());
            verify(service).updateJobPosting(eq(JOB_ID), argThat(request -> "後端工程師".equals(request.getTitle())
                    && request.getCompanyId() == null && request.getPostedDate() == null));
        }
    }

    private MockMvc mockMvc(IJobPostingService service, LocalValidatorFactoryBean validator) {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(new JobPostingController(service))
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
