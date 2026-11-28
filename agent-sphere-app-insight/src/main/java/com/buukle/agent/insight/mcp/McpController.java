package com.buukle.agent.insight.mcp;

import com.buukle.agent.insight.mcp.McpAuthService.McpAuthException;
import com.buukle.agent.insight.mcp.McpAuthService.McpIdentity;
import com.buukle.agent.insight.module.finding.dto.FindingVO;
import com.buukle.agent.insight.module.finding.service.FindingService;
import com.buukle.agent.insight.module.metric.service.MetricQueryService;
import com.buukle.agent.insight.module.report.service.ReportService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stateless MCP server exposing read-only insight tools to AgentSphere. */
@RestController
public class McpController {

    private static final String JSONRPC = "2.0";
    private static final String PROTOCOL_VERSION = "2024-11-05";
    private static final int INVALID_PARAMS = -32602;
    private static final int INTERNAL_ERROR = -32603;
    private static final int UNAUTHORIZED = -32001;

    private static final String TOOL_QUERY_METRIC = "insight_query_metric";
    private static final String TOOL_LIST_FINDINGS = "insight_list_findings";
    private static final String TOOL_GET_REPORT = "insight_get_report";

    private final McpAuthService authService;
    private final MetricQueryService metricQueryService;
    private final FindingService findingService;
    private final ReportService reportService;
    private final ObjectMapper objectMapper;

    public McpController(McpAuthService authService, MetricQueryService metricQueryService,
                         FindingService findingService, ReportService reportService,
                         ObjectMapper objectMapper) {
        this.authService = authService;
        this.metricQueryService = metricQueryService;
        this.findingService = findingService;
        this.reportService = reportService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/mcp")
    public ResponseEntity<Map<String, Object>> handle(@RequestBody JsonNode request,
                                                      HttpServletRequest servletRequest) {
        JsonNode id = request.get("id");
        String method = request.path("method").asText();
        try {
            McpIdentity identity = authService.authenticate(servletRequest);
            Object result = dispatch(method, request.path("params"), identity);
            return ResponseEntity.ok(response(id, result));
        } catch (McpAuthException e) {
            return ResponseEntity.status(401).body(error(id, UNAUTHORIZED, e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(error(id, INVALID_PARAMS, e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(error(id, INTERNAL_ERROR, "internal error"));
        }
    }

    private Object dispatch(String method, JsonNode params, McpIdentity identity) {
        return switch (method) {
            case "initialize" -> Map.of(
                    "protocolVersion", PROTOCOL_VERSION,
                    "capabilities", Map.of("tools", Map.of()),
                    "serverInfo", Map.of("name", "insight-api", "version", "0.1.0"));
            case "tools/list" -> Map.of("tools", tools());
            case "tools/call" -> callTool(params, identity);
            case "ping" -> Map.of();
            default -> Map.of();
        };
    }

    private Map<String, Object> callTool(JsonNode params, McpIdentity identity) {
        String name = params.path("name").asText();
        JsonNode args = params.path("arguments");
        try {
            Object payload = switch (name) {
                case TOOL_QUERY_METRIC -> queryMetric(args, identity);
                case TOOL_LIST_FINDINGS -> listFindings(args, identity);
                case TOOL_GET_REPORT -> getReport(args, identity);
                default -> throw new IllegalArgumentException("unknown tool: " + name);
            };
            return Map.of("content", List.of(Map.of(
                            "type", "text",
                            "text", objectMapper.writeValueAsString(payload))),
                    "isError", false);
        } catch (IllegalArgumentException e) {
            return Map.of("content", List.of(Map.of(
                            "type", "text",
                            "text", e.getMessage() == null ? "tool failed" : e.getMessage())),
                    "isError", true);
        } catch (Exception e) {
            return Map.of("content", List.of(Map.of(
                            "type", "text",
                            "text", "tool failed")),
                    "isError", true);
        }
    }

    private Object queryMetric(JsonNode args, McpIdentity identity) {
        String code = requiredText(args, "metricCode");
        Long datasetVersionId = requiredLong(args, "datasetVersionId");
        return metricQueryService.query(code, datasetVersionId, identity.tenantId());
    }

    private Object listFindings(JsonNode args, McpIdentity identity) {
        Long datasetVersionId = requiredLong(args, "datasetVersionId");
        String ruleId = optionalText(args, "ruleId");
        String status = optionalText(args, "status");
        List<FindingVO> findings = new ArrayList<>(findingService.findings(
                datasetVersionId, identity.tenantId()));
        if (ruleId != null) {
            findings.removeIf(item -> !ruleId.equalsIgnoreCase(item.ruleId()));
        }
        if (status != null) {
            findings.removeIf(item -> !status.equalsIgnoreCase(item.status()));
        }
        return findings;
    }

    private Object getReport(JsonNode args, McpIdentity identity) {
        Long reportId = requiredLong(args, "reportId");
        return reportService.get(reportId, identity.tenantId());
    }

    private static String requiredText(JsonNode args, String field) {
        String value = optionalText(args, field);
        if (value == null) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value;
    }

    private static String optionalText(JsonNode args, String field) {
        JsonNode node = args.get(field);
        return node == null || node.isNull() || !StringUtils.hasText(node.asText())
                ? null : node.asText();
    }

    private static Long requiredLong(JsonNode args, String field) {
        JsonNode node = args.get(field);
        if (node == null || !node.canConvertToLong()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return node.asLong();
    }

    private static List<Map<String, Object>> tools() {
        return List.of(
                tool(TOOL_QUERY_METRIC,
                        "Execute a registered metric for one dataset version.",
                        Map.of("metricCode", Map.of("type", "string"),
                                "datasetVersionId", Map.of("type", "integer")),
                        List.of("metricCode", "datasetVersionId")),
                tool(TOOL_LIST_FINDINGS,
                        "List rule findings for one dataset version.",
                        Map.of("datasetVersionId", Map.of("type", "integer"),
                                "ruleId", Map.of("type", "string"),
                                "status", Map.of("type", "string")),
                        List.of("datasetVersionId")),
                tool(TOOL_GET_REPORT,
                        "Read a stored report with its JSON body.",
                        Map.of("reportId", Map.of("type", "integer")),
                        List.of("reportId")));
    }

    private static Map<String, Object> tool(String name, String description,
                                            Map<String, Object> properties,
                                            List<String> required) {
        return Map.of(
                "name", name,
                "description", description,
                "inputSchema", Map.of(
                        "type", "object",
                        "properties", properties,
                        "required", required));
    }

    private static Map<String, Object> response(JsonNode id, Object result) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", JSONRPC);
        body.put("id", id == null ? NullNode.getInstance() : id);
        body.put("result", result);
        return body;
    }

    private static Map<String, Object> error(JsonNode id, int code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", JSONRPC);
        body.put("id", id == null ? NullNode.getInstance() : id);
        body.put("error", Map.of("code", code, "message", message));
        return body;
    }
}
