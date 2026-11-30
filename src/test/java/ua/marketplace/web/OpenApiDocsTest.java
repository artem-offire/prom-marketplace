package ua.marketplace.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import ua.marketplace.support.Html;
import ua.marketplace.support.IntegrationTest;

@IntegrationTest
@AutoConfigureMockMvc
class OpenApiDocsTest {

    private final MockMvc mvc;

    OpenApiDocsTest(MockMvc mvc) {
        this.mvc = mvc;
    }

    @Test
    void apiDocsListApiV1Endpoints() throws Exception {
        String json = Html.body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn());

        assertThat(json).contains("/api/v1/sellers").contains("/api/v1/marketplace/products")
            .contains("/api/v1/orders").contains("/api/v1/sellers/{id}/subscription/change")
            .doesNotContain("\"/cabinet/");
    }

    @Test
    void swaggerUiIsReachable() throws Exception {
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }
}
