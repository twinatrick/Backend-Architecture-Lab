package com.example.BackendArchitectureLab.Dto.Query;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "Aquark 水情平均值時間區間查詢條件")
public class AquarkAverageQuery {

    @NotNull(message = "開始時間不得為空")
    @ApiField(description = "開始時間", example = "2026-10-01T00:00:00.000Z", required = true)
    private Date start;

    @NotNull(message = "結束時間不得為空")
    @ApiField(description = "結束時間", example = "2026-10-31T23:59:59.000Z", required = true)
    private Date end;
}
