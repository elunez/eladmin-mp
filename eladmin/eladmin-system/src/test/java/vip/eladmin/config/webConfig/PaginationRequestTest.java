package vip.eladmin.config.webConfig;

import vip.eladmin.exception.handler.GlobalExceptionHandler;
import vip.eladmin.modules.security.rest.OnlineController;
import vip.eladmin.modules.security.service.OnlineUserService;
import vip.eladmin.modules.security.service.dto.OnlineUserDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.data.web.SortHandlerMethodArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Arrays;

import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaginationRequestTest {

    private final OnlineUserService service = mock(OnlineUserService.class, CALLS_REAL_METHODS);
    private MockMvc mvc;

    @BeforeEach
    void configureMvc() {
        doReturn(Arrays.asList(user("carol"), user("alice"), user("bob")))
                .when(service).getAll((String) null);
        SortHandlerMethodArgumentResolver resolver = new SortHandlerMethodArgumentResolver();
        mvc = MockMvcBuilders.standaloneSetup(new OnlineController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver(resolver))
                .addInterceptors(new SortParameterInterceptor("sort", () -> resolver))
                .build();
    }

    @Test
    void keepsTheExistingOneBasedPagingAndOnlineUserOrder() throws Exception {
        mvc.perform(get("/auth/online").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].userName").value("carol"))
                .andExpect(jsonPath("$.content[1].userName").value("alice"));
        mvc.perform(get("/auth/online").param("page", "2").param("size", "2").param("sort", "id,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].userName").value("bob"));
    }

    @Test
    void rejectsAnUnknownFieldOrMalformedDirectionBeforeCallingTheService() throws Exception {
        for (String sort : new String[]{"unknown,asc", "id, desc"}) {
            mvc.perform(get("/auth/online").param("page", "2").param("size", "2").param("sort", sort))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(service);
    }

    private OnlineUserDto user(String username) {
        OnlineUserDto user = new OnlineUserDto();
        user.setUserName(username);
        return user;
    }
}
