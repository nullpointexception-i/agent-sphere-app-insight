package com.buukle.agent.insight.module.analysis.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.analysis.dto.AnalysisCreateDTO;
import com.buukle.agent.insight.module.analysis.dto.AnalysisVO;
import com.buukle.agent.insight.module.analysis.entity.AnalysisRecord;
import com.buukle.agent.insight.module.analysis.mapper.AnalysisMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Stores and reads saved Ask Operations AI results. */
@Service
public class AnalysisService {

    private static final int LIST_LIMIT = 50;
    private static final String STATUS_COMPLETED = "COMPLETED";

    private final AnalysisMapper analysisMapper;

    public AnalysisService(AnalysisMapper analysisMapper) {
        this.analysisMapper = analysisMapper;
    }

    public AnalysisVO create(AnalysisCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.question()) || tenantId == null) {
            throw new IllegalArgumentException("question and tenant are required");
        }
        AnalysisRecord record = new AnalysisRecord();
        record.setTenantId(tenantId);
        record.setUserId(userId);
        record.setUsername(username);
        record.setQuestion(request.question().trim());
        record.setAnswer(request.answer());
        record.setSessionId(request.sessionId());
        record.setRunId(request.runId());
        record.setDatasetVersionId(request.datasetVersionId());
        record.setToolCalls(request.toolCalls());
        record.setCitations(request.citations());
        record.setStatus(STATUS_COMPLETED);
        record.setCreatedAt(LocalDateTime.now());
        analysisMapper.insert(record);
        return toVO(record);
    }

    public List<AnalysisVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return analysisMapper.selectList(Wrappers.<AnalysisRecord>lambdaQuery()
                        .eq(AnalysisRecord::getTenantId, tenantId)
                        .eq(AnalysisRecord::getDeleteFlag, false)
                        .orderByDesc(AnalysisRecord::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(AnalysisService::toVO)
                .toList();
    }

    public AnalysisVO get(Long id, Long tenantId) {
        AnalysisRecord record = analysisMapper.selectOne(Wrappers.<AnalysisRecord>lambdaQuery()
                .eq(AnalysisRecord::getId, id)
                .eq(AnalysisRecord::getTenantId, tenantId)
                .eq(AnalysisRecord::getDeleteFlag, false));
        if (record == null) {
            throw new IllegalArgumentException("analysis not found");
        }
        return toVO(record);
    }

    private static AnalysisVO toVO(AnalysisRecord record) {
        return new AnalysisVO(record.getId(), record.getQuestion(), record.getAnswer(),
                record.getSessionId(), record.getRunId(), record.getDatasetVersionId(),
                record.getStatus(), record.getCreatedAt(), record.getToolCalls(),
                record.getCitations());
    }
}
