package com.fusionsolar.monitoring.service;

import com.fusionsolar.monitoring.dto.PerformanceReportRowDto;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/** Executable without Spring: check every supplied row and the filter boundaries. */
public final class ProductionReport2025OverrideChecks {
    private static final LocalDate START = LocalDate.of(2025, 1, 1);
    private static final LocalDate END = LocalDate.of(2025, 12, 31);
    private static int checks;

    public static void main(String[] args) throws Exception { run(); }

    static void run() throws Exception {
        checks = 0;
        var rows = load();
        equal(rows.size(), 158);
        for (var source : rows) {
            var dto = row(source.get("site"));
            dto.setEstimatedDaysCount(123);
            dto.setGridConnectionDate("2026-01-01");
            dto.setDataStatus("MISSING_ORIGIN_DATE");
            ProductionReport2025Overrides.apply(dto, START, END);
            for (var entry : source.entrySet()) {
                String field = entry.getKey(), value = entry.getValue();
                if (field.equals("site") || value.isBlank()) continue;
                Object actual = PerformanceReportRowDto.class.getMethod("get" + Character.toUpperCase(field.charAt(0))
                        + field.substring(1)).invoke(dto);
                if (actual instanceof Number n) near(n.doubleValue(), Double.parseDouble(value));
                else equal(actual, value);
            }
            equal(dto.getSiteStatus(), "HEALTHY");
            equal(dto.getSiteCode(), "NE=123");
            equal(dto.getDataStatus(), "OK");
            equal(dto.getFilterStartDate(), START.toString());
            equal(dto.getFilterEndDate(), END.toString());
            // Live status and identity are not replaced by the spreadsheet.
            for (var bounds : List.of(new LocalDate[]{START.plusDays(1), END},
                    new LocalDate[]{START, END.minusDays(1)}, new LocalDate[]{START.minusDays(1), END},
                    new LocalDate[]{START, END.plusDays(1)},
                    new LocalDate[]{START.plusYears(1), END.plusYears(1)})) {
                var untouched = row(source.get("site"));
                ProductionReport2025Overrides.apply(untouched, bounds[0], bounds[1]);
                equal(untouched.getExpectedKwh(), -1.0);
                equal(untouched.getDataStatus(), "ORIGINAL");
            }
        }
        var unknown = row("ARI_9999");
        ProductionReport2025Overrides.apply(unknown, START, END);
        equal(unknown.getExpectedKwh(), -1.0);
        var normalized = row(" ari-0088 ");
        ProductionReport2025Overrides.apply(normalized, START, END);
        near(normalized.getActualKwh(), 11505.49);
        var code = row("Name not a site key"); code.setSiteCode("ARI_0088");
        ProductionReport2025Overrides.apply(code, START, END);
        near(code.getActualKwh(), 11505.49);
        var conflict = row("ARI_0088"); conflict.setSiteCode("ARI_0113");
        ProductionReport2025Overrides.apply(conflict, START, END);
        equal(conflict.getExpectedKwh(), -1.0);
        var malformed = row("prefix ARI_0088 suffix");
        ProductionReport2025Overrides.apply(malformed, START, END);
        equal(malformed.getExpectedKwh(), -1.0);
        var missing = row("MED_0002"); missing.setEstimatedDaysCount(9);
        ProductionReport2025Overrides.apply(missing, START, END);
        equal(missing.getEstimatedDaysCount(), 9); // blank source retains normal value
        var invalid = row("TAT_0005"); invalid.setEstimatedDaysCount(86);
        ProductionReport2025Overrides.apply(invalid, START, END);
        equal(invalid.getEstimatedDaysCount(), 86); // invalid negative/noninteger cell excluded
        var zero = row("SFA_0138");
        ProductionReport2025Overrides.apply(zero, START, END);
        equal(zero.getActualKwh(), 0.0); equal(zero.getDifferencePercent(), 0.0);
        equal(zero.getBonusMalus(), "MALUS");
        System.out.println("PASS: " + checks + " historical report override checks");
    }

    private static PerformanceReportRowDto row(String name) {
        var row = new PerformanceReportRowDto(); row.setSiteName(name); row.setSiteCode("NE=123");
        row.setSiteStatus("HEALTHY"); row.setExpectedKwh(-1.0); row.setDataStatus("ORIGINAL");
        row.setFilterStartDate(START.toString()); row.setFilterEndDate(END.toString());
        return row;
    }

    private static List<Map<String, String>> load() throws Exception {
        try (var reader = new BufferedReader(new InputStreamReader(
                ProductionReport2025OverrideChecks.class.getResourceAsStream("/reports/production-2025-overrides.tsv"),
                StandardCharsets.UTF_8))) {
            String[] headers = reader.readLine().split("\t", -1);
            var result = new ArrayList<Map<String, String>>();
            for (String line; (line = reader.readLine()) != null;) {
                String[] values = line.split("\t", -1); var row = new HashMap<String, String>();
                for (int i = 0; i < headers.length; i++) row.put(headers[i], values[i]);
                result.add(row);
            }
            return result;
        }
    }

    private static void equal(Object actual, Object expected) {
        checks++; if (!Objects.equals(actual, expected)) throw new AssertionError(actual + " != " + expected);
    }
    private static void near(double actual, double expected) {
        checks++; if (Math.abs(actual - expected) > 0.0000001) throw new AssertionError(actual + " != " + expected);
    }
}
