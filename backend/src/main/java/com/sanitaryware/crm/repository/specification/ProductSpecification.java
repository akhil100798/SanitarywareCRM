package com.sanitaryware.crm.repository.specification;

import com.sanitaryware.crm.dto.ProductFilterDTO;
import com.sanitaryware.crm.entity.Product;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

public class ProductSpecification {

    public static Specification<Product> withFilters(ProductFilterDTO filter) {
        return withFilters(filter, null);
    }

    public static Specification<Product> withFilters(ProductFilterDTO filter, Long storeId) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (storeId != null) {
                predicates.add(criteriaBuilder.equal(root.get("storeId"), storeId));
            }
            if (filter == null) {
                return predicates.isEmpty()
                        ? criteriaBuilder.conjunction()
                        : criteriaBuilder.and(predicates.toArray(new Predicate[0]));
            }

            // 1. Text Query (Search in Name, SKU, Description, Barcode, Size)
            if (StringUtils.hasText(filter.getQuery())) {
                String cleanQuery = filter.getQuery().trim().toLowerCase()
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
                String searchPattern = "%" + cleanQuery + "%";
                Predicate nameLike = criteriaBuilder.like(criteriaBuilder.lower(root.get("name")), searchPattern, '\\');
                Predicate skuLike = criteriaBuilder.like(criteriaBuilder.lower(root.get("sku")), searchPattern, '\\');
                Predicate descLike = criteriaBuilder.like(criteriaBuilder.lower(root.get("description")), searchPattern, '\\');
                Predicate barcodeLike = criteriaBuilder.like(criteriaBuilder.lower(criteriaBuilder.coalesce(root.get("barcode"), "")), searchPattern, '\\');
                Predicate sizeLike = criteriaBuilder.like(criteriaBuilder.lower(criteriaBuilder.coalesce(root.get("size"), "")), searchPattern, '\\');
                predicates.add(criteriaBuilder.or(nameLike, skuLike, descLike, barcodeLike, sizeLike));
            }

            // 2. Category Filter (exact category or category ID)
            if (filter.getCategoryId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("category").get("id"), filter.getCategoryId()));
            }

            // 3. Brand Filter
            if (filter.getBrandId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("brand").get("id"), filter.getBrandId()));
            }

            // 4. Price Range (sellingPrice >= minPrice and <= maxPrice)
            if (filter.getMinPrice() != null) {
                predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("sellingPrice"), filter.getMinPrice()));
            }
            if (filter.getMaxPrice() != null) {
                predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("sellingPrice"), filter.getMaxPrice()));
            }

            // 5. In Stock (true: stockQuantity > 0, false: stockQuantity <= 0)
            if (filter.getInStock() != null) {
                if (filter.getInStock()) {
                    predicates.add(criteriaBuilder.greaterThan(root.get("stockQuantity"), 0));
                } else {
                    predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("stockQuantity"), 0));
                    // BUG-165: Out of stock replenishment query only returns active catalogue products
                    if (filter.getIsActive() == null) {
                        predicates.add(criteriaBuilder.isTrue(root.get("isActive")));
                    }
                }
            }

            // 6. Low Stock (true: stockQuantity <= reorderLevel, false: stockQuantity > reorderLevel)
            if (filter.getLowStock() != null) {
                if (filter.getLowStock()) {
                    predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("stockQuantity"), root.get("reorderLevel")));
                    if (filter.getIsActive() == null) {
                        predicates.add(criteriaBuilder.isTrue(root.get("isActive")));
                    }
                } else {
                    predicates.add(criteriaBuilder.greaterThan(root.get("stockQuantity"), root.get("reorderLevel")));
                }
            }

            // 7. Is Active (Explicit true or false)
            if (filter.getIsActive() != null) {
                predicates.add(criteriaBuilder.equal(root.get("isActive"), filter.getIsActive()));
            }

            if (filter.getIsAvailable() != null) {
                predicates.add(criteriaBuilder.equal(root.get("isAvailable"), filter.getIsAvailable()));
            }

            if (filter.getIsDealt() != null) {
                predicates.add(criteriaBuilder.equal(root.get("isDealt"), filter.getIsDealt()));
            }

            // 8. Barcode (exact lookup)
            if (StringUtils.hasText(filter.getBarcode())) {
                predicates.add(criteriaBuilder.equal(root.get("barcode"), filter.getBarcode().trim()));
            }

            // 9. HSN Code (exact lookup)
            if (StringUtils.hasText(filter.getHsnCode())) {
                predicates.add(criteriaBuilder.equal(root.get("hsnCode"), filter.getHsnCode().trim()));
            }

            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
    }
}
