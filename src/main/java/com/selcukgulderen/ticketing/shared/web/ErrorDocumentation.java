package com.selcukgulderen.ticketing.shared.web;

import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.error.FailsWith;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MapSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;

/** Adds every possible error response to the OpenAPI spec, so controllers only name their own business failures. */
@Configuration
class ErrorDocumentation {

    private static final String PROBLEM = "Problem";

    @Bean
    OperationCustomizer documentErrors() {
        return (operation, handler) -> {
            Map<HttpStatus, List<ErrorCode>> byStatus = failuresOf(operation, handler).stream()
                    .collect(Collectors.groupingBy(ErrorCode::status, TreeMap::new, Collectors.toList()));
            byStatus.forEach((status, codes) ->
                    operation.getResponses().addApiResponse(String.valueOf(status.value()), response(codes)));
            return operation;
        };
    }

    @Bean
    OpenApiCustomizer describeProblem() {
        StringSchema code = new StringSchema();
        code.setDescription("Stable name of the failure. Use this in client code.");
        code.setEnum(Arrays.stream(ErrorCode.values()).map(Enum::name).toList());
        ObjectSchema problem = new ObjectSchema();
        problem.setDescription("Error response in the format of RFC 9457");
        problem.addProperty("title", new StringSchema());
        problem.addProperty("status", new IntegerSchema());
        problem.addProperty("detail", new StringSchema().description("Explanation for people. May change."));
        problem.addProperty("instance", new StringSchema().description("Path of the request"));
        problem.addProperty("code", code);
        problem.addProperty("errors", new MapSchema().additionalProperties(new StringSchema())
                .description("Only with VALIDATION_FAILED: field name and what is wrong with it"));
        problem.setRequired(List.of("title", "status", "detail", "code"));
        return api -> api.getComponents().addSchemas(PROBLEM, problem);
    }

    private static List<ErrorCode> failuresOf(Operation operation, HandlerMethod handler) {
        List<ErrorCode> codes = new ArrayList<>();
        if (operation.getParameters() != null || operation.getRequestBody() != null) {
            codes.add(ErrorCode.VALIDATION_FAILED);
            codes.add(ErrorCode.INVALID_REQUEST);
        }
        if (!isMarked(handler, SecurityRequirements.class)) {
            codes.add(ErrorCode.UNAUTHENTICATED);
        }
        if (isMarked(handler, PreAuthorize.class)) {
            codes.add(ErrorCode.ACCESS_DENIED);
        }
        FailsWith own = handler.getMethodAnnotation(FailsWith.class);
        if (own != null) {
            codes.addAll(List.of(own.value()));
        }
        codes.addAll(List.of(ErrorCode.RATE_LIMITED, ErrorCode.INTERNAL_ERROR, ErrorCode.BUSY));
        return codes;
    }

    private static boolean isMarked(HandlerMethod handler, Class<? extends Annotation> annotation) {
        return handler.hasMethodAnnotation(annotation) || handler.getBeanType().isAnnotationPresent(annotation);
    }

    private static ApiResponse response(List<ErrorCode> codes) {
        MediaType problem = new MediaType().schema(new Schema<>().$ref(PROBLEM));
        for (ErrorCode code : codes) {
            Map<String, Object> example = new LinkedHashMap<>();
            example.put("title", code.status().getReasonPhrase());
            example.put("status", code.status().value());
            example.put("detail", code.meaning());
            example.put("code", code.name());
            problem.addExamples(code.name(), new Example().summary(code.meaning()).value(example));
        }
        return new ApiResponse()
                .description(codes.stream().map(Enum::name).collect(Collectors.joining(", ")))
                .content(new Content().addMediaType(
                        org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE, problem));
    }
}
