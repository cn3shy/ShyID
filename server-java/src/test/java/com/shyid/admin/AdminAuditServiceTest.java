package com.shyid.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.shyid.admin.dto.AuditItem;
import com.shyid.admin.dto.AuditQuery;
import com.shyid.admin.service.AdminAuditService;
import com.shyid.common.audit.AuditLog;
import com.shyid.common.audit.AuditLogMapper;
import com.shyid.common.error.ApiException;
import com.shyid.common.web.PageResponse;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AdminAuditServiceTest {

    private AuditLogMapper auditLogMapper;
    private UserMapper userMapper;
    private AdminAuditService service;

    @BeforeEach
    void setUp() {
        auditLogMapper = mock(AuditLogMapper.class);
        userMapper = mock(UserMapper.class);
        service = new AdminAuditService(auditLogMapper, userMapper);
    }

    @Test
    void searchesAcrossAuditFieldsAndActorProfile() {
        User actor = new User();
        actor.setId("actor-id");
        actor.setUsername("alice");
        actor.setDisplayName("Alice Chen");
        AuditLog entry = entry(actor.getId());
        when(userMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(actor));
        when(userMapper.selectBatchIds(List.of(actor.getId()))).thenReturn(List.of(actor));
        doSelectPage(List.of(entry), 1L);

        PageResponse<AuditItem> response = service.list(new AuditQuery(
                " alice ", null, null, null, null, 1, 500));

        assertThat(response.pageSize()).isEqualTo(100);
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.actorUsername()).isEqualTo("alice");
            assertThat(item.actorDisplayName()).isEqualTo("Alice Chen");
            assertThat(item.detail()).isEqualTo("{\"status\":\"ACTIVE\"}");
        });

        ArgumentCaptor<QueryWrapper<AuditLog>> wrapperCaptor =
                ArgumentCaptor.forClass(QueryWrapper.class);
        verify(auditLogMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        String sql = wrapperCaptor.getValue().getSqlSegment();
        assertThat(sql).contains("action LIKE", "target_type LIKE", "target_id LIKE",
                "actor_user_id LIKE", "actor_user_id IN", "created_at DESC", "id DESC");
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values())
                .filteredOn(value -> value instanceof String)
                .contains("%alice%", actor.getId());
    }

    @Test
    void appliesExactFiltersAndInclusiveTimeRange() {
        User actor = new User();
        actor.setId("actor-id");
        when(userMapper.selectBatchIds(List.of(actor.getId()))).thenReturn(List.of(actor));
        doSelectPage(List.of(entry(actor.getId())), 1L);

        service.list(new AuditQuery(null, "app.updated", "APP",
                "2026-12-01T00:00:00Z", "2026-12-17T23:59:59Z", 2, 20));

        ArgumentCaptor<QueryWrapper<AuditLog>> wrapperCaptor =
                ArgumentCaptor.forClass(QueryWrapper.class);
        verify(auditLogMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        QueryWrapper<AuditLog> wrapper = wrapperCaptor.getValue();
        assertThat(wrapper.getSqlSegment())
                .contains("action =", "target_type =", "created_at >=", "created_at <=");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains("app.updated", "APP",
                        Instant.parse("2026-12-01T00:00:00Z"),
                        Instant.parse("2026-12-17T23:59:59Z"));
    }

    @Test
    void escapesLikeWildcardsInKeyword() {
        doSelectPage(List.of(), 0L);

        service.list(new AuditQuery("100%_done!", null, null, null, null, 1, 50));

        ArgumentCaptor<QueryWrapper<AuditLog>> wrapperCaptor =
                ArgumentCaptor.forClass(QueryWrapper.class);
        verify(auditLogMapper).selectPage(any(Page.class), wrapperCaptor.capture());
        wrapperCaptor.getValue().getSqlSegment();
        assertThat(wrapperCaptor.getValue().getParamNameValuePairs().values())
                .contains("%100!%!_done!!%");
    }

    @Test
    void rejectsOverlongKeywordAndReversedTimeRange() {
        assertThatThrownBy(() -> service.list(new AuditQuery(
                "x".repeat(101), null, null, null, null, 1, 50)))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_audit_query"));

        assertThatThrownBy(() -> service.list(new AuditQuery(
                null, null, null, "2026-12-18T00:00:00Z",
                "2026-12-17T00:00:00Z", 1, 50)))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getCode()).isEqualTo("invalid_time_range");
                });

        verify(auditLogMapper, never()).selectPage(any(), any());
    }

    @Test
    void rejectsMalformedTime() {
        assertThatThrownBy(() -> service.list(new AuditQuery(
                null, null, null, "yesterday", null, 1, 50)))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("invalid_audit_time"));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void doSelectPage(List<AuditLog> records, long total) {
        when(auditLogMapper.selectPage(any(Page.class), any(QueryWrapper.class)))
                .thenAnswer(invocation -> {
                    Page<AuditLog> page = invocation.getArgument(0);
                    page.setRecords(records);
                    page.setTotal(total);
                    return page;
                });
    }

    private AuditLog entry(String actorId) {
        AuditLog entry = new AuditLog();
        entry.setId(1L);
        entry.setActorUserId(actorId);
        entry.setAction("app.updated");
        entry.setTargetType("APP");
        entry.setTargetId("demo");
        entry.setDetail("{\"status\":\"ACTIVE\"}");
        entry.setCreatedAt(Instant.parse("2026-12-17T10:00:00Z"));
        return entry;
    }
}
