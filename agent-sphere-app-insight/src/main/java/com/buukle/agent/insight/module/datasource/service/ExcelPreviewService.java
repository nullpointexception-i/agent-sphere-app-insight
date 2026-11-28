package com.buukle.agent.insight.module.datasource.service;

import com.buukle.agent.insight.module.datasource.dto.WorkbookPreviewVO;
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
import java.util.List;
import java.util.Locale;

/** Parses an uploaded Excel workbook into a small, reviewable preview. */
@Service
public class ExcelPreviewService {

    private static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final int MAX_SHEETS = 5;
    private static final int MAX_ROWS = 20;
    private static final int MAX_COLUMNS = 50;
    private static final int MAX_HEADER_SCAN_ROWS = 10;
    private static final int MAX_SAMPLE_VALUES = 5;

    private static final String TYPE_TEXT = "TEXT";
    private static final String TYPE_NUMBER = "NUMBER";
    private static final String TYPE_DATE = "DATE";
    private static final String TYPE_EMPTY = "EMPTY";

    public WorkbookPreviewVO preview(MultipartFile file) {
        validate(file);
        String fileName = file.getOriginalFilename() == null ? "workbook.xlsx" : file.getOriginalFilename();
        try (InputStream input = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(input)) {
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            List<WorkbookPreviewVO.SheetPreviewVO> sheets = new ArrayList<>();
            int sheetCount = Math.min(workbook.getNumberOfSheets(), MAX_SHEETS);
            for (int index = 0; index < sheetCount; index++) {
                sheets.add(readSheet(workbook.getSheetAt(index), formatter, evaluator));
            }
            return new WorkbookPreviewVO(fileName, sheets);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unable to read workbook: " + e.getMessage());
        }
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

    private static WorkbookPreviewVO.SheetPreviewVO readSheet(Sheet sheet, DataFormatter formatter,
                                                              FormulaEvaluator evaluator) {
        int headerRowIndex = findHeaderRow(sheet);
        Row headerRow = sheet.getRow(headerRowIndex);
        int columnCount = headerRow == null ? 0 : Math.min(headerRow.getLastCellNum(), MAX_COLUMNS);
        if (columnCount <= 0) {
            return new WorkbookPreviewVO.SheetPreviewVO(
                    sheet.getSheetName(), 0, List.of(), List.of(), List.of());
        }

        List<String> headers = new ArrayList<>(columnCount);
        List<List<Cell>> columnCells = new ArrayList<>(columnCount);
        for (int column = 0; column < columnCount; column++) {
            headers.add(valueOf(headerRow.getCell(column), formatter, evaluator));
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

    private static int findHeaderRow(Sheet sheet) {
        int limit = Math.min(sheet.getLastRowNum(), MAX_HEADER_SCAN_ROWS);
        for (int index = 0; index <= limit; index++) {
            Row row = sheet.getRow(index);
            if (row == null) {
                continue;
            }
            for (int column = 0; column < Math.min(row.getLastCellNum(), MAX_COLUMNS); column++) {
                Cell cell = row.getCell(column);
                if (cell != null && !valueOf(cell, new DataFormatter(Locale.ROOT), null).isBlank()) {
                    return index;
                }
            }
        }
        return 0;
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
