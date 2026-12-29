package app.platform.integration.internal;

import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.PageServiceAnswerView;
import app.platformapi.PageServiceCallRequest;
import app.platformapi.PageServiceCatalogue;
import app.platformapi.PageServiceEnableRequest;
import app.platformapi.PageServiceNewSecret;
import app.platformapi.PageServiceSecretRequest;
import app.platformapi.PageServiceTestView;
import app.platformapi.PageServiceView;
import app.platformapi.SavePageServicePagesRequest;
import app.platformapi.SavePageServiceRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The page service of the organization the host names: its setup, and the one call a custom page makes (CP1,
 * ADR-0323). Thin:
 * the rules are in {@link PageServices}, {@link PageServiceTesting} and {@link PageServiceCalls}. Organization hosts
 * only. The
 * setup needs a member who holds the abilities and an organization with the plan feature; the call needs the token of
 * a custom
 * page's script whose page was checked, and nothing else. A token of a connected application never reaches these
 * addresses.
 * The only answers that carry a signing secret are those of the two calls that make one, once, never cached; no call
 * returns a
 * secret that exists. The address and what a page sends travel in bodies, never in addresses.
 */
@RestController
@Tag(name = "Page service")
class PageServiceController {

    private static final String ROOT = ApiPaths.PAGE_SERVICE;

    private final PageServices services;
    private final PageServiceTesting testing;
    private final PageServiceCalls calls;

    PageServiceController(PageServices services, PageServiceTesting testing, PageServiceCalls calls) {
        this.services = services;
        this.testing = testing;
        this.calls = calls;
    }

    @GetMapping(ROOT + "/catalogue")
    @Operation(operationId = "getPageServiceCatalogue", summary = "What the page service is and what binds it",
            description = "Needs page-service.view. The bounds, the words about what the organization needs and what "
                    + "the "
                    + "service must check, and the custom pages with whether each may use the service. The screens "
                    + "draw from this and hold no list of their own.")
    ApiResponse<PageServiceCatalogue> catalogue() {
        return ApiResponse.of(services.catalogue());
    }

    @GetMapping(ROOT)
    @Operation(operationId = "getPageService", summary = "The page service of the organization",
            description = "Needs page-service.view. NOT_FOUND when none was registered. Never a secret.")
    ApiResponse<PageServiceView> get() {
        return ApiResponse.of(services.get());
    }

    @PostMapping(ROOT)
    @Operation(operationId = "createPageService", summary = "Register the page service",
            description = "Needs page-service.manage. One for each organization. Starts switched off, and answers with "
                    + "the signing secret, shown this once.")
    ResponseEntity<ApiResponse<PageServiceNewSecret>> create(@Valid @RequestBody SavePageServiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(services.create(request)));
    }

    @PutMapping(ROOT)
    @Operation(operationId = "updatePageService", summary = "Change the address of the page service",
            description = "Needs page-service.manage. Only while the service is switched off; makes the last "
                    + "test void.")
    ApiResponse<PageServiceView> update(@Valid @RequestBody SavePageServiceRequest request) {
        return ApiResponse.of(services.update(request));
    }

    @PutMapping(ROOT + "/pages")
    @Operation(operationId = "savePageServicePages", summary = "Choose which custom pages may use the page service",
            description = "Needs page-service.manage. Every page, those made later too, unless the list is "
                    + "narrowed; an "
                    + "emptied list lets none use it. Allowed while the service is on.")
    ApiResponse<PageServiceView> pages(@Valid @RequestBody SavePageServicePagesRequest request) {
        return ApiResponse.of(services.savePages(request));
    }

    @PostMapping(ROOT + "/test")
    @Operation(operationId = "testPageService", summary = "Send a signed test to the page service",
            description = "Needs page-service.manage. One bounded call, nothing of the answer kept. A service that "
                    + "answers as it stands can then be switched on.")
    ApiResponse<PageServiceTestView> test() {
        return ApiResponse.of(testing.test());
    }

    @PostMapping(ROOT + "/enable")
    @Operation(operationId = "enablePageService", summary = "Switch the page service on",
            description = "Needs page-service.manage. Only for an address that answered a test as it stands.")
    ApiResponse<PageServiceView> enable(@Valid @RequestBody PageServiceEnableRequest request) {
        return ApiResponse.of(services.enable(request.version()));
    }

    @PostMapping(ROOT + "/disable")
    @Operation(operationId = "disablePageService", summary = "Switch the page service off",
            description = "Needs page-service.manage. Calls are refused from this moment.")
    ApiResponse<PageServiceView> disable() {
        return ApiResponse.of(services.disable());
    }

    @PostMapping(ROOT + "/secret")
    @Operation(operationId = "replacePageServiceSecret", summary = "Replace the signing secret",
            description = "Needs page-service.manage. The new secret signs at once and is shown this once; the "
                    + "earlier one "
                    + "may keep signing for the hours chosen, or ends at once with 0.")
    ResponseEntity<ApiResponse<PageServiceNewSecret>> secret(@Valid @RequestBody PageServiceSecretRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(services.rotate(request.overlapHours())));
    }

    @DeleteMapping(ROOT + "/secret/previous")
    @Operation(operationId = "endPageServiceSecretOverlap", summary = "End the overlap of two signing secrets",
            description = "Needs page-service.manage. The earlier secret stops signing at once.")
    ApiResponse<PageServiceView> endOverlap() {
        return ApiResponse.of(services.endOverlap());
    }

    @DeleteMapping(ROOT)
    @Operation(operationId = "removePageService", summary = "Remove the page service",
            description = "Needs page-service.manage. Only while it is switched off.")
    ResponseEntity<Void> remove() {
        services.remove();
        return ResponseEntity.noContent().build();
    }

    @PostMapping(ROOT + "/calls")
    @Operation(operationId = "callPageService", summary = "Call the organization's page service from a custom page",
            description = "Only with the access token of a custom page's script whose page was checked when the "
                    + "token was "
                    + "issued; the page is read from the token, never from this request. The platform checks the path, "
                    + "signs a message that holds the page, the person's identifier, the path and the input, calls the "
                    + "organization's address and hands back the status and the JSON answer. A failure is an error "
                    + "with a "
                    + "stable reason in fields.reason, and fields.outcome says whether the service may have done the "
                    + "work "
                    + "(unknown) or certainly did not (not_done). Never repeated by the platform. Never cached.")
    ResponseEntity<ApiResponse<PageServiceAnswerView>> call(@Valid @RequestBody PageServiceCallRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(calls.call(request)));
    }
}
