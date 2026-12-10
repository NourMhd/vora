package com.fusionsolar.monitoring.service;

import com.fusionsolar.monitoring.dto.PerformanceReportRowDto;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Historical values from Tableau Récap, applied only to the exact annual report. */
final class ProductionReport2025Overrides {
    private static final LocalDate START = LocalDate.of(2025, 1, 1);
    private static final LocalDate END = LocalDate.of(2025, 12, 31);
    private static final Map<String, Map<String, String>> VALUES = load();

    private ProductionReport2025Overrides() {}

    static PerformanceReportRowDto apply(PerformanceReportRowDto row, LocalDate start, LocalDate end) {
        if (!START.equals(start) || !END.equals(end)) return row;
        var byName = VALUES.get(normalize(row.getSiteName()));
        var byCode = VALUES.get(normalize(row.getSiteCode()));
        // A conflicting name/code must never silently select a different site's figures.
        if (byName != null && byCode != null && byName != byCode) return row;
        var values = byName != null ? byName : byCode;
        if (values == null) return row;

        values.forEach((field, value) -> {
            if (value.isBlank()) return; // A missing source cell is not a zero.
            switch (field) {
                case "installedPowerKw" -> row.setInstalledPowerKw(Double.valueOf(value));
                case "plantType" -> row.setPlantType(value);
                case "zone" -> row.setZone(value);
                case "swapDate" -> row.setSwapDate(value);
                case "gridConnectionDate" -> row.setGridConnectionDate(value);
                case "filterDaysCount" -> {
                    row.setFilterDaysCount(Integer.valueOf(value));
                    row.setDaysCount(Integer.valueOf(value));
                }
                case "productionDaysCount" -> row.setProductionDaysCount(Integer.valueOf(value));
                case "capturedDaysCount" -> row.setCapturedDaysCount(Integer.valueOf(value));
                case "estimatedDaysCount" -> row.setEstimatedDaysCount(Integer.valueOf(value));
                case "expectedKwh" -> row.setExpectedKwh(Double.valueOf(value));
                case "capturedKwh" -> row.setCapturedKwh(Double.valueOf(value));
                case "estimatedMissingKwh" -> row.setEstimatedMissingKwh(Double.valueOf(value));
                case "actualKwh" -> row.setActualKwh(Double.valueOf(value));
                case "differenceKwh" -> row.setDifferenceKwh(Double.valueOf(value));
                case "differencePercent" -> row.setDifferencePercent(Double.valueOf(value));
                default -> throw new IllegalStateException("Unknown historical report field: " + field);
            }
        });
        if (row.getExpectedKwh() != null && row.getActualKwh() != null) {
            row.setBonusMalus(Math.abs(row.getExpectedKwh()) < 0.000001 ? "N/A"
                    : row.getActualKwh() >= row.getExpectedKwh() ? "BONUS" : "MALUS");
            // The fixed energy values are usable even when live history/origin is missing.
            row.setDataStatus("OK");
        }
        return row;
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String normalized = value.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        return normalized.matches("[A-Z]{3}_[0-9]{4}") ? normalized : "";
    }

    private static Map<String, Map<String, String>> load() {
        String resource = "/reports/production-2025-overrides.tsv";
        try (var stream = ProductionReport2025Overrides.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalStateException("Missing " + resource);
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String[] headers = reader.readLine().split("\t", -1);
                var rows = new HashMap<String, Map<String, String>>();
                for (String line; (line = reader.readLine()) != null;) {
                    String[] cells = line.split("\t", -1);
                    if (cells.length != headers.length || normalize(cells[0]).isEmpty())
                        throw new IllegalStateException("Invalid historical report row");
                    var fields = new HashMap<String, String>();
                    for (int i = 1; i < headers.length; i++) fields.put(headers[i], cells[i]);
                    if (rows.putIfAbsent(normalize(cells[0]), Map.copyOf(fields)) != null)
                        throw new IllegalStateException("Duplicate historical report site: " + cells[0]);
                }
                return Map.copyOf(rows);
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot load historical production report", e);
        }
    }
}
