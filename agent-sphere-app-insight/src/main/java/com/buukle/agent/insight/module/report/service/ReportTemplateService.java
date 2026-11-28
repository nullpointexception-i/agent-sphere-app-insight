package com.buukle.agent.insight.module.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.buukle.agent.insight.module.report.dto.ReportSections;
import com.buukle.agent.insight.module.report.dto.ReportTemplateCreateDTO;
import com.buukle.agent.insight.module.report.dto.ReportTemplateVO;
import com.buukle.agent.insight.module.report.entity.ReportTemplate;
import com.buukle.agent.insight.module.report.mapper.ReportTemplateMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/** Manages reusable report templates and their published versions. */
@Service
public class ReportTemplateService {

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String DEFAULT_SCOPE = "ALL";
    private static final int LIST_LIMIT = 100;

    private final ReportTemplateMapper templateMapper;
    private final ObjectMapper objectMapper;

    public ReportTemplateService(ReportTemplateMapper templateMapper, ObjectMapper objectMapper) {
        this.templateMapper = templateMapper;
        this.objectMapper = objectMapper;
    }

    public List<ReportTemplateVO> list(Long tenantId) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenant is required");
        }
        return templateMapper.selectList(Wrappers.<ReportTemplate>lambdaQuery()
                        .eq(ReportTemplate::getTenantId, tenantId)
                        .eq(ReportTemplate::getDeleteFlag, false)
                        .orderByDesc(ReportTemplate::getId)
                        .last("LIMIT " + LIST_LIMIT))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public ReportTemplateVO create(ReportTemplateCreateDTO request, Long tenantId,
                                   Long userId, String username) {
        if (request == null || !StringUtils.hasText(request.name()) || tenantId == null) {
            throw new IllegalArgumentException("name and tenant are required");
        }
        ReportTemplate template = new ReportTemplate();
        template.setTenantId(tenantId);
        template.setName(request.name().trim());
        template.setScope(StringUtils.hasText(request.scope())
                ? request.scope().trim() : DEFAULT_SCOPE);
        template.setSections(writeSections(request.sections()));
        template.setStatus(STATUS_DRAFT);
        template.setVersion(1);
        template.setRemark(request.remark());
        template.setCreatedBy(userId);
        template.setCreatedByName(username);
        template.setCreatedAt(LocalDateTime.now());
        templateMapper.insert(template);
        return toVO(template);
    }

    @Transactional
    public ReportTemplateVO update(Long id, ReportTemplateCreateDTO request, Long tenantId) {
        ReportTemplate template = require(id, tenantId);
        if (request == null || !StringUtils.hasText(request.name())) {
            throw new IllegalArgumentException("name is required");
        }
        template.setName(request.name().trim());
        template.setScope(StringUtils.hasText(request.scope())
                ? request.scope().trim() : template.getScope());
        template.setSections(writeSections(request.sections()));
        template.setRemark(request.remark());
        template.setVersion(template.getVersion() == null ? 2 : template.getVersion() + 1);
        template.setStatus(STATUS_DRAFT);
        template.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(template);
        return toVO(template);
    }

    @Transactional
    public ReportTemplateVO publish(Long id, Long tenantId) {
        ReportTemplate template = require(id, tenantId);
        template.setStatus(STATUS_PUBLISHED);
        template.setUpdatedAt(LocalDateTime.now());
        templateMapper.updateById(template);
        return toVO(template);
    }

    /** Returns a published template or fails when it is not available to the tenant. */
    public ReportTemplate requireTemplate(Long id, Long tenantId) {
        return require(id, tenantId);
    }

    private ReportTemplate require(Long id, Long tenantId) {
        if (id == null || tenantId == null) {
            throw new IllegalArgumentException("id and tenant are required");
        }
        ReportTemplate template = templateMapper.selectOne(Wrappers.<ReportTemplate>lambdaQuery()
                .eq(ReportTemplate::getId, id)
                .eq(ReportTemplate::getTenantId, tenantId)
                .eq(ReportTemplate::getDeleteFlag, false));
        if (template == null) {
            throw new IllegalArgumentException("report template not found");
        }
        return template;
    }

    public List<String> sections(ReportTemplate template) {
        if (template == null || !StringUtils.hasText(template.getSections())) {
            return ReportSections.ALL;
        }
        try {
            List<String> parsed = objectMapper.readValue(template.getSections(),
                    new TypeReference<List<String>>() {
                    });
            return ReportSections.normalize(parsed);
        } catch (Exception e) {
            return ReportSections.ALL;
        }
    }

    private String writeSections(List<String> sections) {
        try {
            return objectMapper.writeValueAsString(ReportSections.normalize(sections));
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to serialize report sections");
        }
    }

    private ReportTemplateVO toVO(ReportTemplate template) {
        return new ReportTemplateVO(template.getId(), template.getName(), template.getScope(),
                sections(template), template.getStatus(), template.getVersion(),
                template.getRemark(), template.getCreatedAt());
    }
}
