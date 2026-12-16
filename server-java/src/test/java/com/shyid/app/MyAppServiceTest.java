package com.shyid.app;

import com.shyid.app.mapper.UserConsentMapper;
import com.shyid.app.service.MyAppService;
import com.shyid.common.audit.AuditService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MyAppServiceTest {

    @Test
    void revokeMarksRefreshTokensBeforeDeletingAuthorizations() {
        UserConsentMapper mapper = mock(UserConsentMapper.class);
        AuditService auditService = mock(AuditService.class);
        when(mapper.revokeRefreshTokensForUserApp(eq("user"), eq("demo"), any())).thenReturn(1);
        when(mapper.deleteAuthorizations("user", "demo")).thenReturn(1);
        when(mapper.deleteConsents("user", "demo")).thenReturn(1);
        MyAppService service = new MyAppService(mapper, auditService);

        service.revoke("user", "demo");

        InOrder order = inOrder(mapper);
        order.verify(mapper).revokeRefreshTokensForUserApp(eq("user"), eq("demo"), any());
        order.verify(mapper).deleteAuthorizations("user", "demo");
        order.verify(mapper).deleteConsents("user", "demo");
    }
}
