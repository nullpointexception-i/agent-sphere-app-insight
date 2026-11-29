package com.buukle.agent.insight.module.finding.service;

import com.buukle.agent.insight.module.finding.dto.RuleDefinitionVO;
import com.buukle.agent.insight.module.finding.dto.RuleRunVO;
import com.buukle.agent.insight.module.finding.entity.RuleDefinition;
import com.buukle.agent.insight.module.finding.entity.RuleRun;
import com.buukle.agent.insight.module.finding.mapper.RuleRunMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Runs the rule set for a dataset version and records the execution summary. */
@Service
public class RuleRunService {

    private static final String STATUS_COMPLETED = "COMPLETED";

    private final RuleDefinitionService definitionService;
    private final FindingService findingService;
    private final RuleRunMapper runMapper;

    public RuleRunService(RuleDefinitionService definitionService,
                          FindingService findingService, RuleRunMapper runMapper) {
        this.definitionService = definitionService;
        this.findingService = findingService;
        this.runMapper = runMapper;
    }

    public List<RuleDefinitionVO> definitions(Long tenantId, String packCode) {
        return definitionService.definitions(tenantId, packCode).stream()
                .map(RuleRunService::toVO)
                .toList();
    }

    @Transactional
    public RuleRunVO run(Long tenantId, String packCode, Long datasetVersionId,
                         String period, Long userId, String username) {
        int ruleCount = definitionService.definitions(tenantId, packCode).size();
        int findingCount = findingService.scan(datasetVersionId, tenantId, userId, username)
                .size();
        RuleRun run = new RuleRun();
        run.setTenantId(tenantId);
        run.setPackCode(packCode);
        run.setDatasetVersionId(datasetVersionId);
        run.setPeriod(period);
        run.setStatus(STATUS_COMPLETED);
        run.setRuleCount(ruleCount);
        run.setFindingCount(findingCount);
        run.setMessage("rules executed");
        run.setDeleteFlag(false);
        run.setCreatedAt(LocalDateTime.now());
        run.setFinishedAt(LocalDateTime.now());
        runMapper.insert(run);
        return toVO(run);
    }

    private static RuleDefinitionVO toVO(RuleDefinition definition) {
        return new RuleDefinitionVO(definition.getRuleCode(), definition.getName(),
                definition.getGrain(), definition.getFormula(),
                definition.getOwnerDepartment(), definition.getOverlapGroup(),
                definition.getVersion(), definition.getStatus());
    }

    private static RuleRunVO toVO(RuleRun run) {
        return new RuleRunVO(run.getId(), run.getPackCode(), run.getDatasetVersionId(),
                run.getPeriod(), run.getStatus(), run.getRuleCount(), run.getFindingCount(),
                run.getMessage(), run.getCreatedAt(), run.getFinishedAt());
    }
}
