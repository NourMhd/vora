package com.fusionsolar.monitoring.service;

import com.fusionsolar.monitoring.persistence.document.SiteDocument;
import com.fusionsolar.monitoring.persistence.repositories.SiteRepository;
import com.fusionsolar.monitoring.persistence.repositories.SiteHistoryRepository;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.time.YearMonth;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.fusionsolar.monitoring.service.ProductionEstimationServiceTests.*;

class ProductionReport2025IntegrationTests {
    private PerformanceReportService fixture(boolean visible) {
        var included = doc("ARI_0088", 10, JAN, null);
        var ordinary = doc("ARI_9999", 10, JAN, null);
        SiteRepository sites = (SiteRepository) Proxy.newProxyInstance(SiteRepository.class.getClassLoader(),
                new Class<?>[]{SiteRepository.class}, (p,m,a) -> {
                    if (m.getName().equals("findAllByOrderBySiteNameAsc")) return List.of(included, ordinary);
                    throw new AssertionError(m.getName());
                });
        SiteHistoryRepository histories = (SiteHistoryRepository) Proxy.newProxyInstance(
                SiteHistoryRepository.class.getClassLoader(), new Class<?>[]{SiteHistoryRepository.class}, (p,m,a) -> {
                    if (m.getName().equals("findAllByBrandAndSiteCodeAndGranularity")) return List.of();
                    throw new AssertionError(m.getName());
                });
        var access = new CurrentSiteAccessService() {
            @Override public boolean canAccess(SiteDocument site) { return visible; }
        };
        return new PerformanceReportService(sites, histories, null, engine, access, null);
    }

    @Test void annualAndExactCustomRangeUseSameFixedRowsWithoutChangingInventory() {
        var service = fixture(true);
        var annual = service.getReport("YEAR", 2025, null, null);
        var custom = service.getReport("CUSTOM", null, null, null, "2025-01-01", "2025-12-31");
        assertEquals(annual, custom);
        assertEquals(10, annual.size()); // two repository sites + eight report-only sites
        var row = annual.get(0);
        assertEquals("ARI_0088", row.getSiteName());
        assertEquals(11505.49, row.getActualKwh(), 0.000001);
        assertEquals(15292.2, row.getExpectedKwh(), 0.000001);
        assertEquals(365, row.getFilterDaysCount());
        assertEquals(323, row.getProductionDaysCount());
        assertEquals(95, row.getCapturedDaysCount());
        assertEquals(228, row.getEstimatedDaysCount());
        assertEquals(8797.35, row.getEstimatedMissingKwh(), 0.000001);
        assertEquals(-24.76236251160722, row.getDifferencePercent(), 0.000001);
        var ordinary = annual.get(1);
        var production = site(doc("ARI_9999",10,JAN,null), java.util.Map.of());
        var baseline = engine.continuousProduction(production,JAN,JAN.withMonth(12).withDayOfMonth(31),
                java.time.LocalDate.now(java.time.ZoneId.of("Africa/Tunis")).minusDays(1),
                engine.continuousReference(production,java.time.LocalDate.now(java.time.ZoneId.of("Africa/Tunis")).minusDays(1)));
        assertEquals(baseline.displayedKwh(), ordinary.getActualKwh());
    }

    @Test void otherDatesAndMonthlyComparisonKeepNormalCalculation() {
        var service = fixture(true);
        var shorter = service.getReport("CUSTOM", null, null, null, "2025-01-02", "2025-12-31").get(0);
        assertEquals("2025-01-02", shorter.getFilterStartDate());
        assertNotEquals(11505.49, shorter.getActualKwh());
        assertEquals(10.0, shorter.getInstalledPowerKw());
        var monthly = service.getMonthlyComparison(YearMonth.of(2025,1),YearMonth.of(2025,12)).get(0);
        assertEquals(12, monthly.months().size());
        assertTrue(monthly.months().stream().allMatch(c -> c.actualKwh() != null && c.actualKwh() < 11505.49));
        assertEquals(10.0, monthly.installedPowerKw());
    }

    @Test void inaccessibleSitesAreNotAddedByHistoricalOverrides() {
        assertTrue(fixture(false).getReport("YEAR",2025,null,null).isEmpty());
    }
}
