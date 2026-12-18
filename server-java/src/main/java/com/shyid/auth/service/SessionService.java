package com.shyid.auth.service;

import com.shyid.auth.dto.SessionResponse;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.common.security.RecentAuthenticationGuard;
import com.shyid.auth.security.ShyIdAuthenticationDetails;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.List;
import java.time.Instant;

@Service
public class SessionService {

    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;
    private final RecentAuthenticationGuard recentAuthenticationGuard;
    private final AuditService auditService;

    public SessionService(FindByIndexNameSessionRepository<? extends Session> sessionRepository,
                          RecentAuthenticationGuard recentAuthenticationGuard,
                          AuditService auditService) {
        this.sessionRepository = sessionRepository;
        this.recentAuthenticationGuard = recentAuthenticationGuard;
        this.auditService = auditService;
    }

    public List<SessionResponse> list(String userId, HttpServletRequest request) {
        String currentId = currentSessionId(request);
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        return sessions.values().stream()
                .sorted(Comparator.comparing(Session::getCreationTime).reversed())
                .map(session -> toResponse(session, currentId))
                .toList();
    }

    public void revoke(String userId, String sessionId, HttpServletRequest request) {
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        if (!sessions.containsKey(sessionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "session_not_found", "没有找到这个登录设备");
        }
        sessionRepository.deleteById(sessionId);
        auditService.record(userId, "session.revoked", "SESSION", sessionId, null, null);
    }

    public void revokeAll(String userId) {
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        sessions.keySet().forEach(sessionRepository::deleteById);
        auditService.record(userId, "session.revoked_all", "USER", userId, null, null);
    }

    public void revokeOthers(String userId, HttpServletRequest request) {
        recentAuthenticationGuard.require(request);
        String currentId = currentSessionId(request);
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(userId);
        sessions.keySet().stream()
                .filter(id -> !id.equals(currentId))
                .forEach(sessionRepository::deleteById);
        auditService.record(userId, "session.revoked_all_others", "USER", userId, null, null);
    }

    private SessionResponse toResponse(Session session, String currentId) {
        Object userAgent = session.getAttribute("shyid.userAgent");
        Object ipHash = session.getAttribute("shyid.ipHash");
        Object methods = session.getAttribute(AuthService.AUTH_METHODS_ATTRIBUTE);
        Object acr = session.getAttribute(AuthService.ACR_ATTRIBUTE);
        List<String> methodList = methods instanceof List<?> values
                ? values.stream().map(String::valueOf).toList() : List.of();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (methodList.isEmpty() && session.getId().equals(currentId)
                && authentication != null
                && authentication.getDetails() instanceof ShyIdAuthenticationDetails details) {
            methodList = details.methods();
            acr = details.acr();
        }
        return new SessionResponse(session.getId(), session.getCreationTime(),
                session.getLastAccessedTime(),
                userAgent instanceof String value ? value : null,
                ipHash instanceof String value ? value : null,
                methodList,
                acr instanceof String value ? value : null,
                null,
                session.getId().equals(currentId));
    }

    private String currentSessionId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : session.getId();
    }
}
