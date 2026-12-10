package com.example.host;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(classes = HostApplication.class)
@AutoConfigureMockMvc
class HostApplicationStartupTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void loginEndpointIsExposed() throws Exception {
        int status = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nobody@example.com\",\"password\":\"Wrong-password1\"}"))
                .andReturn().getResponse().getStatus();

        assertThat(status).isNotEqualTo(404);
    }
}
