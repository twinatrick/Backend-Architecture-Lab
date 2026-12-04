package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.MealSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateMealRequest;
import com.example.BackendArchitectureLab.Dto.Request.MealDetailsRequest;
import com.example.BackendArchitectureLab.Dto.Request.ResolveRestaurantLocationRequest;
import com.example.BackendArchitectureLab.Service.IMealCurrentUserService;
import com.example.BackendArchitectureLab.Service.IMealLineService;
import com.example.BackendArchitectureLab.Service.IMealPhotoService;
import com.example.BackendArchitectureLab.Service.IMealReceiptService;
import com.example.BackendArchitectureLab.Service.IMealRecordService;
import com.example.BackendArchitectureLab.Service.IMealRestaurantLocationService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.MealLineBindingCodeVo;
import com.example.BackendArchitectureLab.Vo.MealLineBindingStatusVo;
import com.example.BackendArchitectureLab.Vo.MealPhotoVo;
import com.example.BackendArchitectureLab.Vo.MealReceiptVo;
import com.example.BackendArchitectureLab.Vo.MealRecordVo;
import com.example.BackendArchitectureLab.Vo.MealRestaurantLocationVo;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class MealCurrentUserService implements IMealCurrentUserService {
    private final IMealRecordService meals;
    private final IMealPhotoService photos;
    private final IMealReceiptService receipts;
    private final IMealRestaurantLocationService locations;
    private final IMealLineService lineService;
    private final SecurityUtil securityUtil;

    @Override
    public MealRecordVo create(CreateMealRequest request) {
        return meals.create(securityUtil.requireCurrentUserId(), request);
    }

    @Override
    public MealRecordVo get(UUID id) {
        return meals.get(securityUtil.requireCurrentUserId(), id);
    }

    @Override
    public MealRecordVo update(UUID id, long expectedRevision, MealDetailsRequest request) {
        return meals.update(securityUtil.requireCurrentUserId(), id, expectedRevision, request);
    }

    @Override
    public void delete(UUID id) {
        meals.delete(securityUtil.requireCurrentUserId(), id);
    }

    @Override
    public PageResult<MealRecordVo> search(MealSearchQuery query) {
        return meals.search(securityUtil.requireCurrentUserId(), query);
    }

    @Override
    public Flux<ServerSentEvent<List<MealRecordVo>>> streamMealsChunked(int chunkSize) {
        return meals.streamMealsChunked(securityUtil.requireCurrentUserId(), chunkSize);
    }

    @Override
    public MealPhotoVo uploadPhoto(UUID mealId, UUID operationId, MultipartFile file) throws IOException {
        return photos.upload(securityUtil.requireCurrentUserId(), mealId, operationId, file);
    }

    @Override
    public List<MealPhotoVo> listPhotos(UUID mealId) {
        return photos.list(securityUtil.requireCurrentUserId(), mealId);
    }

    @Override
    public ResponseEntity<StreamingResponseBody> streamPhotoContent(UUID mealId, UUID photoId) {
        UUID userId = securityUtil.requireCurrentUserId();
        MealPhotoVo info = photos.info(userId, mealId, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(info.getContentType()))
                .contentLength(info.getByteSize())
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "inline; filename=\"meal-photo\"")
                .body(output -> photos.copyTo(userId, mealId, photoId, output));
    }

    @Override
    public void deletePhoto(UUID mealId, UUID photoId) {
        photos.delete(securityUtil.requireCurrentUserId(), mealId, photoId);
    }

    @Override
    public MealRestaurantLocationVo resolveOrUpdateLocation(ResolveRestaurantLocationRequest request) {
        return locations.resolveOrUpdateLocation(securityUtil.requireCurrentUserId(), request);
    }

    @Override
    public PageResult<MealRestaurantLocationVo> listLocations(int page, int size) {
        return locations.listLocations(securityUtil.requireCurrentUserId(), page, size);
    }

    @Override
    public MealRestaurantLocationVo checkLocationStatusNow(UUID locationId) {
        return locations.checkLocationStatusNow(securityUtil.requireCurrentUserId(), locationId);
    }

    @Override
    public MealReceiptVo createReceipt(UUID operationId) {
        return receipts.createReceipt(securityUtil.requireCurrentUserId(), operationId);
    }

    @Override
    public MealPhotoVo uploadReceiptPhoto(UUID receiptId, UUID operationId, MultipartFile file) throws IOException {
        return receipts.uploadReceiptPhoto(securityUtil.requireCurrentUserId(), receiptId, operationId, file);
    }

    @Override
    public MealReceiptVo runReceiptOcr(UUID receiptId) {
        return receipts.runReceiptOcr(securityUtil.requireCurrentUserId(), receiptId);
    }

    @Override
    public MealReceiptVo getReceipt(UUID receiptId) {
        return receipts.getReceipt(securityUtil.requireCurrentUserId(), receiptId);
    }

    @Override
    public ResponseEntity<StreamingResponseBody> streamReceiptPhotoContent(UUID receiptId, UUID photoId) {
        UUID userId = securityUtil.requireCurrentUserId();
        MealPhotoVo info = receipts.receiptPhotoInfo(userId, receiptId, photoId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(info.getContentType()))
                .contentLength(info.getByteSize())
                .cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Disposition", "inline; filename=\"meal-receipt-photo\"")
                .body(output -> receipts.copyReceiptPhotoTo(userId, receiptId, photoId, output));
    }

    @Override
    public void deleteReceipt(UUID receiptId) {
        receipts.deleteReceipt(securityUtil.requireCurrentUserId(), receiptId);
    }

    @Override
    public MealLineBindingCodeVo generateBindingCode() {
        return lineService.generateBindingCode(securityUtil.requireCurrentUserId());
    }

    @Override
    public MealLineBindingStatusVo getBindingStatus() {
        return lineService.getBindingStatus(securityUtil.requireCurrentUserId());
    }

    @Override
    public void unbindByUser() {
        lineService.unbindByUser(securityUtil.requireCurrentUserId());
    }
}
