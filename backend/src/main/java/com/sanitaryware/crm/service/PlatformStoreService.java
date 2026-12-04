package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.CreatePlatformStoreRequest;
import com.sanitaryware.crm.dto.CreateStoreOwnerRequest;
import com.sanitaryware.crm.dto.PlatformStoreDTO;
import com.sanitaryware.crm.dto.UpdatePlatformStoreRequest;
import com.sanitaryware.crm.dto.UpdateStoreStatusRequest;
import com.sanitaryware.crm.dto.UserAdminDTO;

import java.util.List;

public interface PlatformStoreService {

    List<PlatformStoreDTO> listStores();

    PlatformStoreDTO createStore(CreatePlatformStoreRequest request);

    PlatformStoreDTO updateStore(Long storeId, UpdatePlatformStoreRequest request);

    PlatformStoreDTO updateStoreStatus(Long storeId, UpdateStoreStatusRequest request);

    UserAdminDTO addStoreOwner(Long storeId, CreateStoreOwnerRequest request);
}
