package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.MealSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateMealRequest;
import com.example.BackendArchitectureLab.Dto.Request.MealDetailsRequest;
import com.example.BackendArchitectureLab.Dto.Request.ResolveRestaurantLocationRequest;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.MealLineBindingCodeVo;
import com.example.BackendArchitectureLab.Vo.MealLineBindingStatusVo;
import com.example.BackendArchitectureLab.Vo.MealPhotoVo;
import com.example.BackendArchitectureLab.Vo.MealReceiptVo;
import com.example.BackendArchitectureLab.Vo.MealRecordVo;
import com.example.BackendArchitectureLab.Vo.MealRestaurantLocationVo;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

public interface IMealCurrentUserService {
    MealRecordVo create(CreateMealRequest request);

    MealRecordVo get(UUID id);

    MealRecordVo update(UUID id, long expectedRevision, MealDetailsRequest request);

    void delete(UUID id);

    PageResult<MealRecordVo> search(MealSearchQuery query);

    Flux<ServerSentEvent<List<MealRecordVo>>> streamMealsChunked(int chunkSize);

    MealPhotoVo uploadPhoto(UUID mealId, UUID operationId, MultipartFile file) throws IOException;

    List<MealPhotoVo> listPhotos(UUID mealId);

    ResponseEntity<StreamingResponseBody> streamPhotoContent(UUID mealId, UUID photoId);

    void deletePhoto(UUID mealId, UUID photoId);

    MealRestaurantLocationVo resolveOrUpdateLocation(ResolveRestaurantLocationRequest request);

    PageResult<MealRestaurantLocationVo> listLocations(int page, int size);

    MealRestaurantLocationVo checkLocationStatusNow(UUID locationId);

    MealReceiptVo createReceipt(UUID operationId);

    MealPhotoVo uploadReceiptPhoto(UUID receiptId, UUID operationId, MultipartFile file) throws IOException;

    MealReceiptVo runReceiptOcr(UUID receiptId);

    MealReceiptVo getReceipt(UUID receiptId);

    ResponseEntity<StreamingResponseBody> streamReceiptPhotoContent(UUID receiptId, UUID photoId);

    void deleteReceipt(UUID receiptId);

    MealLineBindingCodeVo generateBindingCode();

    MealLineBindingStatusVo getBindingStatus();

    void unbindByUser();
}
