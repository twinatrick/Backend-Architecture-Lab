from typing import Any

from check_rules import RULE_DEAD_CODE_REPOSITORY
from repository_call_inspector import RepositoryCallInspector
from repository_call_search import SnapshotRepositorySearch
from review_snapshot import InspectionStatus, ReviewSnapshot
from source_budget import SourceReadBudget


def _make_snapshot(repo_files: dict[str, str]) -> tuple[ReviewSnapshot, Any]:
    tree_payload = {
        "truncated": False,
        "tree": [{"path": path, "type": "blob"} for path in repo_files],
    }

    def getter(url: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
        if "/git/trees/" in url and params == {"recursive": "1"}:
            return tree_payload
        raise AssertionError(f"Unexpected URL: {url}")

    snapshot = ReviewSnapshot(
        files=[{"filename": path, "status": "added"} for path in repo_files],
        head_sha="1111111111111111111111111111111111111111",
        base_sha="0000000000000000000000000000000000000000",
        repo_name="twinatrick/Backend-Architecture-Lab",
        source_budget=SourceReadBudget(),
        repository_getter=getter,
        content_fetcher=lambda _repo, path, _sha: repo_files.get(path, ""),
    )
    return snapshot, getter


def test_same_fqn_across_independent_service_modules_resolves_cleanly() -> None:
    comp_repo = (
        "backend-competency-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/OperationalIncidentOutboxRepository.java"
    )
    comp_caller = (
        "backend-competency-service/src/main/java/"
        "com/example/BackendArchitectureLab/DataAccess/Impl/"
        "OperationalIncidentOutboxDataAccessImpl.java"
    )
    ext_repo = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/OperationalIncidentOutboxRepository.java"
    )
    ext_caller = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/DataAccess/Impl/"
        "OperationalIncidentOutboxDataAccessImpl.java"
    )
    repo_code = """
    package com.example.BackendArchitectureLab.Repository;
    import java.time.Instant;
    import java.util.List;
    import java.util.UUID;
    import org.springframework.data.domain.Pageable;
    public interface OperationalIncidentOutboxRepository {
        List<UUID> findExpiredReportedIds(Instant cutoff, Pageable pageable);
    }
    """
    caller_code = """
    package com.example.BackendArchitectureLab.DataAccess.Impl;
    import com.example.BackendArchitectureLab.Repository.OperationalIncidentOutboxRepository;
    import java.time.Instant;
    import java.util.List;
    import java.util.UUID;
    import org.springframework.data.domain.PageRequest;
    public class OperationalIncidentOutboxDataAccessImpl {
        private final OperationalIncidentOutboxRepository repository;
        public List<UUID> loadExpired(Instant cutoff, int batchSize) {
            return repository.findExpiredReportedIds(cutoff, PageRequest.of(0, batchSize));
        }
    }
    """
    snapshot, getter = _make_snapshot(
        {
            comp_repo: repo_code,
            comp_caller: caller_code,
            ext_repo: repo_code,
            ext_caller: caller_code,
        }
    )
    searcher = SnapshotRepositorySearch(snapshot, getter)
    assert searcher("findExpiredReportedIds", comp_repo) == [comp_caller]
    assert searcher("findExpiredReportedIds", ext_repo) == [ext_caller]
    assert searcher.incomplete == set()


def test_same_fqn_shadowed_in_backend_common_remains_fail_closed_inconclusive() -> None:
    comp_repo = (
        "backend-competency-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/OperationalIncidentOutboxRepository.java"
    )
    common_shadow = (
        "backend-common/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/OperationalIncidentOutboxRepository.java"
    )
    repo_code = """
    package com.example.BackendArchitectureLab.Repository;
    public interface OperationalIncidentOutboxRepository {
        long countPending();
    }
    """
    snapshot, getter = _make_snapshot({comp_repo: repo_code, common_shadow: repo_code})
    searcher = SnapshotRepositorySearch(snapshot, getter)
    assert searcher("countPending", comp_repo) == []
    assert comp_repo in searcher.incomplete


def test_overloaded_methods_and_string_literal_arguments_verify_unambiguously() -> None:
    discord_repo = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/DiscordGfMessageRepository.java"
    )
    discord_caller = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/DataAccess/Impl/DiscordGfMessageDataAccessImpl.java"
    )
    incident_repo = (
        "backend-alert-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/OperationalIncidentRepository.java"
    )
    incident_caller = (
        "backend-alert-service/src/main/java/"
        "com/example/BackendArchitectureLab/DataAccess/Impl/OperationalIncidentDataAccessImpl.java"
    )
    discord_repo_code = """
    package com.example.BackendArchitectureLab.Repository;
    import java.util.List;
    import java.util.UUID;
    import org.springframework.data.domain.Page;
    import org.springframework.data.domain.Pageable;
    public interface DiscordGfMessageRepository {
        List<String> findBySessionIdOrderByCreatedTimeAsc(UUID sessionId);
        Page<String> findBySessionIdOrderByCreatedTimeAsc(UUID sessionId, Pageable pageable);
    }
    """
    discord_caller_code = """
    package com.example.BackendArchitectureLab.DataAccess.Impl;
    import com.example.BackendArchitectureLab.Repository.DiscordGfMessageRepository;
    import java.util.List;
    import java.util.UUID;
    import org.springframework.data.domain.Page;
    import org.springframework.data.domain.PageRequest;
    public class DiscordGfMessageDataAccessImpl {
        private final DiscordGfMessageRepository repository;
        public List<String> all(UUID sessionId) {
            return repository.findBySessionIdOrderByCreatedTimeAsc(sessionId);
        }
        public Page<String> paged(UUID sessionId, int safePage, int safeSize) {
            return repository.findBySessionIdOrderByCreatedTimeAsc(
                sessionId, PageRequest.of(safePage, safeSize)
            );
        }
    }
    """
    incident_repo_code = """
    package com.example.BackendArchitectureLab.Repository;
    import java.util.Optional;
    public interface OperationalIncidentRepository {
        Optional<String> findFirstByGroupKeyAndStatusOrderByRoundNumberDesc(String gk, String st);
    }
    """
    incident_caller_code = """
    package com.example.BackendArchitectureLab.DataAccess.Impl;
    import com.example.BackendArchitectureLab.Repository.OperationalIncidentRepository;
    import java.util.Optional;
    public class OperationalIncidentDataAccessImpl {
        private final OperationalIncidentRepository incidentRepository;
        public Optional<String> findOpen(String groupKey) {
            return incidentRepository.findFirstByGroupKeyAndStatusOrderByRoundNumberDesc(
                groupKey, "OPEN"
            );
        }
    }
    """
    snapshot, getter = _make_snapshot(
        {
            discord_repo: discord_repo_code,
            discord_caller: discord_caller_code,
            incident_repo: incident_repo_code,
            incident_caller: incident_caller_code,
        }
    )
    searcher = SnapshotRepositorySearch(snapshot, getter)
    assert searcher("findBySessionIdOrderByCreatedTimeAsc", discord_repo) == [discord_caller]
    assert searcher("findFirstByGroupKeyAndStatusOrderByRoundNumberDesc", incident_repo) == [
        incident_caller
    ]
    assert searcher.incomplete == set()
    finding = {"location": f"{discord_repo}:9", "rule": RULE_DEAD_CODE_REPOSITORY}
    assert RepositoryCallInspector().inspect(finding, snapshot).status == InspectionStatus.COMPLIANT


def test_unused_overload_variant_is_detected_as_violation() -> None:
    repo_path = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Repository/DiscordGfMessageRepository.java"
    )
    caller_path = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/DataAccess/Impl/DiscordGfMessageDataAccessImpl.java"
    )
    repo_code = """
    package com.example.BackendArchitectureLab.Repository;
    import java.util.List;
    import java.util.UUID;
    import org.springframework.data.domain.Page;
    import org.springframework.data.domain.Pageable;
    public interface DiscordGfMessageRepository {
        List<String> findBySessionIdOrderByCreatedTimeAsc(UUID sessionId);
        Page<String> findBySessionIdOrderByCreatedTimeAsc(UUID sessionId, Pageable pageable);
    }
    """
    caller_code = """
    package com.example.BackendArchitectureLab.DataAccess.Impl;
    import com.example.BackendArchitectureLab.Repository.DiscordGfMessageRepository;
    import java.util.List;
    import java.util.UUID;
    public class DiscordGfMessageDataAccessImpl {
        private final DiscordGfMessageRepository repository;
        public List<String> all(UUID sessionId) {
            return repository.findBySessionIdOrderByCreatedTimeAsc(sessionId);
        }
    }
    """
    snapshot, getter = _make_snapshot({repo_path: repo_code, caller_path: caller_code})
    searcher = SnapshotRepositorySearch(snapshot, getter)
    assert searcher("findBySessionIdOrderByCreatedTimeAsc", repo_path) == []
    assert searcher.incomplete == set()
    finding = {"location": f"{repo_path}:9", "rule": RULE_DEAD_CODE_REPOSITORY}
    assert RepositoryCallInspector().inspect(finding, snapshot).status == InspectionStatus.VIOLATION
