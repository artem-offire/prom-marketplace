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
class DemoPageTest {

    private final MockMvc mvc;

    DemoPageTest(MockMvc mvc) {
        this.mvc = mvc;
    }

    @Test
    void demoPageHasScenarioButtonsAndNoThirdPartyBranding() throws Exception {
        String html = Html.body(mvc.perform(get("/demo.html")).andExpect(status().isOk()).andReturn());

        assertThat(html).contains("id=\"btn-register\"").contains("id=\"btn-topup\"").contains("id=\"btn-plans\"")
            .contains("/api/v1/sellers").contains("/api/v1/plans").contains("id=\"status\"");
        assertThat(html.toLowerCase()).doesNotContain("prom");
    }

    @Test
    void footerLinksToDemo() throws Exception {
        String home = Html.body(mvc.perform(get("/")).andExpect(status().isOk()).andReturn());

        assertThat(home).contains("href=\"/demo.html\"");
    }
}
