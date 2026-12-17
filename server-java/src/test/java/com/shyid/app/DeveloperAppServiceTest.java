package com.shyid.app;

import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.model.App;
import com.shyid.app.service.AdminAppService;
import com.shyid.app.service.AppJoinRequestService;
import com.shyid.app.service.DeveloperAppService;
import com.shyid.common.error.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DeveloperAppServiceTest {

    private final AdminAppService appService = mock(AdminAppService.class);
    private final AppJoinRequestService joinRequestService = mock(AppJoinRequestService.class);
    private final DeveloperAppService service =
            new DeveloperAppService(appService, null, joinRequestService);

    @Test
    void createAppAlwaysUsesNonAdminPath() {
        CreateAppRequest request = new CreateAppRequest("demo", "Demo", null, null, null, null);

        service.createApp(request, "developer-id");

        verify(appService).createApp(request, "developer-id", false);
    }

    @Test
    void rejectsCrossOwnerAppUpdates() {
        doThrow(new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,
                "app_not_owned", "只能管理自己名下的应用。"))
                .when(appService).requireOwnedApp("demo", "other-developer");

        assertThatThrownBy(() -> service.updateApp("demo",
                new UpdateAppRequest(null, null, null, null, null, null),
                "other-developer"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.getCode()).isEqualTo("app_not_owned"));
    }

    @Test
    void delegatesOwnedAppOperations() {
        service.listClients("demo", "developer-id");

        verify(appService).requireOwnedApp("demo", "developer-id");
        verify(appService).listClients("demo");
    }
}

