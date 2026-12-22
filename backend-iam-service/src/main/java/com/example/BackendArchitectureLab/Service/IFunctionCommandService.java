package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionDeleteItem;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionUpsertItem;
import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateFunctionRequest;
import com.example.BackendArchitectureLab.Vo.FunctionVo;

import java.util.List;
import java.util.UUID;

public interface IFunctionCommandService {
    FunctionVo addFunction(CreateFunctionRequest request);

    void updateFunction(UUID id, UpdateFunctionRequest request);

    void deleteFunction(UUID id);

    void deleteFunctions(List<BatchFunctionDeleteItem> items);

    void saveFunctions(List<BatchFunctionUpsertItem> items);
}
