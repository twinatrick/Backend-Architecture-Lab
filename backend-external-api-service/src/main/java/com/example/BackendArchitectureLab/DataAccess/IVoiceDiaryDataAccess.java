package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * VoiceDiary 資料存取介面。
 * 抽象 VoiceDiaryRepository 供 Service 層使用，維持分頁與有界讀取。
 */
public interface IVoiceDiaryDataAccess {

    VoiceDiary save(VoiceDiary diary);

    Page<VoiceDiary> searchByUserId(String userId, VoiceDiarySearchQuery query);

    Page<VoiceDiary> findByUserIdPaged(String userId, Pageable pageable);
}
