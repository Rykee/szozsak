package hu.szozsak.web;

/** The JSON body of every error response. */
public record ApiError(String code, String message) {
}
