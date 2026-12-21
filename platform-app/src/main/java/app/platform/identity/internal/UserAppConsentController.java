package app.platform.identity.internal;

import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.AuthorisedApplicationView;
import app.platformapi.AuthorizationDecisionView;
import app.platformapi.AuthorizationRequestView;
import app.platformapi.DecideAuthorizationRequest;
import app.platformapi.ReadAuthorizationRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a person does about an application that asks to act for them, and the list of what they have authorised
 * (Sprint 31A, ADR-0299, ADR-0300). Thin: the rules are in {@link UserAppAuthorization}. Organization hosts only, and
 * only for the person's own signed-in session with the forgery token: a token of any connected application never
 * reaches
 * these addresses (its own filter refuses everything but the public API), so no application can answer for a person or
 * read what another one holds. Both steps of a request are POST so that the one-time identifier travels in a body and
 * reaches no log; nothing is cached; the answers of a request carry a one-time code and are never logged.
 */
@RestController
@Tag(name = "Authorised applications")
class UserAppConsentController {

    private static final String NOT_FOUND = "NOT_FOUND on the platform host, for a request that is unknown, ended, "
            + "answered or made on another host, and when user applications are switched off.";

    private final UserAppAuthorization authorization;

    UserAppConsentController(UserAppAuthorization authorization) {
        this.authorization = authorization;
    }

    @PostMapping(ApiPaths.OAUTH_REQUESTS + "/read")
    @Operation(operationId = "readAuthorizationRequest", summary = "What an application is asking of the person",
            description = "For the signed-in member's own session. The application's name and description, the host "
                    + "the person will be sent back to, and what is asked in plain words, all from the server's own "
                    + "record of the request. " + NOT_FOUND)
    ResponseEntity<ApiResponse<AuthorizationRequestView>> read(@Valid @RequestBody ReadAuthorizationRequest body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(authorization.read(body.request())));
    }

    @PostMapping(ApiPaths.OAUTH_REQUESTS + "/decide")
    @Operation(operationId = "decideAuthorizationRequest", summary = "Allow or deny an application",
            description = "For the signed-in member's own session, with the forgery token. Allow records the consent "
                    + "and answers the address to send the person to, with the one-time code; Deny answers the "
                    + "address with access_denied. The first answer wins. " + NOT_FOUND + " CONFLICT when the code "
                    + "could not be made.")
    ResponseEntity<ApiResponse<AuthorizationDecisionView>> decide(@Valid @RequestBody DecideAuthorizationRequest body,
            HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(authorization.decide(body.request(), body.allow(), request)));
    }

    @GetMapping(ApiPaths.AUTHORISED_APPS)
    @Operation(operationId = "listAuthorisedApplications", summary = "The applications the person has authorised",
            description = "For the signed-in member's own session. Name, description, hosts, what was agreed to, when "
                    + "and when last used. Never a token. " + NOT_FOUND)
    ApiResponse<List<AuthorisedApplicationView>> list() {
        return ApiResponse.of(authorization.authorised());
    }

    @PostMapping(ApiPaths.AUTHORISED_APPS + "/{id}/revoke")
    @Operation(operationId = "revokeAuthorisedApplication", summary = "Take an authorisation back",
            description = "For the signed-in member's own session, with the forgery token. The consent ends and every "
                    + "access token and refresh token the application holds for the person ends now. Another "
                    + "person's, an ended and an unknown authorisation answer alike. " + NOT_FOUND)
    ApiResponse<Boolean> revoke(@PathVariable UUID id) {
        authorization.revoke(id);
        return ApiResponse.of(Boolean.TRUE);
    }
}
