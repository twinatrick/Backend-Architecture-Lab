import sys
from pathlib import Path

AI_REVIEW_DIR = Path(__file__).resolve().parents[1]
if str(AI_REVIEW_DIR) not in sys.path:
    sys.path.insert(0, str(AI_REVIEW_DIR))

from check_java import check_java_file
from check_rules import (
    BOUNDED_DICTIONARY_FINDALL_REASONS,
    NON_AGGREGATE_CONTROLLERS,
    NON_AGGREGATE_CONTROLLER_REASONS,
    RULE_MISSING_DUAL_RAIL_RETRIEVAL,
    RULE_UNBOUNDED_SERVICE_QUERY,
)


def test_growth_record_controllers_removed_from_non_aggregate_exemptions() -> None:
    removed = {
        "DiaryController",
        "UsageController",
        "VoiceDiaryController",
        "UsageLogController",
    }
    assert removed.isdisjoint(NON_AGGREGATE_CONTROLLERS)
    for controller, reason in NON_AGGREGATE_CONTROLLER_REASONS.items():
        assert controller
        assert reason.strip()
    for service_file, reason in BOUNDED_DICTIONARY_FINDALL_REASONS.items():
        assert service_file.endswith(".java")
        assert reason.strip()

    unbounded_diary_controller = """
package com.example.BackendArchitectureLab.Controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
public class DiaryController {
    @GetMapping("/diary")
    public List<String> listAll() {
        return List.of();
    }
}
"""
    findings = check_java_file(
        "backend-external-api-service/src/main/java/com/example/"
        "BackendArchitectureLab/Controller/DiaryController.java",
        unbounded_diary_controller,
    )
    rules = {item["rule"] for item in findings}
    assert RULE_MISSING_DUAL_RAIL_RETRIEVAL in rules


def test_unbounded_service_queries_detected() -> None:
    bad_service = """
package com.example.BackendArchitectureLab.Service.Impl;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SampleRecordService {
    private final SampleDataAccess sampleDataAccess;

    public int countBad() {
        return sampleDataAccess.findAll().size();
    }

    public List<Object> topTenBad() {
        return sampleDataAccess.findAll().stream().limit(10).toList();
    }

    public List<Object> allBad() {
        return sampleDataAccess.findAll();
    }
}
"""
    findings = check_java_file(
        "backend-external-api-service/src/main/java/com/example/"
        "BackendArchitectureLab/Service/Impl/SampleRecordService.java",
        bad_service,
    )
    unbounded = [item for item in findings if item["rule"] == RULE_UNBOUNDED_SERVICE_QUERY]
    assert len(unbounded) == 3


def test_bounded_pageable_and_documented_dictionary_pass() -> None:
    good_service = """
package com.example.BackendArchitectureLab.Service.Impl;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SamplePagedService {
    private final SampleDataAccess sampleDataAccess;

    public long countGood() {
        return sampleDataAccess.count();
    }

    public List<Object> pageGood() {
        return sampleDataAccess.findAll(PageRequest.of(0, 20));
    }
}
"""
    findings = check_java_file(
        "backend-external-api-service/src/main/java/com/example/"
        "BackendArchitectureLab/Service/Impl/SamplePagedService.java",
        good_service,
    )
    unbounded = [item for item in findings if item["rule"] == RULE_UNBOUNDED_SERVICE_QUERY]
    assert unbounded == []

    dictionary_service = """
package com.example.BackendArchitectureLab.Service.Impl;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RoleService {
    private final RoleDataAccess roleDataAccess;

    public List<Object> loadRoleDictionary() {
        return roleDataAccess.findAll();
    }
}
"""
    dict_findings = check_java_file(
        "backend-iam-service/src/main/java/com/example/"
        "BackendArchitectureLab/Service/Impl/RoleService.java",
        dictionary_service,
    )
    assert [
        item for item in dict_findings if item["rule"] == RULE_UNBOUNDED_SERVICE_QUERY
    ] == []


def test_allowed_stub_path_scoped_only_to_exact_competency_adapter():
    stub_code = """package com.example.BackendArchitectureLab.Service.Impl;

import org.springframework.stereotype.Service;

@Service
public class ExternalSyncServiceImpl {
    public void sync() {
        throw new UnsupportedOperationException("尚未選定外部同步契約");
    }
}
"""
    allowed_findings = check_java_file(
        "backend-competency-service/src/main/java/com/example/"
        "BackendArchitectureLab/Service/Impl/ExternalSyncServiceImpl.java",
        stub_code,
    )
    assert [
        item for item in allowed_findings if "未實作存根守門門禁" in item["rule"]
    ] == []

    spoofed_findings = check_java_file(
        "backend-job-service/src/main/java/com/example/"
        "BackendArchitectureLab/Service/Impl/ExternalSyncServiceImpl.java",
        stub_code,
    )
    assert len([
        item for item in spoofed_findings if "未實作存根守門門禁" in item["rule"]
    ]) == 1

