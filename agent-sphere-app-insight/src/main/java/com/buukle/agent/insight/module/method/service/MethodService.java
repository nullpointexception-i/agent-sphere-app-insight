package com.buukle.agent.insight.module.method.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.action.service.ActionService;
import com.buukle.agent.insight.module.dataset.dto.QualityCheckVO;
import com.buukle.agent.insight.module.dataset.entity.DatasetVersion;
import com.buukle.agent.insight.module.dataset.entity.FieldMapping;
import com.buukle.agent.insight.module.dataset.mapper.DatasetVersionMapper;
import com.buukle.agent.insight.module.dataset.mapper.FieldMappingMapper;
import com.buukle.agent.insight.module.dataset.service.QualityCheckService;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.method.dto.MethodCreateDTO;
import com.buukle.agent.insight.module.method.dto.MethodRunVO;
import com.buukle.agent.insight.module.method.dto.MethodVersionVO;
import com.buukle.agent.insight.module.method.dto.MethodVO;
import com.buukle.agent.insight.module.method.entity.AnalysisMethod;
import com.buukle.agent.insight.module.method.entity.AnalysisMethodVersion;
import com.buukle.agent.insight.module.method.mapper.AnalysisMethodMapper;
import com.buukle.agent.insight.module.method.mapper.AnalysisMethodVersionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Manages reusable analysis methods and checks whether their inputs are ready. */
@Service
public class MethodService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final List<String> REQUIRED_FIELDS = List.of(
            "net_revenue", "gross_profit", "receivable_amount", "delivered", "on_time");
    private static final String GAP_MAPPING = "MAPPING_MISSING:";
    private static final String GAP_NO_FINDINGS = "NO_FINDINGS";
    private static final String GAP_QUALITY_WARN = "QUALITY_WARN";
    private static final String GAP_NO_ACTIONS = "NO_ACTIONS";
    private static final String STEP_READY = "READY";
    private static final String STEP_PARTIAL = "PARTIAL";
    private static final int LIST_LIMIT = 100;

    private record SeedMethod(String name, String category, String applicableScope,
                              String evidenceRequirements, List<String> steps) {
    }

    private static final List<SeedMethod> SEED_METHODS = List.of(
            new SeedMethod("收入下滑归因", "经营分析", "月度收入环比或同比下滑",
                    "收入明细、价格与销量、客户结构",
                    List.of("拆分价格与销量影响", "定位下滑客户与产品", "复核异常订单与退货",
                            "形成改善假设与验证口径")),
            new SeedMethod("毛利下滑归因", "经营分析", "毛利额或毛利率下降",
                    "成本明细、产品结构、价格折扣",
                    List.of("拆分成本与结构影响", "识别负毛利订单", "核对折扣与返利",
                            "给出价格与结构改善建议")),
            new SeedMethod("负贡献订单排查", "规则诊断", "存在负贡献或负毛利订单",
                    "订单行贡献、成本分摊口径",
                    List.of("筛选负贡献订单行", "核对成本与费用分摊", "确认是否一次性因素",
                            "登记处置动作")),
            new SeedMethod("交付延期分析", "交付与履约", "准时交付率低于目标",
                    "交付日期、订单行、产能与缺料记录",
                    List.of("按客户与产品统计延期", "识别瓶颈工序与缺料", "评估加班与外协方案",
                            "跟踪改善措施")),
            new SeedMethod("应收逾期分析", "资金与风险", "应收逾期天数或金额上升",
                    "应收账龄、客户信用、回款记录",
                    List.of("按客户分层账龄", "识别高风险客户", "制定催收与授信调整",
                            "复盘回款结果")),
            new SeedMethod("客户结构分析", "结构分析", "评估客户集中度与贡献",
                    "客户收入、毛利与回款",
                    List.of("计算客户收入与毛利占比", "识别头部客户依赖", "评估客户生命周期",
                            "提出结构优化方向")),
            new SeedMethod("产品结构分析", "结构分析", "评估产品组合与贡献",
                    "产品收入、毛利与销量",
                    List.of("计算产品收入与毛利贡献", "识别低效产品", "评估产线约束",
                            "提出产品组合建议")),
            new SeedMethod("价格与成本拆解", "经营分析", "价格或成本波动影响利润",
                    "价格明细、BOM 成本、采购价",
                    List.of("拆解售价与成本变化", "量化对毛利的影响", "识别关键成本项",
                            "形成定价与采购建议")),
            new SeedMethod("产能约束检查", "预测与优化", "评估产能对交付与增长的限制",
                    "产能标准工时、负荷、加班与外协",
                    List.of("测算关键工序负荷", "识别瓶颈产能", "评估加班与外协成本",
                            "给出产能配置建议")),
            new SeedMethod("预算差异分析", "预算与履约", "预算与实际出现偏差",
                    "预算版本、实际发生额、口径说明",
                    List.of("按科目计算差异", "区分价格与数量差异", "识别一次性因素",
                            "提出纠偏措施")),
            new SeedMethod("现金流压力测试", "资金与风险", "评估回款延迟与支出压力",
                    "期初现金、回款计划、固定支出",
                    List.of("设定回款延迟情景", "测算现金缺口", "评估融资与压降空间",
                            "形成现金安全垫建议")),
            new SeedMethod("经营复盘模板", "复盘", "月度或季度经营复盘",
                    "目标、实际、差距原因与动作",
                    List.of("对比目标与实际", "复盘关键差距原因", "评估动作有效性",
                            "确定下期重点")));

    private final AnalysisMethodMapper methodMapper;
    private final AnalysisMethodVersionMapper versionMapper;
    private final DatasetVersionMapper datasetVersionMapper;
    private final FieldMappingMapper fieldMappingMapper;
    private final FindingService findingService;
    private final QualityCheckService qualityCheckService;
    private final ActionService actionService;
    private final ObjectMapper objectMapper;

    public MethodService(AnalysisMethodMapper methodMapper,
                         AnalysisMethodVersionMapper versionMapper,
                         DatasetVersionMapper datasetVersionMapper,
                         FieldMappingMapper fieldMappingMapper,
                         FindingService findingService,
                         QualityCheckService qualityCheckService,
                         ActionService actionService,
                         ObjectMapper objectMapper) {
        this.methodMapper = methodMapper;
        this.versionMapper = versionMapper;
        this.datasetVersionMapper = datasetVersionMapper;
        this.fieldMappingMapper = fieldMappingMapper;
        this.findingService = findingService;
        this.qualityCheckService = qualityCheckService;
        this.actionService = actionService;
        this.objectMapper = objectMapper;
    }

    public List<MethodVO> list(Long tenantId, String keyword) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return methodMapper.selectList(Wrappers.<AnalysisMethod>lambdaQuery()
                        .eq(AnalysisMethod::getTenantId, tenantId)
                        .eq(AnalysisMethod::getDeleteFlag, false)
                        .like(StringUtils.hasText(keyword), AnalysisMethod::getName,
                                keyword == null ? null : keyword.trim())
                        .orderByDesc(AnalysisMethod::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public MethodVO create(MethodCreateDTO request, Long tenantId, Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.name()) || tenantId == null) {
            throw new IllegalArgumentException("name and tenant are required");
        }
        AnalysisMethod method = new AnalysisMethod();
        method.setTenantId(tenantId);
        method.setName(request.name().trim());
        method.setCategory(request.category());
        method.setDescription(request.description());
        method.setSteps(writeSteps(request.steps()));
        method.setApplicableScope(request.applicableScope());
        method.setEvidenceRequirements(request.evidenceRequirements());
        method.setProblem(request.problem());
        method.setDataScope(request.dataScope());
        method.setOutput(request.output());
        method.setHumanReview(request.humanReview());
        method.setStatus(STATUS_DRAFT);
        method.setVersion(1);
        method.setCreatedBy(userId);
        method.setCreatedByName(username);
        method.setCreatedAt(LocalDateTime.now());
        methodMapper.insert(method);
        return toVO(method);
    }

    @Transactional
    public MethodVO update(Long id, MethodCreateDTO request, Long tenantId) {
        AnalysisMethod method = require(id, tenantId);
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        saveVersion(method);
        method.setName(request.name().trim());
        method.setCategory(request.category());
        method.setDescription(request.description());
        method.setSteps(writeSteps(request.steps()));
        method.setApplicableScope(request.applicableScope());
        method.setEvidenceRequirements(request.evidenceRequirements());
        method.setProblem(request.problem());
        method.setDataScope(request.dataScope());
        method.setOutput(request.output());
        method.setHumanReview(request.humanReview());
        method.setVersion(method.getVersion() == null ? 2 : method.getVersion() + 1);
        method.setStatus(STATUS_DRAFT);
        method.setUpdatedAt(LocalDateTime.now());
        methodMapper.updateById(method);
        return toVO(method);
    }

    @Transactional
    public MethodVO publish(Long id, Long tenantId, String reviewer) {
        AnalysisMethod method = require(id, tenantId);
        method.setStatus(STATUS_PUBLISHED);
        method.setReviewedBy(reviewer);
        method.setReviewedAt(LocalDateTime.now());
        method.setUpdatedAt(LocalDateTime.now());
        methodMapper.updateById(method);
        return toVO(method);
    }

    /** Applies a method and reports which inputs are ready or missing. */
    public MethodRunVO run(Long id, Long datasetVersionId, Long tenantId) {
        AnalysisMethod method = require(id, tenantId);
        DatasetVersion version = datasetVersionMapper.selectOne(
                Wrappers.<DatasetVersion>lambdaQuery()
                        .eq(DatasetVersion::getId, datasetVersionId)
                        .eq(DatasetVersion::getTenantId, tenantId)
                        .eq(DatasetVersion::getDeleteFlag, false));
        if (version == null) {
            throw new IllegalArgumentException("dataset version not found");
        }
        Set<String> gaps = new LinkedHashSet<>();
        Set<String> mapped = new LinkedHashSet<>();
        for (FieldMapping mapping : fieldMappingMapper.selectList(
                Wrappers.<FieldMapping>lambdaQuery()
                        .eq(FieldMapping::getDatasetVersionId, datasetVersionId)
                        .eq(FieldMapping::getTenantId, tenantId)
                        .eq(FieldMapping::getDeleteFlag, false))) {
            mapped.add(mapping.getSemanticField());
        }
        for (String field : REQUIRED_FIELDS) {
            if (!mapped.contains(field)) {
                gaps.add(GAP_MAPPING + field);
            }
        }
        if (findingService.findings(datasetVersionId, tenantId).isEmpty()) {
            gaps.add(GAP_NO_FINDINGS);
        }
        List<QualityCheckVO> checks = qualityCheckService.latest(datasetVersionId, tenantId);
        if (checks.stream().anyMatch(check -> "WARN".equalsIgnoreCase(check.status()))) {
            gaps.add(GAP_QUALITY_WARN);
        }
        boolean hasActions = actionService.list(tenantId, null).stream()
                .anyMatch(action -> datasetVersionId.equals(action.datasetVersionId()));
        if (!hasActions) {
            gaps.add(GAP_NO_ACTIONS);
        }

        List<String> steps = steps(method);
        List<MethodRunVO.StepResult> results = new ArrayList<>();
        for (int index = 0; index < steps.size(); index++) {
            boolean first = index == 0;
            String status = gaps.isEmpty() || first ? STEP_READY : STEP_PARTIAL;
            String note = gaps.isEmpty() || first ? null : gaps.iterator().next();
            results.add(new MethodRunVO.StepResult(index + 1, steps.get(index), status, note));
        }
        return new MethodRunVO(method.getId(), method.getName(), method.getVersion(),
                datasetVersionId, results, new ArrayList<>(gaps));
    }

    @Transactional
    public int seedDefaults(Long tenantId, Long userId, String username) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        Set<String> existing = methodMapper.selectList(Wrappers.<AnalysisMethod>lambdaQuery()
                        .eq(AnalysisMethod::getTenantId, tenantId)
                        .eq(AnalysisMethod::getDeleteFlag, false))
                .stream()
                .map(AnalysisMethod::getName)
                .collect(Collectors.toSet());
        int created = 0;
        for (SeedMethod seed : SEED_METHODS) {
            if (existing.contains(seed.name())) {
                continue;
            }
            AnalysisMethod method = new AnalysisMethod();
            method.setTenantId(tenantId);
            method.setName(seed.name());
            method.setCategory(seed.category());
            method.setSteps(writeSteps(seed.steps()));
            method.setApplicableScope(seed.applicableScope());
            method.setEvidenceRequirements(seed.evidenceRequirements());
            method.setStatus(STATUS_DRAFT);
            method.setVersion(1);
            method.setCreatedBy(userId);
            method.setCreatedByName(username);
            method.setCreatedAt(LocalDateTime.now());
            methodMapper.insert(method);
            created++;
        }
        return created;
    }

    public List<MethodVersionVO> versions(Long id, Long tenantId) {
        require(id, tenantId);
        return versionMapper.selectList(Wrappers.<AnalysisMethodVersion>lambdaQuery()
                        .eq(AnalysisMethodVersion::getTenantId, tenantId)
                        .eq(AnalysisMethodVersion::getMethodId, id)
                        .orderByDesc(AnalysisMethodVersion::getVersion))
                .stream()
                .map(item -> new MethodVersionVO(item.getId(), item.getVersion(),
                        item.getCreatedByName(), item.getCreatedAt()))
                .toList();
    }

    private void saveVersion(AnalysisMethod method) {
        try {
            AnalysisMethodVersion version = new AnalysisMethodVersion();
            version.setTenantId(method.getTenantId());
            version.setMethodId(method.getId());
            version.setVersion(method.getVersion() == null ? 1 : method.getVersion());
            version.setSnapshot(objectMapper.writeValueAsString(new Snapshot(
                    method.getName(), method.getCategory(), method.getDescription(),
                    steps(method), method.getApplicableScope(), method.getEvidenceRequirements(),
                    method.getProblem(), method.getDataScope(), method.getOutput(),
                    method.getHumanReview(), method.getVersion())));
            version.setCreatedByName(method.getCreatedByName());
            version.setCreatedAt(LocalDateTime.now());
            versionMapper.insert(version);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to snapshot method version");
        }
    }

    private record Snapshot(String name, String category, String description,
                            List<String> steps, String applicableScope,
                            String evidenceRequirements, String problem, String dataScope,
                            String output, String humanReview, Integer version) {
    }

    private AnalysisMethod require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        AnalysisMethod method = methodMapper.selectOne(Wrappers.<AnalysisMethod>lambdaQuery()
                .eq(AnalysisMethod::getId, id)
                .eq(AnalysisMethod::getTenantId, tenantId)
                .eq(AnalysisMethod::getDeleteFlag, false));
        if (method == null) {
            throw new IllegalArgumentException("analysis method not found");
        }
        return method;
    }

    private String writeSteps(List<String> steps) {
        try {
            List<String> normalized = steps == null ? List.of()
                    : steps.stream().filter(StringUtils::hasText).map(String::trim).toList();
            return objectMapper.writeValueAsString(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize method steps");
        }
    }

    private List<String> steps(AnalysisMethod method) {
        if (!StringUtils.hasText(method.getSteps())) {
            return List.of();
        }
        try {
            return objectMapper.readValue(method.getSteps(), new TypeReference<List<String>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    private MethodVO toVO(AnalysisMethod method) {
        return new MethodVO(method.getId(), method.getName(), method.getCategory(),
                method.getDescription(), steps(method), method.getApplicableScope(),
                method.getEvidenceRequirements(), method.getProblem(), method.getDataScope(),
                method.getOutput(), method.getHumanReview(), method.getStatus(),
                method.getVersion(), method.getCreatedByName(), method.getReviewedBy(),
                method.getReviewedAt(), method.getCreatedAt());
    }
}
