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

public final class ProductionReportExclusionChecks {
    private static int checks;
    public static void main(String[] args) { run(); }
    static void run() {
        checks=0;
        var ordinary=site("SFA_0139");
        var neighbor=site("SFA_01380");
        var baseline=fixture(List.of(ordinary,neighbor));
        List<String[]> requests=List.of(
                new String[]{"YEAR","2025",null,null,null,null},
                new String[]{"YEAR","2026",null,null,null,null},
                new String[]{"MONTH","2026","1",null,null,null},
                new String[]{"TEN_DAYS","2025","12","3",null,null},
                new String[]{"CUSTOM",null,null,null,"2025-01-01","2025-12-31"},
                new String[]{"CUSTOM",null,null,null,"2026-01-02","2026-01-20"});
        for (int identity=0;identity<3;identity++) {
            var excluded=site("SFA_0138");
            if(identity==0){excluded.setSiteName(" sfa_0138 ");excluded.setSiteCode("NE=123");}
            if(identity==1){excluded.setSiteName("Other name");excluded.setSiteCode("SFA_0138");}
            if(identity==2){excluded.setSiteName("Other name");excluded.setSiteCode("NE=123");excluded.setProviderSiteId("SFA_0138");}
            var inventory=new ArrayList<>(List.of(excluded,ordinary,neighbor));
            var service=fixture(inventory);
            for(var request:requests){
                var expected=get(baseline,request);var actual=get(service,request);
                eq(actual,expected);eq(actual.size(),10); // two ordinary + eight supplemental sites
                near(sum(actual,true),sum(expected,true));near(sum(actual,false),sum(expected,false));
                eq(actual.stream().filter(r->"MALUS".equals(r.getBonusMalus())).count(),
                        expected.stream().filter(r->"MALUS".equals(r.getBonusMalus())).count());
            }
            eq(inventory.size(),3);eq(excluded.getActive(),true);eq(excluded.getStatus(),SiteStatus.HEALTHY);
        }
        var only=fixture(List.of(site("SFA_0138")));
        eq(only.getReport("YEAR",2025,null,null).size(),8); // Excel cannot reintroduce excluded site
        // Exclusion is intentionally local to Suivi production; monthly Comparatif still contains it.
        var matrix=only.getMonthlyComparison(YearMonth.of(2026,1),YearMonth.of(2026,1));
        eq(matrix.size(),1);eq(matrix.get(0).siteName(),"SFA_0138");
        System.out.println("PASS: "+checks+" production report exclusion checks");
    }
    private static List<PerformanceReportRowDto> get(PerformanceReportService service,String[] r){
        return service.getReport(r[0],integer(r[1]),integer(r[2]),integer(r[3]),r[4],r[5]);
    }
    private static Integer integer(String value){return value==null?null:Integer.valueOf(value);}
    private static double sum(List<PerformanceReportRowDto> rows,boolean expected){return rows.stream()
            .map(r->expected?r.getExpectedKwh():r.getActualKwh()).filter(Objects::nonNull).mapToDouble(Double::doubleValue).sum();}
    private static SiteDocument site(String name){var site=new SiteDocument();site.setSiteName(name);site.setSiteCode(name);
        site.setInstalledPowerKw(4.56);site.setSwapDate(LocalDate.of(2025,1,1));site.setActive(true);
        site.setStatus(SiteStatus.HEALTHY);site.setBrand(Brand.HUAWEI);return site;}
    private static PerformanceReportService fixture(List<SiteDocument> inventory){
        var sites=(SiteRepository)Proxy.newProxyInstance(SiteRepository.class.getClassLoader(),new Class<?>[]{SiteRepository.class},(p,m,a)->{
            if(m.getName().equals("findAllByOrderBySiteNameAsc"))return inventory;
            throw new AssertionError("Unexpected repository access: "+m.getName());});
        var histories=(SiteHistoryRepository)Proxy.newProxyInstance(SiteHistoryRepository.class.getClassLoader(),new Class<?>[]{SiteHistoryRepository.class},(p,m,a)->{
            if(m.getName().equals("findAllByBrandAndSiteCodeAndGranularity"))return List.of();
            throw new AssertionError("Unexpected history access: "+m.getName());});
        return new PerformanceReportService(sites,histories,null,new ProductionEstimationService(),new CurrentSiteAccessService(),null);
    }
    private static void eq(Object a,Object b){checks++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
    private static void near(double a,double b){checks++;if(Math.abs(a-b)>.000001)throw new AssertionError(a+" != "+b);}
}
