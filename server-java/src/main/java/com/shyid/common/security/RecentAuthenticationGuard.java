package com.shyid.common.security;

import com.shyid.common.error.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RecentAuthenticationGuard {

    public static final String LAST_AUTHENTICATION_ATTRIBUTE = "shyid.lastAuthenticationAt";
    private static final Duration WINDOW = Duration.ofMinutes(15);

    public void require(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Object value = session == null ? null : session.getAttribute(LAST_AUTHENTICATION_ATTRIBUTE);
        if (!(value instanceof Number lastAuthentication)
                || System.currentTimeMillis() - lastAuthentication.longValue() > WINDOW.toMillis()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "reauthentication_required",
                    "请重新输入密码后再试");
        }
    }
}
