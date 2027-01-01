package com.example.BackendArchitectureLab.Mapper;

import com.example.BackendArchitectureLab.Bo.CatalogCheckIssueSnapshot;
import com.example.BackendArchitectureLab.Entity.CatalogCheckBatch;
import com.example.BackendArchitectureLab.Entity.CatalogCheckIssue;
import com.example.BackendArchitectureLab.Vo.CatalogCheckIssueVo;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface CatalogCheckMapper {
    @Mapping(target = "createdAt", source = "createdTime")
    @Mapping(target = "issues", ignore = true)
    CatalogCheckReportVo toVo(CatalogCheckBatch batch);

    CatalogCheckIssueVo toVo(CatalogCheckIssue issue);

    CatalogCheckIssueVo toVo(CatalogCheckIssueSnapshot issue);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "status", source = "status")
    @Mapping(target = "priceType", source = "priceType")
    @Mapping(target = "ruleVersion", source = "ruleVersion")
    @Mapping(target = "warningThreshold", source = "warningThreshold")
    @Mapping(target = "totalRows", source = "totalRows")
    @Mapping(target = "validRows", source = "validRows")
    @Mapping(target = "errorCount", source = "errorCount")
    @Mapping(target = "warningCount", source = "warningCount")
    @Mapping(target = "infoCount", source = "infoCount")
    CatalogCheckBatch toBatch(CatalogCheckReportVo report);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "scope", source = "scope")
    @Mapping(target = "rowNumber", source = "rowNumber")
    @Mapping(target = "sku", source = "sku")
    @Mapping(target = "code", source = "code")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "message", source = "message")
    @Mapping(target = "baselinePrice", source = "baselinePrice")
    @Mapping(target = "candidatePrice", source = "candidatePrice")
    CatalogCheckIssue toIssue(CatalogCheckIssueVo issue);
}
