package com.buukle.agent.insight.module.report.controller;

import com.buukle.agent.insight.common.dto.ApiResponse;
import com.buukle.agent.insight.module.report.dto.OutlineSuggestion;
import com.buukle.agent.insight.module.report.service.ChapterFailure;
import com.buukle.agent.insight.module.report.service.OutlineSuggestionService;
import com.buukle.agent.insight.security.dto.AsClaims;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OutlineSuggestionController {
    private final OutlineSuggestionService suggestions;

    @PostMapping("/api/v1/insight/reports/outline/suggest")
    public ResponseEntity<ApiResponse<OutlineSuggestion>> suggest(@Valid @RequestBody OutlineSuggestion.Request request,
            @RequestAttribute(AsClaims.REQUEST_ATTRIBUTE) AsClaims claims,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        try {
            var preview = suggestions.suggest(request, claims, authorization);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(preview));
        } catch (ChapterFailure failure) {
            var status = failure.status();
            return ResponseEntity.status(status).body(ApiResponse.error(status.value(), failure.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST.value(), "INVALID_OUTLINE"));
        }
    }
}
