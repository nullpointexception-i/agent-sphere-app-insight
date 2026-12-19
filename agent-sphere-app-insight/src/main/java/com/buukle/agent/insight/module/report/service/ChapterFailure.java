package com.buukle.agent.insight.module.report.service;

import org.springframework.http.HttpStatus;

/** Only stable, non-sensitive failure codes may enter the report or the job log. */
public final class ChapterFailure extends RuntimeException {
    enum Reason {
        AS_NOT_CONFIGURED, AS_NOT_AUTHORIZED, AS_TIMEOUT, AS_UNAVAILABLE, AS_EMPTY_BODY,
        AS_INVALID_BODY, AS_INVALID_CITATION, CHAPTER_CANCELLED, CHAPTER_FAILED
    }

    ChapterFailure(Reason reason) {
        super(reason.name());
    }

    static ChapterFailure fromCode(String code) {
        for (Reason reason : Reason.values()) {
            if (reason.name().equals(code)) return new ChapterFailure(reason);
        }
        return new ChapterFailure(Reason.CHAPTER_FAILED);
    }

    public HttpStatus status() {
        return Reason.AS_NOT_AUTHORIZED.name().equals(getMessage()) ? HttpStatus.FORBIDDEN : HttpStatus.SERVICE_UNAVAILABLE;
    }
}
