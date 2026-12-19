package com.buukle.agent.insight.module.report.service;

import com.buukle.agent.insight.module.report.dto.CostRanking;
import com.buukle.agent.insight.module.report.dto.ExpenseRanking;
import com.buukle.agent.insight.module.report.dto.OutlineSuggestion;
import com.buukle.agent.insight.module.report.dto.OutlineSuggestion.Draft;
import com.buukle.agent.insight.module.report.dto.OutlineSuggestion.Request;
import com.buukle.agent.insight.module.report.dto.ReportOutlineDTO;
import com.buukle.agent.insight.module.report.dto.SalesRanking;
import com.buukle.agent.insight.security.dto.AsClaims;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

import static com.buukle.agent.insight.module.report.service.ChapterFailure.Reason.AS_INVALID_BODY;

/** No template writes, report creation, chat history or background jobs for a preview. */
@Service
public class OutlineSuggestionService {
    private static final ResourceBundle COPY = ResourceBundle.getBundle("outline", Locale.SIMPLIFIED_CHINESE);
    private static final int MAX_CONTENT = 8192;
    private static final int MAX_TITLE = 120;
    private static final Pattern PLAIN_TITLE = Pattern.compile("[\\p{L}\\p{N}\\p{Zs}，。？！、：（）《》【】·—.,:;!?()&'’-]+");
    private final ReportOutlineService outlines;
    private final ReportTemplateService templates;
    private final AsChapterClient as;
    private final ObjectMapper json;

    public OutlineSuggestionService(ReportOutlineService outlines, ReportTemplateService templates,
                                    AsChapterClient as, ObjectMapper json) {
        this.outlines = outlines;
        this.templates = templates;
        this.as = as;
        this.json = json.copy().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    private record Input(String instruction, String perspective, String period, Draft current,
                         Map<String, String> catalog, List<String> dimensions, List<String> metrics,
                         int maxLimit, String instructions) { }

    public OutlineSuggestion suggest(Request request, AsClaims claims, String authorization) {
        var tenant = claims.tenantId();
        var view = ReportPerspectiveCatalog.require(request.perspective());
        requireTemplate(request, view.code(), tenant);
        var dimensions = outlines.suggestionDimensions(outline(request, request.current()), tenant);
        var catalog = new LinkedHashMap<String, String>();
        view.sections().forEach(code -> catalog.put(code, COPY.getString(code)));
        boolean sales = ReportPerspectiveCatalog.SALES.equals(view.code());
        var metrics = sales ? SalesRanking.METRICS : dimensions.stream().map(dimension -> switch (dimension) {
            case CostRanking.PRODUCT_CODE -> CostRanking.DIRECT_COST;
            case ExpenseRanking.EXPENSE_CATEGORY -> ExpenseRanking.VARIABLE_COST;
            default -> throw new IllegalArgumentException("unsupported ranking dimension");
        }).toList();
        var input = new Input(request.instruction().strip(), view.code(), request.period(), request.current(), catalog,
                dimensions, metrics, Math.max(CostRanking.MAX_LIMIT, ExpenseRanking.MAX_LIMIT),
                COPY.getString("instructions"));
        String content = as.suggest(claims, authorization, input);
        var after = verified(request, tenant, content);
        return new OutlineSuggestion(request.period(), request.datasetVersionId(), view.code(), request.templateId(),
                request.templateVersion(), request.current(), after);
    }

    private void requireTemplate(Request request, String perspective, Long tenant) {
        var template = request.templateId() == null ? null : templates.get(request.templateId(), tenant);
        if (template == null ? request.templateVersion() != null : !perspective.equals(template.perspective())
                || !Objects.equals(request.templateVersion(), template.version())) {
            throw new IllegalArgumentException("template conflicts with perspective or version");
        }
    }

    private ReportOutlineDTO outline(Request request, Draft draft) {
        if (draft == null || draft.sections() == null || draft.sectionTitles() == null
                || !draft.sections().containsAll(draft.sectionTitles().keySet())
                || draft.sectionTitles().values().stream().anyMatch(title -> title == null || title.isBlank()
                    || !title.equals(title.strip()) || title.length() > MAX_TITLE || !PLAIN_TITLE.matcher(title).matches())) {
            throw new IllegalArgumentException("invalid outline");
        }
        return new ReportOutlineDTO(request.period(), request.datasetVersionId(), request.perspective(),
                draft.sections(), draft.salesRankings(), draft.costRankings(), draft.expenseRankings(), null);
    }

    private OutlineSuggestion.Draft verified(Request request, Long tenant, String content) {
        if (content.length() > MAX_CONTENT) throw new ChapterFailure(AS_INVALID_BODY);
        try {
            var body = json.readTree(content);
            var after = json.treeToValue(body, Draft.class);
            // Do not accept implicit scalar coercions, omitted fields or an empty suggestion.
            if (!body.equals(json.valueToTree(after)) || request.current().equals(after)) {
                throw new ChapterFailure(AS_INVALID_BODY);
            }
            // The same confirmation as the editor rechecks publication and source fields after the AS call.
            outlines.confirm(outline(request, after), tenant);
            return after;
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            throw new ChapterFailure(AS_INVALID_BODY);
        }
    }
}
