package com.jewelry.backend.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class AutomationKeyFilterTest {

    private static final String KEY = "k".repeat(40);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Authentication run(AutomationKeyFilter filter, String header) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/admin/leads");
        if (header != null) req.addHeader(AutomationKeyFilter.HEADER, header);
        filter.doFilter(req, new MockHttpServletResponse(), mock(FilterChain.class));
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void rightKeySignsInAsAutomation() throws Exception {
        Authentication auth = run(new AutomationKeyFilter(KEY), KEY);
        assertThat(auth).isNotNull();
        assertThat(auth.getName()).isEqualTo(AutomationKeyFilter.PRINCIPAL);
        assertThat(auth.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_AUTOMATION");
    }

    @Test
    void wrongOrMissingKeyLeavesTheRequestAnonymous() throws Exception {
        assertThat(run(new AutomationKeyFilter(KEY), KEY + "x")).isNull();
        assertThat(run(new AutomationKeyFilter(KEY), null)).isNull();
    }

    @Test
    void blankConfigurationDisablesTheFilter() throws Exception {
        AutomationKeyFilter filter = new AutomationKeyFilter("");
        assertThat(filter.isEnabled()).isFalse();
        assertThat(run(filter, "")).isNull();
    }

    @Test
    void shortKeysAreRefusedAtStartUp() {
        assertThatThrownBy(() -> new AutomationKeyFilter("short")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void automationRoleCannotRefundOrChangeSettings() {
        String r = StaffPermissions.ROLE_AUTOMATION;
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.LEADS_WRITE)).isTrue();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.SOCIAL_WRITE)).isTrue();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.PRODUCTS_WRITE)).isTrue();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.ORDERS_REFUND)).isFalse();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.SETTINGS_WRITE)).isFalse();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.CUSTOMERS_READ)).isFalse();
        assertThat(StaffPermissions.roleHas(r, StaffPermissions.STAFF_MANAGE)).isFalse();
        assertThat(StaffPermissions.isStaffRole(r)).as("not offered in the staff role picker").isFalse();
    }
}
