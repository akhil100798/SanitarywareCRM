package com.sanitaryware.crm.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformStoreDTO {
    private Long id;
    private String code;
    private String name;
    private String gstNumber;
    private String contactEmail;
    private String contactPhone;
    private Boolean isActive;
    private long userCount;
    private long productCount;
    private long orderCount;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
