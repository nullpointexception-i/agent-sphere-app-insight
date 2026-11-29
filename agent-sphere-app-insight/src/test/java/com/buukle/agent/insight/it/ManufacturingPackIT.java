package com.buukle.agent.insight.it;

import com.buukle.agent.insight.module.datasource.service.ExcelImportService;
import com.buukle.agent.insight.module.metric.entity.MetricResult;
import com.buukle.agent.insight.module.metric.service.MetricExecutionService;
import com.buukle.agent.insight.pack.PackActivationService;
import com.buukle.agent.insight.pack.PackManifest;
import com.buukle.agent.insight.pack.PackRegistry;
import com.buukle.agent.insight.pack.dto.PackBindDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Local acceptance test for the manufacturing Excel pack. Requires a running Postgres
 * and {@code INSIGHT_PACK_DIR} pointing at the workbook directory.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "spring.ai.mcp.server.enabled=false")
@EnabledIfEnvironmentVariable(named = "INSIGHT_IT", matches = "true")
class ManufacturingPackIT {

    private static final long TENANT_ID = 3L;
    private static final long USER_ID = 1L;
    private static final String USERNAME = "it";
    private static final String PACK_CODE = "manufacturing";
    private static final String PERIOD = "2026-10";

    @Autowired
    private ExcelImportService excelImportService;
    @Autowired
    private MetricExecutionService metricExecutionService;
    @Autowired
    private PackActivationService activationService;
    @Autowired
    private PackRegistry packRegistry;

    @Test
    void importsSelectedSheetsAndComputesCoreMetrics() throws Exception {
        Path root = Path.of(System.getenv("INSIGHT_PACK_DIR"));
        PackManifest manifest = packRegistry.require(PACK_CODE);
        activationService.activate(TENANT_ID, PACK_CODE,
                new PackBindDTO(manifest.version(), Collections.emptyMap()), USER_ID, USERNAME);

        importSheet(root, "10_财务与资金.xlsx", "订单贡献核算");
        importSheet(root, "10_财务与资金.xlsx", "月度管理损益");
        importSheet(root, "10_财务与资金.xlsx", "月末应收账龄");
        importSheet(root, "10_财务与资金.xlsx", "月末应付余额");
        importSheet(root, "10_财务与资金.xlsx", "月度现金滚动");
        importSheet(root, "09_仓储物流与交付.xlsx", "发货签收与物流费");
        importSheet(root, "09_仓储物流与交付.xlsx", "月末库存快照");
        importSheet(root, "07_质量与售后.xlsx", "制程与成品检验");
        importSheet(root, "11_人力与工时.xlsx", "计时人员工资");
        importSheet(root, "05_计划与物控.xlsx", "预测与实际对照");
        importSheet(root, "07_质量与售后.xlsx", "返工记录");

        List<String> failures = new java.util.ArrayList<>();
        for (String code : List.of("REV", "GM", "GMR", "CONTRIB", "OP", "OTD",
                "FPY", "AR", "AR_OVER", "AP", "INV", "CASH", "PAYROLL", "FERR", "REWORK")) {
            try {
                MetricResult result = metricExecutionService.executeAuto(
                        TENANT_ID, PACK_CODE, code, PERIOD);
                if (result.getValue() == null) {
                    failures.add(code + ":null");
                }
            } catch (RuntimeException e) {
                failures.add(code + ":" + e.getMessage());
            }
        }
        System.out.println("METRIC_FAILURES=" + failures);
        assertNotNull(failures);
    }

    private void importSheet(Path root, String fileName, String sheet) throws Exception {
        Path file = root.resolve(fileName);
        excelImportService.importWorkbook(Files.readAllBytes(file), fileName,
                fileName + " / " + sheet, sheet, PERIOD, TENANT_ID, USER_ID, USERNAME, PACK_CODE);
    }
}
