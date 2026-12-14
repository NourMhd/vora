package com.fusionsolar.monitoring.service;

import com.fusionsolar.monitoring.persistence.document.SiteDocument;
import com.fusionsolar.monitoring.persistence.enums.Brand;
import com.fusionsolar.monitoring.persistence.enums.SiteStatus;
import com.fusionsolar.monitoring.service.ProductionEstimationService.DailySiteProduction;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Report-only inventory. Never persisted or passed to provider synchronizations. */
final class SupplementalProductionSites {
    private static final String ID_PREFIX = "report-only:";
    record Definition(String code, double power, LocalDate swap) {}
    static final List<Definition> DEFINITIONS = List.of(
            new Definition("SFA_0073", 6.84, LocalDate.of(2025, 12, 30)),
            new Definition("SFA_0071", 7.98, LocalDate.of(2025, 12, 30)),
            new Definition("SFA_0111", 10.08, LocalDate.of(2025, 11, 4)),
            new Definition("SFA_0208", 9.20, LocalDate.of(2025, 11, 4)),
            new Definition("SFA_0140", 7.84, LocalDate.of(2025, 8, 20)),
            new Definition("SFA_0122", 5.75, LocalDate.of(2025, 11, 4)),
            new Definition("SFA_0221", 4.52, LocalDate.of(2025, 12, 30)),
            new Definition("SFA_0008", 4.68, LocalDate.of(2025, 12, 30)));

    private SupplementalProductionSites() {}

    static List<DailySiteProduction> missing(List<DailySiteProduction> visible,
            CurrentSiteAccessService access) {
        Set<String> present = new HashSet<>();
        for (var site : visible) {
            present.add(key(site.siteName()));
            present.add(key(site.siteCode()));
        }
        var result = new ArrayList<DailySiteProduction>();
        for (var definition : DEFINITIONS) {
            if (present.contains(definition.code())) continue;
            var site = new SiteDocument();
            site.setId(ID_PREFIX + definition.code());
            site.setSiteCode(definition.code());
            site.setSiteName(definition.code());
            site.setBrand(Brand.HUAWEI);
            site.setProviderAccountGroup("itscom");
            site.setActive(true);
            // No monitoring connection is available; never advertise a healthy connection.
            site.setStatus(SiteStatus.DISCONNECTED);
            site.setInstalledPowerKw(definition.power());
            site.setSwapDate(definition.swap());
            // MES was not supplied. The existing origin rule uses the available swap date.
            if (!access.canAccess(site)) continue;
            result.add(new DailySiteProduction(site, definition.code(), definition.code(), "SFA", "Zone C",
                    definition.power(), definition.swap(), Map.of(), Set.of()));
        }
        return List.copyOf(result);
    }

    static boolean contains(SiteDocument site) {
        return site != null && (ID_PREFIX + site.getSiteCode()).equals(site.getId())
                && DEFINITIONS.stream().anyMatch(d -> d.code().equals(site.getSiteCode()));
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
    }
}
