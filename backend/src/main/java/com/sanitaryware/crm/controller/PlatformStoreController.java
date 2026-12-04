package com.sanitaryware.crm.controller;

import com.sanitaryware.crm.dto.CreatePlatformStoreRequest;
import com.sanitaryware.crm.dto.CreateStoreOwnerRequest;
import com.sanitaryware.crm.dto.PlatformStoreDTO;
import com.sanitaryware.crm.dto.UpdatePlatformStoreRequest;
import com.sanitaryware.crm.dto.UpdateStoreStatusRequest;
import com.sanitaryware.crm.dto.UserAdminDTO;
import com.sanitaryware.crm.service.PlatformStoreService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/platform/stores")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformStoreController {

    private final PlatformStoreService platformStoreService;

    @GetMapping
    public List<PlatformStoreDTO> listStores() {
        return platformStoreService.listStores();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PlatformStoreDTO createStore(@Valid @RequestBody CreatePlatformStoreRequest request) {
        return platformStoreService.createStore(request);
    }

    @PutMapping("/{id}")
    public PlatformStoreDTO updateStore(@PathVariable Long id,
                                        @Valid @RequestBody UpdatePlatformStoreRequest request) {
        return platformStoreService.updateStore(id, request);
    }

    @PatchMapping("/{id}/status")
    public PlatformStoreDTO updateStoreStatus(@PathVariable Long id,
                                              @Valid @RequestBody UpdateStoreStatusRequest request) {
        return platformStoreService.updateStoreStatus(id, request);
    }

    @PostMapping("/{id}/owners")
    @ResponseStatus(HttpStatus.CREATED)
    public UserAdminDTO addStoreOwner(@PathVariable Long id,
                                      @Valid @RequestBody CreateStoreOwnerRequest request) {
        return platformStoreService.addStoreOwner(id, request);
    }
}
