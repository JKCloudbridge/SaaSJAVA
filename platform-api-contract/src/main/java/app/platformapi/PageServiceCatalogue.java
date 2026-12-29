package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * What a page service is and what it is bound by, in the platform's words (CP1, ADR-0323). The screens draw their text
 * and numbers from this and hold none of their own.
 *
 * @param deadlineSeconds how long a call may take
 * @param maxRequestBytes the largest signed message
 * @param maxResponseBytes the largest answer
 * @param maxPathChars the longest path
 * @param perPersonPerMinute how many calls one person may make a minute
 * @param maxInProgress how many calls of the organization may be under way at once
 * @param maxOverlapHours the longest overlap of two secrets
 * @param needs what the organization needs for a service to work
 * @param actsAs how the service reads records and what it must check
 * @param secretOnce the words about the signing secret being shown once
 * @param outcomeUnknown the words about a call that timed out
 * @param pages the custom pages of the organization, each with whether it may use the service now
 */
public record PageServiceCatalogue(int deadlineSeconds, int maxRequestBytes, int maxResponseBytes, int maxPathChars,
        int perPersonPerMinute, int maxInProgress, int maxOverlapHours, @NotNull String needs,
        @NotNull String actsAs, @NotNull String secretOnce, @NotNull String outcomeUnknown,
        @NotNull List<PageServicePageView> pages) {

    public PageServiceCatalogue {
        pages = List.copyOf(pages);
    }
}
