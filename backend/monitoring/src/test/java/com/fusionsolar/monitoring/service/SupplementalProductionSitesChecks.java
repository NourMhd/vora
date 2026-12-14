package com.fusionsolar.monitoring.service;

import com.fusionsolar.monitoring.dto.PerformanceReportRowDto;
import com.fusionsolar.monitoring.persistence.document.SiteDocument;
import com.fusionsolar.monitoring.persistence.enums.Brand;
import com.fusionsolar.monitoring.persistence.enums.SiteStatus;
import com.fusionsolar.monitoring.persistence.repositories.SiteRepository;
import com.fusionsolar.monitoring.persistence.repositories.SiteHistoryRepository;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

public final class SupplementalProductionSitesChecks {
    private static int checks;
    private static final ProductionEstimationService ENGINE = new ProductionEstimationService();
    private static final String[] CODES = {"SFA_0073","SFA_0071","SFA_0111","SFA_0208","SFA_0140","SFA_0122","SFA_0221","SFA_0008"};
    private static final double[] POWERS = {6.84,7.98,10.08,9.20,7.84,5.75,4.52,4.68};
    private static final String[] SWAPS = {"2025-12-30","2025-12-30","2025-11-04","2025-11-04","2025-08-20","2025-11-04","2025-12-30","2025-12-30"};

    public static void main(String[] args) throws Exception { run(); }
    static void run() throws Exception {
        checks = 0;
        var access = new CurrentSiteAccessService();
        var missing = SupplementalProductionSites.missing(List.of(),access);
        eq(missing.size(),8);
        for (int i=0;i<CODES.length;i++) {
            var site=missing.get(i);
            eq(site.siteName(),CODES[i]);near(site.installedPowerKw(),POWERS[i]);
            eq(site.swapDate().toString(),SWAPS[i]);eq(site.zone(),"Zone C");eq(site.governorate(),"SFA");
            eq(site.document().getStatus(),SiteStatus.DISCONNECTED);
            eq(site.document().getGridConnectionDate(),null);
            eq(site.valuesByDate().size(),0);
            eq(SiteAccessPolicy.isVisibleForScope(site.document(),SiteAccessScope.PROJECT),true);
            eq(SiteAccessPolicy.isVisibleForScope(site.document(),SiteAccessScope.OOREDOO),false);
            eq(SiteAccessPolicy.isVisibleForScope(site.document(),SiteAccessScope.INDEPENDENT),false);
        }
        var report=fixture(List.of(),access);
        var jan=report.getReport("CUSTOM",null,null,null,"2026-01-01","2026-01-31");
        eq(jan.size(),8);
        for (int i=0;i<CODES.length;i++) {
            var row=find(jan,CODES[i]);
            // Zone C January: 10*3.361 + 10*3.433 + 11*3.582, independently from report engine.
            double theoretical=(10*3.361+10*3.433+11*3.582)*POWERS[i];
            near(row.getExpectedKwh(),round(theoretical));
            near(row.getActualKwh(),round(theoretical*.84));
            eq(row.getCapturedKwh(),0.0);eq(row.getCapturedDaysCount(),0);eq(row.getEstimatedDaysCount(),31);
            eq(row.getProductionDaysCount(),31);eq(row.getPlantType(),"GF");eq(row.getZone(),"Zone C");
            eq(row.getDataStatus(),"OK");eq(row.getBonusMalus(),"MALUS");
            eq(row.getGridConnectionDate(),null);
        }
        var nov=report.getReport("CUSTOM",null,null,null,"2025-11-01","2025-11-30");
        var novemberSite=find(nov,"SFA_0122");
        eq(novemberSite.getProductionStartDate(),"2025-11-04");
        eq(novemberSite.getProductionDaysCount(),27);
        near(novemberSite.getActualKwh(),round((7*3.949+10*3.747+10*4.044)*5.75*.84));
        eq(find(nov,"SFA_0073").getActualKwh(),0.0);
        var dec=report.getReport("CUSTOM",null,null,null,"2025-12-01","2025-12-31");
        eq(find(dec,"SFA_0221").getProductionDaysCount(),2);
        near(find(dec,"SFA_0221").getActualKwh(),round(2*3.897*4.52*.84));
        var before=report.getReport("CUSTOM",null,null,null,"2025-01-01","2025-07-31");
        for(var row:before) {eq(row.getActualKwh(),0.0);eq(row.getProductionDaysCount(),0);}
        var annual=report.getReport("YEAR",2025,null,null);
        var custom=report.getReport("CUSTOM",null,null,null,"2025-01-01","2025-12-31");
        eq(annual,custom);
        for(var row:annual) {
            var baseline=report.getReport("CUSTOM",null,null,null,"2025-01-01","2025-12-30");
            eq(baseline.size(),8);
        }
        var sf=rowDoc("SFA_0073");sf.setSiteCode("NE=123");sf.setInstalledPowerKw(11.0);
        sf.setGridConnectionDate("2025-06-01");sf.setStatus(SiteStatus.HEALTHY);
        var db=fixture(List.of(sf),access);
        var dedup=db.getReport("CUSTOM",null,null,null,"2026-01-01","2026-01-31");
        eq(dedup.size(),8);eq(find(dedup,"SFA_0073").getSiteCode(),"NE=123");
        near(find(dedup,"SFA_0073").getInstalledPowerKw(),11);
        eq(find(dedup,"SFA_0073").getZone(),"Zone B"); // live sites keep existing metadata
        eq(sf.getInstalledPowerKw(),11.0); // no mutation of repository documents
        sf.setActive(false);
        eq(fixture(List.of(sf),access).getReport("YEAR",2026,null,null).size(),8);
        var denied=new CurrentSiteAccessService(){@Override public boolean canAccess(SiteDocument site){return false;}};
        eq(fixture(List.of(),denied).getReport("YEAR",2025,null,null).size(),0);
        eq(report.getMonthlyComparison(YearMonth.of(2026,1),YearMonth.of(2026,1)).size(),0);
        eq(SupplementalProductionSites.missing(missing,access).size(),0);
        var variant=rowDoc(" sfa-0073 ");variant.setSiteCode("NE=9");
        eq(fixture(List.of(variant),access).getReport("YEAR",2026,null,null).size(),8);
        // The fixed source's rows must still be applied to newly visible sites.
        var expected=new HashMap<String,PerformanceReportRowDto>();
        for(var code:CODES){var row=new PerformanceReportRowDto();row.setSiteName(code);row.setSiteCode(code);
            ProductionReport2025Overrides.apply(row,LocalDate.of(2025,1,1),LocalDate.of(2025,12,31));expected.put(code,row);}
        for(var row:annual){var fixed=expected.get(row.getSiteName());
            if(fixed.getActualKwh()!=null){near(row.getActualKwh(),fixed.getActualKwh());near(row.getExpectedKwh(),fixed.getExpectedKwh());}}
        System.out.println("PASS: "+checks+" supplemental production site checks");
    }

    private static SiteDocument rowDoc(String name) {
        var site=new SiteDocument();site.setSiteName(name);site.setSiteCode(name);site.setBrand(Brand.HUAWEI);
        site.setInstalledPowerKw(6.84);site.setSwapDate(LocalDate.of(2025,12,30));site.setActive(true);
        site.setStatus(SiteStatus.DISCONNECTED);return site;
    }
    private static PerformanceReportService fixture(List<SiteDocument> inventory,CurrentSiteAccessService access){
        var sites=(SiteRepository)Proxy.newProxyInstance(SiteRepository.class.getClassLoader(),new Class<?>[]{SiteRepository.class},(p,m,a)->{
            if(m.getName().equals("findAllByOrderBySiteNameAsc"))return inventory;
            throw new AssertionError("Unexpected repository write/read: "+m.getName());});
        var histories=(SiteHistoryRepository)Proxy.newProxyInstance(SiteHistoryRepository.class.getClassLoader(),new Class<?>[]{SiteHistoryRepository.class},(p,m,a)->{
            if(m.getName().equals("findAllByBrandAndSiteCodeAndGranularity") && inventory.stream().anyMatch(s->Objects.equals(s.getSiteCode(),a[1])))return List.of();
            throw new AssertionError("Unexpected history call for report-only site: "+m.getName());});
        return new PerformanceReportService(sites,histories,null,ENGINE,access,null);
    }
    private static PerformanceReportRowDto find(List<PerformanceReportRowDto> rows,String code){return rows.stream().filter(r->code.equals(r.getSiteName())).findFirst().orElseThrow();}
    private static double round(double value){return Math.round(value*100.0)/100.0;}
    private static void eq(Object a,Object b){checks++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    private static void near(double a,double b){checks++;if(Math.abs(a-b)>.000001)throw new AssertionError(a+" != "+b);}
}
