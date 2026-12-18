package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * One scope as a person is shown it when an application asks to act for them, or in the list of applications they have
 * authorised (Sprint 31A, ADR-0299). The words come from the server; the browser holds no list of scopes.
 *
 * @param key the scope key
 * @param title a name for people
 * @param description what it lets the application do, in plain words
 * @param added whether the person has not agreed to this scope for this application before (always true at the first
 *        question); false for a scope already agreed to that the application asks for again
 */
public record ConsentScopeView(@NotNull String key, @NotNull String title, @NotNull String description,
        boolean added) {
}
