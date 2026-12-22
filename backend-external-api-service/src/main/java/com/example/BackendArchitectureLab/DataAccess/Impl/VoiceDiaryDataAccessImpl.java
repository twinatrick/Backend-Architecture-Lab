package com.example.BackendArchitectureLab.DataAccess.Impl;

import com.example.BackendArchitectureLab.DataAccess.IVoiceDiaryDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import com.example.BackendArchitectureLab.Repository.VoiceDiaryRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * IVoiceDiaryDataAccess 實作。
 */
@Component
@RequiredArgsConstructor
public class VoiceDiaryDataAccessImpl implements IVoiceDiaryDataAccess {

    private final VoiceDiaryRepository voiceDiaryRepository;

    @Override
    public VoiceDiary save(VoiceDiary diary) {
        return voiceDiaryRepository.save(diary);
    }

    @Override
    public Page<VoiceDiary> searchByUserId(String userId, VoiceDiarySearchQuery query) {
        int safePage = Math.max(0, query.getPage());
        int safeSize = Math.max(1, Math.min(query.getSize(), 100));
        Sort sort = Sort.by(
                "asc".equalsIgnoreCase(query.getNormalizedSortDir())
                        ? Sort.Direction.ASC
                        : Sort.Direction.DESC,
                query.getSortBy()
        );
        PageRequest pageRequest = PageRequest.of(safePage, safeSize, sort);
        Specification<VoiceDiary> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("userId"), userId));
            if (query.getLanguage() != null && !query.getLanguage().isBlank()) {
                predicates.add(cb.equal(root.get("language"), query.getLanguage().trim()));
            }
            if (query.getSource() != null && !query.getSource().isBlank()) {
                predicates.add(cb.equal(root.get("source"), query.getSource().trim()));
            }
            if (query.getKeyword() != null && !query.getKeyword().isBlank()) {
                String pattern = "%" + query.getKeyword().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(cb.lower(root.get("transcript")), pattern));
            }
            if (query.getStart() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdTime"), query.getStart()));
            }
            if (query.getEnd() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdTime"), query.getEnd()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return voiceDiaryRepository.findAll(spec, pageRequest);
    }

    @Override
    public Page<VoiceDiary> findByUserIdPaged(String userId, Pageable pageable) {
        return voiceDiaryRepository.findByUserId(userId, pageable);
    }
}
