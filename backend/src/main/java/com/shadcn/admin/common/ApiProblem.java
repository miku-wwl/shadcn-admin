package com.shadcn.admin.common;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

public final class ApiProblem extends RuntimeException {
    private final HttpStatus status;
    private final Map<String, String> errors;

    public ApiProblem(HttpStatus status, String detail) {
        this(status, detail, Map.of());
    }

    public ApiProblem(HttpStatus status, String detail, Map<String, String> errors) {
        super(detail);
        this.status = status;
        this.errors = Map.copyOf(errors);
    }

    public static ApiProblem invalid(String field, String message) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, "Check the submitted values.", Map.of(field, message));
    }

    public static ApiProblem missing(String resource) {
        return new ApiProblem(HttpStatus.NOT_FOUND, resource + " was not found.");
    }

    public static ApiProblem conflict(String message) {
        return new ApiProblem(HttpStatus.CONFLICT, message);
    }

    public static ApiProblem forbidden() {
        return new ApiProblem(HttpStatus.FORBIDDEN, "You do not have permission to perform this action.");
    }

    public HttpStatus status() {
        return status;
    }

    public ProblemDetail body() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, getMessage());
        problem.setProperty("requestId", RequestMetadata.id());
        if (!errors.isEmpty()) {
            problem.setProperty("errors", errors);
        }
        return problem;
    }
}
