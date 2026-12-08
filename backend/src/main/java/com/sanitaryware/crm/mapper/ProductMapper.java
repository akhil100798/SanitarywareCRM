package com.sanitaryware.crm.mapper;

import com.sanitaryware.crm.dto.ProductDTO;
import com.sanitaryware.crm.entity.Brand;
import com.sanitaryware.crm.entity.Category;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.ProductImage;

import java.util.stream.Collectors;
import java.util.Collection;
import java.util.List;

public class ProductMapper {

    public static ProductDTO toDTO(Product product) {
        return toDTO(product, product != null ? product.getImages() : null);
    }

    public static ProductDTO toDTO(Product product, Collection<ProductImage> productImages) {
        if (product == null) return null;
        Collection<ProductImage> images = productImages != null ? productImages : List.of();

        return ProductDTO.builder()
                .id(product.getId())
                .sku(product.getSku())
                .barcode(product.getBarcode())
                .name(product.getName())
                .description(product.getDescription())
                .categoryId(product.getCategory() != null ? product.getCategory().getId() : null)
                .categoryName(product.getCategory() != null ? product.getCategory().getName() : null)
                .brandId(product.getBrand() != null ? product.getBrand().getId() : null)
                .brandName(product.getBrand() != null ? product.getBrand().getName() : null)
                .mrp(product.getMrp())
                .sellingPrice(product.getSellingPrice())
                .purchasePrice(product.getPurchasePrice())
                .purchaseDiscountPercentage(product.getPurchaseDiscountPercentage())
                .stockQuantity(product.getStockQuantity())
                .reorderLevel(product.getReorderLevel())
                .unit(product.getUnit())
                .hsnCode(product.getHsnCode())
                .gstRate(product.getGstRate())
                .color(product.getColor())
                .material(product.getMaterial())
                .materialCode(product.getMaterialCode())
                .itemCode(product.getItemCode())
                .binLocation(product.getBinLocation())
                .size(product.getSize())
                .specifications(product.getSpecifications())
                .isActive(product.getIsActive())
                .isAvailable(product.getIsAvailable())
                .isFeatured(product.getIsFeatured())
                .isDealt(product.getIsDealt())
                .imageUrls(images.stream().map(ProductImage::getImageUrl).collect(Collectors.toList()))
                .images(images.stream().map(img -> com.sanitaryware.crm.dto.ProductImageDTO.builder()
                                .id(img.getId())
                                .productId(product.getId())
                                .imageUrl(img.getImageUrl())
                                .isPrimary(img.getIsPrimary())
                                .displayOrder(img.getDisplayOrder())
                                .uploadedAt(img.getUploadedAt())
                                .build()).collect(Collectors.toList()))
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }

    public static Product toEntity(ProductDTO dto, Category category, Brand brand) {
        if (dto == null) return null;

        Product product = new Product();
        product.setId(dto.getId());
        product.setSku(dto.getSku());
        product.setBarcode(dto.getBarcode());
        product.setName(dto.getName());
        product.setDescription(dto.getDescription());
        product.setCategory(category);
        product.setBrand(brand);
        product.setMrp(dto.getMrp());
        product.setSellingPrice(dto.getSellingPrice());
        product.setPurchasePrice(dto.getPurchasePrice());
        product.setPurchaseDiscountPercentage(dto.getPurchaseDiscountPercentage());
        product.setStockQuantity(dto.getStockQuantity() != null ? dto.getStockQuantity() : 0);
        product.setReorderLevel(dto.getReorderLevel() != null ? dto.getReorderLevel() : 10);
        product.setUnit(dto.getUnit() != null ? dto.getUnit() : "Piece");
        product.setHsnCode(dto.getHsnCode());
        product.setGstRate(dto.getGstRate());
        product.setColor(dto.getColor());
        product.setMaterial(dto.getMaterial());
        product.setMaterialCode(dto.getMaterialCode());
        product.setItemCode(dto.getItemCode());
        product.setBinLocation(dto.getBinLocation());
        product.setSize(dto.getSize());
        product.setSpecifications(dto.getSpecifications());
        product.setIsActive(dto.getIsActive() != null ? dto.getIsActive() : true);
        product.setIsAvailable(dto.getIsAvailable() != null ? dto.getIsAvailable() : true);
        product.setIsFeatured(dto.getIsFeatured() != null ? dto.getIsFeatured() : false);
        product.setIsDealt(dto.getIsDealt() != null ? dto.getIsDealt() : true);

        return product;
    }

    public static void updateEntity(Product product, ProductDTO dto, Category category, Brand brand) {
        if (dto == null || product == null) return;

        product.setSku(dto.getSku());
        product.setBarcode(dto.getBarcode());
        product.setName(dto.getName());
        product.setDescription(dto.getDescription());
        product.setCategory(category);
        product.setBrand(brand);
        product.setMrp(dto.getMrp());
        product.setSellingPrice(dto.getSellingPrice());
        product.setPurchasePrice(dto.getPurchasePrice());
        if (dto.getPurchaseDiscountPercentage() != null) {
            product.setPurchaseDiscountPercentage(dto.getPurchaseDiscountPercentage());
        }
        product.setStockQuantity(dto.getStockQuantity());
        product.setReorderLevel(dto.getReorderLevel());
        product.setUnit(dto.getUnit());
        product.setHsnCode(dto.getHsnCode());
        product.setGstRate(dto.getGstRate());
        product.setColor(dto.getColor());
        product.setMaterial(dto.getMaterial());
        product.setMaterialCode(dto.getMaterialCode());
        product.setItemCode(dto.getItemCode());
        product.setBinLocation(dto.getBinLocation());
        product.setSize(dto.getSize());
        product.setSpecifications(dto.getSpecifications());
        if (dto.getIsActive() != null) {
            product.setIsActive(dto.getIsActive());
        }
        if (dto.getIsFeatured() != null) {
            product.setIsFeatured(dto.getIsFeatured());
        }
        if (dto.getIsAvailable() != null) {
            product.setIsAvailable(dto.getIsAvailable());
        }
        if (dto.getIsDealt() != null) {
            product.setIsDealt(dto.getIsDealt());
        }
    }
}
