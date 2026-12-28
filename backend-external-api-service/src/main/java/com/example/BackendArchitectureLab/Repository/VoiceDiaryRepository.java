package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface VoiceDiaryRepository extends JpaRepository<VoiceDiary, UUID>, JpaSpecificationExecutor<VoiceDiary> {

    Page<VoiceDiary> findByUserId(String userId, Pageable pageable);
}
