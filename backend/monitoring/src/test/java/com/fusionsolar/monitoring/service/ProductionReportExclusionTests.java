package com.fusionsolar.monitoring.service;

import org.junit.jupiter.api.Test;

class ProductionReportExclusionTests {
    @Test void excludedSiteNeverContributesToReportTotalsOrRows() {
        ProductionReportExclusionChecks.run();
    }
}
