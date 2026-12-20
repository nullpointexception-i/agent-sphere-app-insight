package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.SalesMapping;
import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO;
import com.buukle.agent.insight.module.datasource.mapper.ImportFileMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Parses an uploaded Excel workbook into a small, reviewable preview. */
@Service
@RequiredArgsConstructor
public class ExcelPreviewService {

    private final ImportFileMapper fileMapper;
    private final ObjectMapper json;

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_SHEETS = 5;
    private static final int MAX_ROWS = 20;
    private static final int MAX_COLUMNS = SalesWorkbook.MAX_COLUMNS;
    private static final int MAX_SAMPLE_VALUES = 5;

    private static final String TYPE_TEXT = "TEXT";
    private static final String TYPE_NUMBER = "NUMBER";
    private static final String TYPE_DATE = "DATE";
    private static final String TYPE_EMPTY = "EMPTY";

    public WorkbookPreviewVO preview(MultipartFile file) {
        return preview(file, null, null);
    }

    public WorkbookPreviewVO preview(MultipartFile file, SalesMapping mapping, Long tenantId) {
        return preview(file, mapping, tenantId, null);
    }

    public WorkbookPreviewVO preview(MultipartFile file, SalesMapping mapping, Long tenantId,
                                     String importPeriod) {
        validate(file);
        String fileName = file.getOriginalFilename() == null ? "workbook.xlsx" : file.getOriginalFilename();
        try (InputStream input = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(input)) {
            return inspect(workbook, fileName, mapping, tenantId, importPeriod).preview();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
    }

    record Inspection(WorkbookPreviewVO preview, List<String> headers, List<Map<String, String>> rows,
                      Map<String, List<Map<String, String>>> rowsByPeriod) {
    }

    Inspection inspect(Workbook workbook, String fileName, SalesMapping mapping, Long tenantId) {
        return inspect(workbook, fileName, mapping, tenantId, null);
    }

    Inspection inspect(Workbook workbook, String fileName, SalesMapping mapping, Long tenantId,
                       String importPeriod) {
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        List<WorkbookPreviewVO.SheetPreviewVO> sheets = new ArrayList<>();
        List<SalesWorkbook.Candidate> candidates = new ArrayList<>();
        for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
            if (workbook.isSheetHidden(index) || workbook.isSheetVeryHidden(index)) continue;
            candidates.add(SalesWorkbook.suggest(workbook.getSheetAt(index), formatter));
        }
        var names = candidates.stream().map(c -> c.sheet().getSheetName()).toList();
        var saved = tenantId != null && mapping == null && !names.isEmpty()
                ? savedLayout(tenantId, workbook, names, formatter, evaluator) : null;
        var effective = saved == null ? mapping : saved;
        var selected = select(candidates, effective);
        List<String> headers = List.of();
        for (var candidate : candidates) {
            boolean active = candidate.sheet() == selected.sheet();
            if (sheets.size() >= MAX_SHEETS && !active) continue;
            int row = active ? selected.row() : candidate.row();
            var sheet = readSheet(candidate.sheet(), row - 1, formatter, evaluator);
            sheets.add(sheet);
            if (active) headers = sheet.headers();
        }
        if (effective == null ? headers.stream().anyMatch(h -> CostWorkbook.component(h) != null) : effective.cost()) {
            var cost = CostWorkbook.read(selected, headers, names, effective, saved != null,
                    importPeriod, formatter, evaluator);
            return new Inspection(new WorkbookPreviewVO(fileName, sheets, cost.review(), cost.summary()),
                    headers, cost.rows(), java.util.Collections.emptyMap());
        }
        String type = effective == null ? FulfillmentWorkbook.suggestType(headers)
                : effective.fulfillment() ? effective.tableType() : null;
        if (type != null) {
            var result = FulfillmentWorkbook.read(type, selected, headers, names, effective, saved != null,
                    importPeriod, formatter, evaluator);
            var preview = new WorkbookPreviewVO(fileName, sheets, result.review(), null, List.of(), result.summaries());
            return new Inspection(preview, headers, List.of(), result.rowsByPeriod());
        }
        var table = effective == null ? FinanceWorkbook.suggestTable(headers) : effective.tableType();
        if (table == null && effective == null) table = BudgetWorkbook.suggestTable(headers);
        if (SalesMapping.finance(table)) {
            var finance = FinanceWorkbook.read(table, selected, headers, names, effective, saved != null,
                    importPeriod, formatter, evaluator);
            return new Inspection(new WorkbookPreviewVO(fileName, sheets, finance.review(), null, finance.summaries(), List.of()),
                    headers, List.of(), finance.byMonth());
        }
        if (SalesMapping.BUDGET.equals(table)) {
            var budget = BudgetWorkbook.read(selected, headers, names, effective, saved != null,
                    importPeriod, formatter, evaluator);
            return new Inspection(new WorkbookPreviewVO(fileName, sheets, budget.review(), null,
                    budget.summaries(), List.of()), headers, List.of(), budget.rowsByMonth());
        }
        var sales = SalesWorkbook.read(selected, headers, names, effective, saved != null,
                importPeriod, formatter, evaluator);
        return new Inspection(new WorkbookPreviewVO(fileName, sheets, sales.preview()), headers, sales.rows(),
                sales.rowsByPeriod());
    }

    private SalesMapping savedLayout(Long tenantId, Workbook workbook, List<String> names,
                                     DataFormatter formatter, FormulaEvaluator evaluator) {
        for (String rule : fileMapper.salesLayouts(tenantId, names)) {
            try {
                var saved = json.readValue(rule, SalesMapping.class);
                Sheet sheet = workbook.getSheet(saved.sheet());
                Row row = sheet.getRow(saved.headerRow() - 1);
                if (row == null) continue;
                var candidate = new SalesWorkbook.Candidate(sheet, saved.headerRow(), 0);
                var headers = headers(row, formatter, evaluator);
                if (SalesWorkbook.layout(candidate, headers).equals(saved.layout())) return saved;
            } catch (JsonProcessingException e) {
                // An incompatible old layout must not stop fresh recognition.
            }
        }
        return null;
    }

    private static List<String> headers(Row row, DataFormatter formatter, FormulaEvaluator evaluator) {
        List<String> headers = new ArrayList<>();
        for (int column = 0; column < Math.min(row.getLastCellNum(), MAX_COLUMNS); column++) {
            headers.add(valueOf(row.getCell(column), formatter, evaluator));
        }
        return headers;
    }

    private static SalesWorkbook.Candidate select(List<SalesWorkbook.Candidate> candidates, SalesMapping mapping) {
        if (mapping == null) {
            return candidates.stream().max(Comparator.comparingInt(SalesWorkbook.Candidate::score))
                    .orElseThrow(() -> new IllegalArgumentException("workbook has no visible sheets"));
        }
        var selected = candidates.stream().filter(c -> c.sheet().getSheetName().equals(mapping.sheet())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("sheet not found"));
        if (mapping.headerRow() == null) return selected;
        if (mapping.headerRow() < 1 || mapping.headerRow() > selected.sheet().getLastRowNum() + 1) {
            throw new IllegalArgumentException("invalid header row");
        }
        return new SalesWorkbook.Candidate(selected.sheet(), mapping.headerRow(), selected.score());
    }

    private static void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("file exceeds 20 MB");
        }
        String name = file.getOriginalFilename();
        if (name == null) {
            throw new IllegalArgumentException("file name is required");
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls")) {
            throw new IllegalArgumentException("only .xlsx and .xls are supported");
        }
    }

    private static WorkbookPreviewVO.SheetPreviewVO readSheet(Sheet sheet, int headerRowIndex,
                                                              DataFormatter formatter, FormulaEvaluator evaluator) {
        Row headerRow = sheet.getRow(headerRowIndex);
        int columnCount = headerRow == null ? 0 : Math.min(headerRow.getLastCellNum(), MAX_COLUMNS);
        if (columnCount <= 0) {
            return new WorkbookPreviewVO.SheetPreviewVO(
                    sheet.getSheetName(), 0, List.of(), List.of(), List.of());
        }

        List<String> headers = headers(headerRow, formatter, evaluator);
        List<List<Cell>> columnCells = new ArrayList<>(columnCount);
        for (int column = 0; column < columnCount; column++) {
            columnCells.add(new ArrayList<>());
        }

        List<List<String>> rows = new ArrayList<>();
        int lastRow = Math.min(sheet.getLastRowNum(), headerRowIndex + MAX_ROWS);
        for (int rowIndex = headerRowIndex + 1; rowIndex <= lastRow; rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null) {
                continue;
            }
            List<String> values = new ArrayList<>(columnCount);
            boolean hasValue = false;
            for (int column = 0; column < columnCount; column++) {
                Cell cell = row.getCell(column);
                String value = valueOf(cell, formatter, evaluator);
                values.add(value);
                if (!value.isBlank()) {
                    hasValue = true;
                    if (columnCells.get(column).size() < MAX_SAMPLE_VALUES) {
                        columnCells.get(column).add(cell);
                    }
                }
            }
            if (hasValue) {
                rows.add(values);
            }
        }

        List<WorkbookPreviewVO.ColumnPreviewVO> columns = new ArrayList<>(columnCount);
        for (int column = 0; column < columnCount; column++) {
            List<Cell> samples = columnCells.get(column);
            List<String> sampleValues = samples.stream()
                    .map(cell -> valueOf(cell, formatter, evaluator))
                    .toList();
            columns.add(new WorkbookPreviewVO.ColumnPreviewVO(
                    headers.get(column), inferType(samples), sampleValues));
        }
        return new WorkbookPreviewVO.SheetPreviewVO(
                sheet.getSheetName(), sheet.getLastRowNum() + 1, headers, rows, columns);
    }

    private static String valueOf(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        String value = evaluator == null
                ? formatter.formatCellValue(cell)
                : formatter.formatCellValue(cell, evaluator);
        return value == null ? "" : value.trim();
    }

    private static String inferType(List<Cell> cells) {
        if (cells.isEmpty()) {
            return TYPE_EMPTY;
        }
        boolean allNumeric = true;
        boolean allDate = true;
        for (Cell cell : cells) {
            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType()
                    : cell.getCellType();
            if (type == CellType.BLANK) {
                continue;
            }
            boolean date = type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell);
            boolean number = type == CellType.NUMERIC && !date;
            if (!date) {
                allDate = false;
            }
            if (!number) {
                allNumeric = false;
            }
            if (!date && !number) {
                return TYPE_TEXT;
            }
        }
        if (allDate) {
            return TYPE_DATE;
        }
        if (allNumeric) {
            return TYPE_NUMBER;
        }
        return TYPE_TEXT;
    }
}
