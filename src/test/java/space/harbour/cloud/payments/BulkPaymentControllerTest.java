package space.harbour.cloud.payments;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class BulkPaymentControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc() {
        return MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static final String SINGLE_PAYMENT = """
            {
              "payments": [
                {
                  "coffeeType": "LATTE",
                  "price": 3.50,
                  "currency": "EUR",
                  "loyaltyCardId": "card-bulk-1"
                }
              ]
            }
            """;

    @Test
    void submitBulkReturns202WithRequestId() throws Exception {
        mockMvc().perform(post("/api/v1/bulk")
                        .header(BulkPaymentController.STORE_ID_HEADER, "store-bulk-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SINGLE_PAYMENT))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.requestId", notNullValue()));
    }

    @Test
    void submitBulkWithoutStoreIdReturns400() throws Exception {
        mockMvc().perform(post("/api/v1/bulk")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SINGLE_PAYMENT))
                .andExpect(status().isBadRequest());
    }

    @Test
    void submitBulkWithEmptyPaymentsReturns400() throws Exception {
        mockMvc().perform(post("/api/v1/bulk")
                        .header(BulkPaymentController.STORE_ID_HEADER, "store-bulk-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payments\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getStatusReturns404ForUnknownId() throws Exception {
        mockMvc().perform(get("/api/v1/bulk/non-existent-id"))
                .andExpect(status().isNotFound());
    }

    @Test
    void canPollStatusAfterSubmit() throws Exception {
        MockMvc mvc = mockMvc();

        MvcResult result = mvc.perform(post("/api/v1/bulk")
                        .header(BulkPaymentController.STORE_ID_HEADER, "store-bulk-02")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SINGLE_PAYMENT))
                .andExpect(status().isAccepted())
                .andReturn();

        String requestId = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.requestId");

        mvc.perform(get("/api/v1/bulk/" + requestId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId").value(requestId))
                .andExpect(jsonPath("$.storeId").value("store-bulk-02"))
                .andExpect(jsonPath("$.status", notNullValue()));
    }

    @Test
    void requestEventuallyReachesDoneStatus() throws Exception {
        MockMvc mvc = mockMvc();

        MvcResult result = mvc.perform(post("/api/v1/bulk")
                        .header(BulkPaymentController.STORE_ID_HEADER, "store-bulk-03")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "payments": [
                                    { "coffeeType": "ESPRESSO", "price": 2.00,
                                      "currency": "EUR", "loyaltyCardId": "card-bulk-2" },
                                    { "coffeeType": "MOCHA",    "price": 4.00,
                                      "currency": "EUR", "loyaltyCardId": "card-bulk-3" }
                                  ]
                                }
                                """))
                .andExpect(status().isAccepted())
                .andReturn();

        String requestId = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.requestId");

        // Poll up to 5 seconds for DONE
        String finalStatus = "PENDING";
        for (int i = 0; i < 10; i++) {
            Thread.sleep(500);
            MvcResult poll = mvc.perform(get("/api/v1/bulk/" + requestId))
                    .andExpect(status().isOk())
                    .andReturn();
            finalStatus = com.jayway.jsonpath.JsonPath.read(
                    poll.getResponse().getContentAsString(), "$.status");
            if (!finalStatus.equals("PENDING")) break;
        }
        assertEquals("DONE", finalStatus);
    }
}
