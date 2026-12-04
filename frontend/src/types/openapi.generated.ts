/**
 * Auto-generated from Spring Boot OpenAPI 3 specification (openapi.json).
 * Do not edit manually — regenerate with: npm run openapi:generate
 */

export interface components {
  schemas: {
    AuditLog: {
      id?: number;
      storeId?: number;
      actorUsername?: string;
      action?: string;
      entityType?: string;
      entityId?: number;
      details?: string;
      createdAt?: string;
    };
    BackToBackItemDTO: {
      quotationItemId?: number;
      productId?: number;
      productSku?: string;
      productName?: string;
      brandName?: string;
      requestedQuantity?: number;
      currentStock?: number;
      deficitQuantity?: number;
      recommendedOrderQuantity?: number;
      unitCost?: number;
      sellingPrice?: number;
      gstRate?: number;
      hsnCode?: string;
      barcode?: string;
      primaryImageUrl?: string;
    };
    BackToBackPoPreviewDTO: {
      quotationId?: number;
      quotationNumber?: string;
      customerId?: number;
      customerName?: string;
      quotationStatus?: string;
      totalLineItems?: number;
      totalDeficitItems?: number;
      estimatedTotalProcurementCost?: number;
      supplierGroups?: Array<components['schemas']["SupplierPoGroupDTO"]>;
    };
    BoqImportResponseDTO: {
      fileName?: string;
      totalRows?: number;
      matchedCount?: number;
      fuzzyCount?: number;
      unmatchedCount?: number;
      estimatedSubtotal?: number;
      items?: Array<components['schemas']["BoqItemMatchDTO"]>;
    };
    BoqItemCandidateDTO: {
      id?: number;
      sku?: string;
      name?: string;
      brandName?: string;
      sellingPrice?: number;
      mrp?: number;
      stockQuantity?: number;
      primaryImageUrl?: string;
    };
    BoqItemMatchDTO: {
      rowIndex?: number;
      rawText?: string;
      requestedSku?: string;
      requestedDescription?: string;
      requestedQuantity?: number;
      targetPrice?: number;
      matchStatus?: string;
      matchedProductId?: number;
      matchedProductName?: string;
      matchedProductSku?: string;
      brandName?: string;
      barcode?: string;
      hsnCode?: string;
      gstRate?: number;
      unitPrice?: number;
      mrp?: number;
      stockQuantity?: number;
      primaryImageUrl?: string;
      candidateOptions?: Array<components['schemas']["BoqItemCandidateDTO"]>;
    };
    BrandDTO: {
      id?: number;
      name: string;
      description?: string;
      logoUrl?: string;
      catalogFileName?: string;
      isActive?: boolean;
      createdAt?: string;
      updatedAt?: string;
    };
    BrandMarginItem: {
      brandId?: number;
      brandName?: string;
      unitsSold?: number;
      revenue?: number;
      costOfGoodsSold?: number;
      grossMargin?: number;
      marginPercentage?: number;
    };
    BrandMarginReport: {
      totalRevenue?: number;
      totalCost?: number;
      totalGrossMargin?: number;
      overallMarginPercentage?: number;
      items?: Array<components['schemas']["BrandMarginItem"]>;
    };
    BulkUploadResponse: {
      createdCount?: number;
      updatedCount?: number;
      totalProcessed?: number;
      imagesLinkedCount?: number;
      skippedCount?: number;
      errors?: Array<string>;
    };
    CatalogImportPreviewItem: {
      sku?: string;
      name?: string;
      proposedMrp?: number;
      sellingPrice?: number;
      size?: string;
      category?: string;
      description?: string;
      action?: string;
      sourcePage?: number;
      existingName?: string;
      existingMrp?: number;
      existingBrand?: string;
      hsnCode?: string;
      material?: string;
      materialCode?: string;
      itemCode?: string;
      isAvailable?: boolean;
      hasImage?: boolean;
      imagePreviewUrl?: string;
      priceDifference?: number;
      priceDiffPercentage?: number;
      priceChangeType?: string;
    };
    CatalogImportPreviewResponse: {
      brandId?: number;
      brandName?: string;
      fileName?: string;
      fileSizeBytes?: number;
      sha256?: string;
      pageCount?: number;
      candidateCount?: number;
      createCount?: number;
      updateCount?: number;
      conflictCount?: number;
      rejectedCount?: number;
      importAllowed?: boolean;
      items?: Array<components['schemas']["CatalogImportPreviewItem"]>;
      warnings?: Array<string>;
      priceIncreasesCount?: number;
      priceDecreasesCount?: number;
      priceUnchangedCount?: number;
    };
    CatalogJobProgressDTO: {
      jobId?: string;
      jobType?: string;
      brandName?: string;
      fileName?: string;
      status?: string;
      currentPage?: number;
      totalPages?: number;
      progressPercent?: number;
      stageMessage?: string;
      productsFound?: number;
      imagesCropped?: number;
      previewResult?: components['schemas']["CatalogImportPreviewResponse"];
      importResult?: components['schemas']["BulkUploadResponse"];
      errorMessage?: string;
    };
    CatalogVersionDTO: {
      id?: number;
      brandId?: number;
      brandName?: string;
      versionTag?: string;
      fileName?: string;
      sha256?: string;
      totalProducts?: number;
      createdCount?: number;
      updatedCount?: number;
      status?: string;
      createdAt?: string;
      createdBy?: string;
    };
    CategoryDTO: {
      id?: number;
      name: string;
      description?: string;
      parentId?: number;
      parentName?: string;
      isActive?: boolean;
      createdAt?: string;
      updatedAt?: string;
    };
    CreateManagedUserRequest: {
      username: string;
      email: string;
      password: string;
      fullName: string;
      phoneNumber?: string;
      role: "SUPER_ADMIN" | "ADMIN" | "MANAGER" | "SALES" | "WAREHOUSE";
    };
    CreatePlatformStoreRequest: {
      code: string;
      name: string;
      gstNumber?: string;
      contactEmail?: string;
      contactPhone?: string;
      currencySymbol?: string;
      ownerUsername: string;
      ownerEmail: string;
      ownerPassword: string;
      ownerFullName: string;
      ownerPhoneNumber?: string;
    };
    CreateStoreOwnerRequest: {
      username: string;
      email: string;
      password: string;
      fullName: string;
      phoneNumber?: string;
    };
    CustomerAgingItem: {
      customerId?: number;
      customerName?: string;
      phoneNumber?: string;
      customerType?: string;
      totalOutstanding?: number;
      bucket0To30?: number;
      bucket31To60?: number;
      bucket61To90?: number;
      bucket90Plus?: number;
      oldestUnpaidInvoiceDate?: string;
    };
    CustomerBalanceSummary: {
      customerId?: number;
      customerName?: string;
      phoneNumber?: string;
      company?: string;
      totalOrders?: number;
      totalBilled?: number;
      totalPaid?: number;
      outstandingBalance?: number;
    };
    CustomerDTO: {
      id?: number;
      name: string;
      email?: string;
      phoneNumber: string;
      alternatePhone?: string;
      company?: string;
      gstNumber?: string;
      customerType?: "RETAIL" | "WHOLESALE" | "CONTRACTOR" | "BUILDER";
      billingAddress?: string;
      shippingAddress?: string;
      city?: string;
      state?: string;
      pincode?: string;
      isActive?: boolean;
      notes?: string;
      createdAt?: string;
      updatedAt?: string;
    };
    CustomerOutstandingReport: {
      totalOutstanding?: number;
      totalCustomersWithBalance?: number;
      customers?: Array<components['schemas']["CustomerBalanceSummary"]>;
    };
    DashboardDTO: {
      totalRevenue?: number;
      totalOrders?: number;
      pendingOrders?: number;
      totalCustomers?: number;
      lowStockProducts?: number;
      distributorPaymentsTotal?: number;
      totalPayables?: number;
      totalReceivables?: number;
      recentOrders?: Array<components['schemas']["OrderDTO"]>;
      topProducts?: Array<components['schemas']["ProductSalesDTO"]>;
      orderStatusBreakdown?: Record<string, number>;
      monthlyRevenue?: Record<string, number>;
    };
    DeadStockItem: {
      productId?: number;
      productName?: string;
      sku?: string;
      brandName?: string;
      categoryName?: string;
      currentStock?: number;
      unitPrice?: number;
      stockValue?: number;
      lastSaleDate?: string;
      daysDormant?: number;
    };
    DeadStockItemDTO: {
      productId?: number;
      productName?: string;
      sku?: string;
      brandName?: string;
      categoryName?: string;
      color?: string;
      material?: string;
      currentStock?: number;
      purchasePrice?: number;
      sellingPrice?: number;
      lockedCapital?: number;
      monthlyCarryingCost?: number;
      daysIdle?: number;
      stagnationTier?: string;
      lastSoldDate?: string;
      recommendedAction?: string;
      suggestedDiscountPercent?: number;
      suggestedBundlePartner?: string;
    };
    DeadStockReport: {
      totalDormantProducts?: number;
      totalDormantStock?: number;
      totalDormantValue?: number;
      items?: Array<components['schemas']["DeadStockItem"]>;
    };
    DeadStockSummaryDTO: {
      totalDeadStockSkus?: number;
      totalSlowMovingSkus?: number;
      totalAtRiskSkus?: number;
      totalCapitalLocked?: number;
      totalMonthlyCarryingCost?: number;
      items?: Array<components['schemas']["DeadStockItemDTO"]>;
    };
    DiscountResolutionDTO: {
      discountPercent?: number;
      maxDiscountPercent?: number;
      matchedScope?: string;
      ruleId?: number;
    };
    DistributorBalanceSummary: {
      distributorId?: number;
      distributorName?: string;
      contactPerson?: string;
      phoneNumber?: string;
      totalPurchaseOrders?: number;
      totalPurchased?: number;
      totalPaid?: number;
      outstandingBalance?: number;
    };
    DistributorDTO: {
      id?: number;
      name: string;
      contactPerson?: string;
      email?: string;
      phoneNumber?: string;
      alternatePhone?: string;
      gstNumber?: string;
      address?: string;
      city?: string;
      state?: string;
      pincode?: string;
      bankName?: string;
      bankAccountNumber?: string;
      bankIfsc?: string;
      outstandingBalance?: number;
      isActive?: boolean;
      notes?: string;
    };
    DistributorOutstandingReport: {
      totalOutstanding?: number;
      totalDistributorsWithBalance?: number;
      distributors?: Array<components['schemas']["DistributorBalanceSummary"]>;
    };
    DistributorPaymentDTO: {
      id?: number;
      purchaseOrderId?: number;
      poNumber?: string;
      distributorId?: number;
      distributorName?: string;
      paymentNumber?: string;
      paymentDate?: string;
      amount: number;
      paymentMethod?: string;
      referenceNumber?: string;
      notes?: string;
      paidById?: number;
      paidByName?: string;
    };
    ForgotPasswordRequest: {
      email: string;
    };
    GenerateBackToBackPoRequestDTO: {
      groups: Array<components['schemas']["PoGroupRequestDTO"]>;
    };
    GstHsnBreakdown: {
      hsnCode?: string;
      description?: string;
      taxRate?: number;
      taxableAmount?: number;
      cgstAmount?: number;
      sgstAmount?: number;
      igstAmount?: number;
      totalTax?: number;
    };
    GstInvoiceItem: {
      invoiceNumber?: string;
      invoiceDate?: string;
      customerName?: string;
      gstin?: string;
      taxableAmount?: number;
      cgstAmount?: number;
      sgstAmount?: number;
      igstAmount?: number;
      totalTax?: number;
      invoiceTotal?: number;
    };
    GstTaxSummaryReport: {
      totalTaxableAmount?: number;
      totalCgst?: number;
      totalSgst?: number;
      totalIgst?: number;
      totalTax?: number;
      totalInvoiceAmount?: number;
      totalInvoices?: number;
      hsnBreakdowns?: Array<components['schemas']["GstHsnBreakdown"]>;
      invoices?: Array<components['schemas']["GstInvoiceItem"]>;
    };
    InventoryHealthSummaryDTO: {
      totalProducts?: number;
      healthyStockCount?: number;
      lowStockCount?: number;
      outOfStockCount?: number;
      totalReorderEstimatedCost?: number;
      lowStockAlerts?: Array<components['schemas']["LowStockAlertDTO"]>;
      reorderSuggestions?: Array<components['schemas']["ReorderSuggestionDTO"]>;
      deadStockSummary?: components['schemas']["DeadStockSummaryDTO"];
    };
    InventoryItemSummary: {
      productId?: number;
      productName?: string;
      sku?: string;
      barcode?: string;
      hsnCode?: string;
      brandName?: string;
      categoryName?: string;
      stockQuantity?: number;
      purchasePrice?: number;
      sellingPrice?: number;
      totalValue?: number;
      lowStock?: boolean;
    };
    InventorySummaryReport: {
      totalProducts?: number;
      activeProducts?: number;
      totalStockQuantity?: number;
      totalInventoryValue?: number;
      lowStockCount?: number;
      outOfStockCount?: number;
      items?: Array<components['schemas']["InventoryItemSummary"]>;
    };
    LoginRequest: {
      username: string;
      password: string;
      totpCode?: string;
    };
    LowStockAlertDTO: {
      productId?: number;
      productName?: string;
      sku?: string;
      brandName?: string;
      categoryName?: string;
      stockQuantity?: number;
      reorderLevel?: number;
      deficit?: number;
      urgency?: string;
    };
    MessageResponse: {
      message?: string;
    };
    NotificationDispatchLog: {
      id?: number;
      storeId?: number;
      channel?: string;
      recipient?: string;
      subject?: string;
      messageContent?: string;
      notificationType?: string;
      deliveryStatus?: string;
      errorDetail?: string;
      retryCount?: number;
      referenceId?: number;
      referenceNumber?: string;
      externalMessageId?: string;
      sentAt?: string;
      createdAt?: string;
    };
    OrderDTO: {
      id?: number;
      orderNumber?: string;
      customerId?: number;
      customerName?: string;
      quotationId?: number;
      quotationNumber?: string;
      createdById?: number;
      createdByName?: string;
      orderDate?: string;
      deliveryDate?: string;
      status?: string;
      paymentStatus?: string;
      subtotal?: number;
      taxPercentage?: number;
      taxAmount?: number;
      discount?: number;
      shippingCharge?: number;
      total?: number;
      paidAmount?: number;
      balanceAmount?: number;
      shippingAddress?: string;
      notes?: string;
      billPadImageUrl?: string;
      items: Array<components['schemas']["OrderItemDTO"]>;
    };
    OrderItemDTO: {
      id?: number;
      productId?: number;
      productName?: string;
      productSku?: string;
      quantity: number;
      unitPrice: number;
      discountPercentage?: number;
      lineTotal?: number;
      barcode?: string;
      hsnCode?: string;
      gstRate?: number;
      binLocation?: string;
      notes?: string;
    };
    PageAuditLog: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["AuditLog"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageCustomerDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["CustomerDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageDistributorDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["DistributorDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageDistributorPaymentDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["DistributorPaymentDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageNotificationDispatchLog: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["NotificationDispatchLog"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageOrderDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["OrderDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageProductDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["ProductDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PagePurchaseOrderDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["PurchaseOrderDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageQuotationDTO: {
      totalPages?: number;
      totalElements?: number;
      size?: number;
      content?: Array<components['schemas']["QuotationDTO"]>;
      number?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      numberOfElements?: number;
      pageable?: components['schemas']["PageableObject"];
      first?: boolean;
      last?: boolean;
      empty?: boolean;
    };
    PageableObject: {
      offset?: number;
      sort?: Array<components['schemas']["SortObject"]>;
      paged?: boolean;
      unpaged?: boolean;
      pageNumber?: number;
      pageSize?: number;
    };
    PaymentAgingReport: {
      totalOutstanding?: number;
      totalCustomers?: number;
      bucket0To30?: number;
      bucket31To60?: number;
      bucket61To90?: number;
      bucket90Plus?: number;
      items?: Array<components['schemas']["CustomerAgingItem"]>;
    };
    PaymentDTO: {
      id?: number;
      orderId: number;
      orderNumber?: string;
      customerName?: string;
      paymentNumber?: string;
      paymentDate?: string;
      amount: number;
      paymentMethod: "CASH" | "CHEQUE" | "BANK_TRANSFER" | "UPI" | "CREDIT_CARD" | "DEBIT_CARD";
      referenceNumber?: string;
      notes?: string;
      receivedById?: number;
      receivedByName?: string;
      createdAt?: string;
    };
    PaymentSummaryReport: {
      totalReceived?: number;
      totalTransactions?: number;
      paymentMethodBreakdown?: Record<string, number>;
      recentTransactions?: Array<components['schemas']["PaymentTransactionSummary"]>;
    };
    PaymentTransactionSummary: {
      paymentId?: number;
      paymentNumber?: string;
      paymentDate?: string;
      orderNumber?: string;
      customerName?: string;
      amount?: number;
      paymentMethod?: string;
      referenceNumber?: string;
    };
    PendingReminderDTO: {
      reminderType?: string;
      referenceId?: number;
      referenceNumber?: string;
      customerName?: string;
      customerPhone?: string;
      amount?: number;
      dueDate?: string;
      daysRemaining?: number;
      previewMessage?: string;
      portalUrl?: string;
      alreadySentToday?: boolean;
      lastSentAt?: string;
    };
    PlatformStoreDTO: {
      id?: number;
      code?: string;
      name?: string;
      gstNumber?: string;
      contactEmail?: string;
      contactPhone?: string;
      isActive?: boolean;
      userCount?: number;
      productCount?: number;
      orderCount?: number;
      createdAt?: string;
      updatedAt?: string;
    };
    PoGroupRequestDTO: {
      distributorId: number;
      orderDate?: string;
      expectedDeliveryDate?: string;
      notes?: string;
      status?: string;
      items: Array<components['schemas']["PurchaseOrderItemDTO"]>;
    };
    ProductDTO: {
      id?: number;
      sku: string;
      barcode?: string;
      name: string;
      description?: string;
      categoryId: number;
      categoryName?: string;
      brandId: number;
      brandName?: string;
      mrp: number;
      sellingPrice: number;
      purchasePrice?: number;
      stockQuantity: number;
      reorderLevel?: number;
      unit?: string;
      hsnCode?: string;
      gstRate?: number;
      color?: string;
      material?: string;
      materialCode?: string;
      itemCode?: string;
      binLocation?: string;
      size?: string;
      specifications?: string;
      isActive?: boolean;
      isAvailable?: boolean;
      isFeatured?: boolean;
      imageUrls?: Array<string>;
      images?: Array<components['schemas']["ProductImageDTO"]>;
      createdAt?: string;
      updatedAt?: string;
    };
    ProductImageDTO: {
      id?: number;
      productId?: number;
      imageUrl?: string;
      isPrimary?: boolean;
      displayOrder?: number;
      uploadedAt?: string;
    };
    ProductSalesDTO: {
      productId?: number;
      productName?: string;
      quantitySold?: number;
      totalRevenue?: number;
    };
    PurchaseOrderDTO: {
      id?: number;
      poNumber?: string;
      distributorId?: number;
      distributorName?: string;
      orderDate?: string;
      expectedDeliveryDate?: string;
      receivedDate?: string;
      status?: string;
      subtotal?: number;
      taxPercentage?: number;
      taxAmount?: number;
      total?: number;
      paidAmount?: number;
      balanceAmount?: number;
      invoicePdfPath?: string;
      notes?: string;
      items: Array<components['schemas']["PurchaseOrderItemDTO"]>;
    };
    PurchaseOrderItemDTO: {
      id?: number;
      productId?: number;
      productName?: string;
      productSku?: string;
      barcode?: string;
      hsnCode?: string;
      gstRate?: number;
      quantity: number;
      receivedQuantity?: number;
      unitCost?: number;
      lineTotal?: number;
      notes?: string;
    };
    PurchaseOrderSummary: {
      poId?: number;
      poNumber?: string;
      orderDate?: string;
      distributorName?: string;
      subtotal?: number;
      taxAmount?: number;
      total?: number;
      paidAmount?: number;
      balanceAmount?: number;
      status?: string;
    };
    PurchaseSummaryReport: {
      totalPurchases?: number;
      totalOrders?: number;
      totalPaid?: number;
      totalPayables?: number;
      receivedOrdersCount?: number;
      purchaseOrders?: Array<components['schemas']["PurchaseOrderSummary"]>;
    };
    QuotationDTO: {
      id?: number;
      quotationNumber?: string;
      shareToken?: string;
      customerId: number;
      customerName?: string;
      createdById?: number;
      createdByName?: string;
      quotationDate?: string;
      validUntil: string;
      status?: string;
      subtotal?: number;
      taxPercentage?: number;
      taxAmount?: number;
      discount?: number;
      total?: number;
      notes?: string;
      termsAndConditions?: string;
      items: Array<components['schemas']["QuotationItemDTO"]>;
    };
    QuotationItemDTO: {
      id?: number;
      productId: number;
      productName?: string;
      productSku?: string;
      quantity: number;
      unitPrice: number;
      discountPercentage?: number;
      lineTotal?: number;
      barcode?: string;
      hsnCode?: string;
      gstRate?: number;
      notes?: string;
    };
    RefreshTokenRequest: {
      refreshToken?: string;
    };
    RegisterRequest: {
      username: string;
      email: string;
      password: string;
      fullName: string;
      phoneNumber?: string;
    };
    ReminderBatchExecutionResultDTO: {
      reminderType?: string;
      totalEligible?: number;
      sentCount?: number;
      simulatedCount?: number;
      failedCount?: number;
      skippedAlreadySentCount?: number;
      dispatches?: Array<components['schemas']["ReminderDispatchDetailDTO"]>;
    };
    ReminderDispatchDetailDTO: {
      referenceId?: number;
      referenceNumber?: string;
      recipientPhone?: string;
      recipientName?: string;
      status?: string;
      detail?: string;
    };
    ReminderLogItemDTO: {
      id?: number;
      reminderType?: string;
      referenceId?: number;
      referenceNumber?: string;
      recipientPhone?: string;
      recipientName?: string;
      messageContent?: string;
      deliveryStatus?: string;
      errorDetail?: string;
      sentAt?: string;
    };
    ReminderPreviewResponseDTO: {
      totalPendingReminders?: number;
      quotationExpiryCount?: number;
      paymentBalanceDueCount?: number;
      quotationReminders?: Array<components['schemas']["PendingReminderDTO"]>;
      paymentReminders?: Array<components['schemas']["PendingReminderDTO"]>;
    };
    ReorderSuggestionDTO: {
      productId?: number;
      productName?: string;
      sku?: string;
      brandName?: string;
      categoryName?: string;
      currentStock?: number;
      reorderLevel?: number;
      dailySalesVelocity?: number;
      daysOfStockRemaining?: number;
      suggestedReorderQuantity?: number;
      unitPurchasePrice?: number;
      estimatedTotalCost?: number;
      preferredDistributorId?: number;
      preferredDistributorName?: string;
      reorderReason?: string;
      leadTimeDays?: number;
      safetyBufferDays?: number;
      reorderPoint?: number;
      daysUntilReorderDeadline?: number;
      leadTimeUrgency?: string;
    };
    ResetPasswordRequest: {
      token: string;
      newPassword: string;
    };
    SalesOrderSummary: {
      orderId?: number;
      orderNumber?: string;
      orderDate?: string;
      customerName?: string;
      subtotal?: number;
      taxAmount?: number;
      discount?: number;
      total?: number;
      status?: string;
      paymentStatus?: string;
    };
    SalesSummaryReport: {
      totalSales?: number;
      totalOrders?: number;
      totalTaxCollected?: number;
      totalDiscountGiven?: number;
      averageOrderValue?: number;
      orders?: Array<components['schemas']["SalesOrderSummary"]>;
    };
    SortObject: {
      direction?: string;
      nullHandling?: string;
      ascending?: boolean;
      property?: string;
      ignoreCase?: boolean;
    };
    SseEmitter: {
      timeout?: number;
    };
    StoreDiscountRuleDTO: {
      id?: number;
      storeId?: number;
      brandId?: number;
      categoryId?: number;
      customerType?: string;
      discountPercent: number;
      maxDiscountPercent: number;
      effectiveFrom?: string;
      effectiveTo?: string;
      isActive?: boolean;
      notes?: string;
    };
    SupplierPoGroupDTO: {
      brandId?: number;
      brandName?: string;
      suggestedDistributorId?: number;
      suggestedDistributorName?: string;
      items?: Array<components['schemas']["BackToBackItemDTO"]>;
      estimatedGroupSubtotal?: number;
    };
    SystemSettingsDTO: {
      id?: number;
      companyName?: string;
      address?: string;
      city?: string;
      state?: string;
      pincode?: string;
      phone?: string;
      email?: string;
      website?: string;
      gstNumber?: string;
      currencySymbol?: string;
      logoUrl?: string;
    };
    TotpCodeRequest: {
      code: string;
      challengeToken?: string;
    };
    TotpSetupResponse: {
      secret?: string;
      otpauthUri?: string;
      issuer?: string;
    };
    UpdatePlatformStoreRequest: {
      name: string;
      gstNumber?: string;
      contactEmail?: string;
      contactPhone?: string;
    };
    UpdateProfileRequest: {
      fullName?: string;
      phoneNumber?: string;
      email?: string;
      currentPassword?: string;
      newPassword?: string;
    };
    UpdateStoreStatusRequest: {
      active: boolean;
    };
    UpdateUserAccessRequest: {
      role: "SUPER_ADMIN" | "ADMIN" | "MANAGER" | "SALES" | "WAREHOUSE";
      active: boolean;
    };
    UserAdminDTO: {
      id?: number;
      username?: string;
      email?: string;
      fullName?: string;
      phoneNumber?: string;
      role?: string;
      active?: boolean;
      createdAt?: string;
      lastLogin?: string;
    };
    WhatsAppMessageRequest: {
      phoneNumber?: string;
      customMessage?: string;
    };
    WhatsAppMessageResponse: {
      status?: string;
      messageId?: string;
      recipient?: string;
      message?: string;
      timestamp?: string;
      detail?: string;
    };
  };
}

export interface paths {
    "/api/audit-logs": {
      get: {
        response: components['schemas']["PageAuditLog"];
      };
    };
    "/api/auth/2fa/disable": {
      post: {
        requestBody: components['schemas']["TotpCodeRequest"];
        response: components['schemas']["MessageResponse"];
      };
    };
    "/api/auth/2fa/enable": {
      post: {
        requestBody: components['schemas']["TotpCodeRequest"];
        response: components['schemas']["MessageResponse"];
      };
    };
    "/api/auth/2fa/setup": {
      post: {
        response: components['schemas']["TotpSetupResponse"];
      };
    };
    "/api/auth/2fa/verify": {
      post: {
        requestBody: components['schemas']["TotpCodeRequest"];
        response: Record<string, unknown>;
      };
    };
    "/api/auth/forgot-password": {
      post: {
        requestBody: components['schemas']["ForgotPasswordRequest"];
        response: components['schemas']["MessageResponse"];
      };
    };
    "/api/auth/login": {
      post: {
        requestBody: components['schemas']["LoginRequest"];
        response: Record<string, unknown>;
      };
    };
    "/api/auth/logout": {
      post: {
        requestBody: components['schemas']["RefreshTokenRequest"];
        response: void;
      };
    };
    "/api/auth/me": {
      get: {
        response: Record<string, unknown>;
      };
    };
    "/api/auth/profile": {
      put: {
        requestBody: components['schemas']["UpdateProfileRequest"];
        response: Record<string, unknown>;
      };
    };
    "/api/auth/refresh": {
      post: {
        requestBody: components['schemas']["RefreshTokenRequest"];
        response: Record<string, unknown>;
      };
    };
    "/api/auth/register": {
      post: {
        requestBody: components['schemas']["RegisterRequest"];
        response: Record<string, unknown>;
      };
    };
    "/api/auth/reset-password": {
      post: {
        requestBody: components['schemas']["ResetPasswordRequest"];
        response: components['schemas']["MessageResponse"];
      };
    };
    "/api/automation/reminders/history": {
      get: {
        response: Array<components['schemas']["ReminderLogItemDTO"]>;
      };
    };
    "/api/automation/reminders/payments/trigger": {
      post: {
        response: components['schemas']["ReminderBatchExecutionResultDTO"];
      };
    };
    "/api/automation/reminders/preview": {
      get: {
        response: components['schemas']["ReminderPreviewResponseDTO"];
      };
    };
    "/api/automation/reminders/quotations/trigger": {
      post: {
        response: components['schemas']["ReminderBatchExecutionResultDTO"];
      };
    };
    "/api/automation/reminders/trigger-all": {
      post: {
        response: components['schemas']["ReminderBatchExecutionResultDTO"];
      };
    };
    "/api/brands": {
      get: {
        response: Array<components['schemas']["BrandDTO"]>;
      };
      post: {
        requestBody: components['schemas']["BrandDTO"];
        response: components['schemas']["BrandDTO"];
      };
    };
    "/api/brands/active": {
      get: {
        response: Array<components['schemas']["BrandDTO"]>;
      };
    };
    "/api/brands/{brandId}/catalog-versions": {
      get: {
        response: Array<components['schemas']["CatalogVersionDTO"]>;
      };
    };
    "/api/brands/{id}": {
      get: {
        response: components['schemas']["BrandDTO"];
      };
      put: {
        requestBody: components['schemas']["BrandDTO"];
        response: components['schemas']["BrandDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/brands/{id}/catalog": {
      get: {
        response: Blob | string;
      };
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["BrandDTO"];
      };
    };
    "/api/catalog-versions/{id}/circular": {
      get: {
        response: Array<string>;
      };
    };
    "/api/catalog-versions/{id}/rollback": {
      post: {
        response: components['schemas']["CatalogVersionDTO"];
      };
    };
    "/api/categories": {
      get: {
        response: Array<components['schemas']["CategoryDTO"]>;
      };
      post: {
        requestBody: components['schemas']["CategoryDTO"];
        response: components['schemas']["CategoryDTO"];
      };
    };
    "/api/categories/active": {
      get: {
        response: Array<components['schemas']["CategoryDTO"]>;
      };
    };
    "/api/categories/roots": {
      get: {
        response: Array<components['schemas']["CategoryDTO"]>;
      };
    };
    "/api/categories/{id}": {
      get: {
        response: components['schemas']["CategoryDTO"];
      };
      put: {
        requestBody: components['schemas']["CategoryDTO"];
        response: components['schemas']["CategoryDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/categories/{parentId}/subs": {
      get: {
        response: Array<components['schemas']["CategoryDTO"]>;
      };
    };
    "/api/customers": {
      get: {
        response: components['schemas']["PageCustomerDTO"];
      };
      post: {
        requestBody: components['schemas']["CustomerDTO"];
        response: components['schemas']["CustomerDTO"];
      };
    };
    "/api/customers/active": {
      get: {
        response: Array<components['schemas']["CustomerDTO"]>;
      };
    };
    "/api/customers/search": {
      get: {
        response: components['schemas']["PageCustomerDTO"];
      };
    };
    "/api/customers/type/{type}": {
      get: {
        response: components['schemas']["PageCustomerDTO"];
      };
    };
    "/api/customers/{id}": {
      get: {
        response: components['schemas']["CustomerDTO"];
      };
      put: {
        requestBody: components['schemas']["CustomerDTO"];
        response: components['schemas']["CustomerDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/dashboard/stats": {
      get: {
        response: components['schemas']["DashboardDTO"];
      };
    };
    "/api/discount-rules": {
      get: {
        response: Array<components['schemas']["StoreDiscountRuleDTO"]>;
      };
      post: {
        requestBody: components['schemas']["StoreDiscountRuleDTO"];
        response: components['schemas']["StoreDiscountRuleDTO"];
      };
    };
    "/api/discount-rules/resolve": {
      get: {
        response: components['schemas']["DiscountResolutionDTO"];
      };
    };
    "/api/discount-rules/{id}": {
      put: {
        requestBody: components['schemas']["StoreDiscountRuleDTO"];
        response: components['schemas']["StoreDiscountRuleDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/distributor-payments": {
      get: {
        response: components['schemas']["PageDistributorPaymentDTO"];
      };
      post: {
        requestBody: components['schemas']["DistributorPaymentDTO"];
        response: components['schemas']["DistributorPaymentDTO"];
      };
    };
    "/api/distributor-payments/purchase-order/{poId}": {
      get: {
        response: Array<components['schemas']["DistributorPaymentDTO"]>;
      };
    };
    "/api/distributor-payments/{id}": {
      get: {
        response: components['schemas']["DistributorPaymentDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/distributors": {
      get: {
        response: components['schemas']["PageDistributorDTO"];
      };
      post: {
        requestBody: components['schemas']["DistributorDTO"];
        response: components['schemas']["DistributorDTO"];
      };
    };
    "/api/distributors/active": {
      get: {
        response: Array<components['schemas']["DistributorDTO"]>;
      };
    };
    "/api/distributors/{id}": {
      get: {
        response: components['schemas']["DistributorDTO"];
      };
      put: {
        requestBody: components['schemas']["DistributorDTO"];
        response: components['schemas']["DistributorDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/distributors/{id}/toggle-status": {
      patch: {
        response: components['schemas']["DistributorDTO"];
      };
    };
    "/api/files/download/stores/{storeId}/{type}/{fileName}": {
      get: {
        response: Blob | string;
      };
    };
    "/api/files/download/stores/{storeId}/{type}/{subType}/{fileName}": {
      get: {
        response: Blob | string;
      };
    };
    "/api/files/download/{type}/{fileName}": {
      get: {
        response: Blob | string;
      };
    };
    "/api/files/download/{type}/{subType}/{fileName}": {
      get: {
        response: Blob | string;
      };
    };
    "/api/files/upload": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: Record<string, string>;
      };
    };
    "/api/health": {
      get: {
        response: Record<string, Record<string, unknown>>;
      };
    };
    "/api/inventory-analytics/alerts": {
      get: {
        response: Array<components['schemas']["LowStockAlertDTO"]>;
      };
    };
    "/api/inventory-analytics/dead-stock": {
      get: {
        response: components['schemas']["DeadStockSummaryDTO"];
      };
    };
    "/api/inventory-analytics/reorder-suggestions": {
      get: {
        response: Array<components['schemas']["ReorderSuggestionDTO"]>;
      };
    };
    "/api/inventory-analytics/summary": {
      get: {
        response: components['schemas']["InventoryHealthSummaryDTO"];
      };
    };
    "/api/notifications/logs": {
      get: {
        response: components['schemas']["PageNotificationDispatchLog"];
      };
    };
    "/api/notifications/retry/{id}": {
      post: {
        response: components['schemas']["NotificationDispatchLog"];
      };
    };
    "/api/notifications/trigger/low-stock": {
      post: {
        response: Record<string, Record<string, unknown>>;
      };
    };
    "/api/notifications/trigger/payment-due": {
      post: {
        response: Record<string, Record<string, unknown>>;
      };
    };
    "/api/orders": {
      get: {
        response: components['schemas']["PageOrderDTO"];
      };
      post: {
        requestBody: components['schemas']["OrderDTO"];
        response: components['schemas']["OrderDTO"];
      };
    };
    "/api/orders/customer/{customerId}": {
      get: {
        response: Array<components['schemas']["OrderDTO"]>;
      };
    };
    "/api/orders/from-quotation/{quotationId}": {
      post: {
        response: components['schemas']["OrderDTO"];
      };
    };
    "/api/orders/{id}": {
      get: {
        response: components['schemas']["OrderDTO"];
      };
      put: {
        requestBody: components['schemas']["OrderDTO"];
        response: components['schemas']["OrderDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/orders/{id}/invoice": {
      get: {
        response: Array<string>;
      };
    };
    "/api/orders/{id}/invoice/pdf": {
      get: {
        response: Array<string>;
      };
    };
    "/api/orders/{id}/payment-status": {
      patch: {
        response: components['schemas']["OrderDTO"];
      };
    };
    "/api/orders/{id}/status": {
      put: {
        response: components['schemas']["OrderDTO"];
      };
      patch: {
        response: components['schemas']["OrderDTO"];
      };
    };
    "/api/payments": {
      get: {
        response: Array<components['schemas']["PaymentDTO"]>;
      };
      post: {
        requestBody: components['schemas']["PaymentDTO"];
        response: components['schemas']["PaymentDTO"];
      };
    };
    "/api/payments/order/{orderId}": {
      get: {
        response: Array<components['schemas']["PaymentDTO"]>;
      };
    };
    "/api/payments/{id}": {
      get: {
        response: components['schemas']["PaymentDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/payments/{id}/send-whatsapp": {
      post: {
        requestBody: components['schemas']["WhatsAppMessageRequest"];
        response: components['schemas']["WhatsAppMessageResponse"];
      };
    };
    "/api/platform/stores": {
      get: {
        response: Array<components['schemas']["PlatformStoreDTO"]>;
      };
      post: {
        requestBody: components['schemas']["CreatePlatformStoreRequest"];
        response: components['schemas']["PlatformStoreDTO"];
      };
    };
    "/api/platform/stores/{id}": {
      put: {
        requestBody: components['schemas']["UpdatePlatformStoreRequest"];
        response: components['schemas']["PlatformStoreDTO"];
      };
    };
    "/api/platform/stores/{id}/owners": {
      post: {
        requestBody: components['schemas']["CreateStoreOwnerRequest"];
        response: components['schemas']["UserAdminDTO"];
      };
    };
    "/api/platform/stores/{id}/status": {
      patch: {
        requestBody: components['schemas']["UpdateStoreStatusRequest"];
        response: components['schemas']["PlatformStoreDTO"];
      };
    };
    "/api/portal/quotations/{token}": {
      get: {
        response: components['schemas']["QuotationDTO"];
      };
    };
    "/api/portal/quotations/{token}/accept": {
      post: {
        response: components['schemas']["QuotationDTO"];
      };
    };
    "/api/portal/quotations/{token}/pdf": {
      get: {
        response: Array<string>;
      };
    };
    "/api/products": {
      get: {
        response: components['schemas']["PageProductDTO"];
      };
      post: {
        requestBody: components['schemas']["ProductDTO"];
        response: components['schemas']["ProductDTO"];
      };
    };
    "/api/products/all": {
      delete: {
        response: void;
      };
    };
    "/api/products/barcode/{barcode}": {
      get: {
        response: components['schemas']["ProductDTO"];
      };
    };
    "/api/products/brand/{brandId}": {
      get: {
        response: components['schemas']["PageProductDTO"];
      };
    };
    "/api/products/bulk-catalog-preview": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["CatalogImportPreviewResponse"];
      };
    };
    "/api/products/bulk-catalog-preview-async": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["CatalogJobProgressDTO"];
      };
    };
    "/api/products/bulk-catalog-upload": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["BulkUploadResponse"];
      };
    };
    "/api/products/bulk-catalog-upload-async": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["CatalogJobProgressDTO"];
      };
    };
    "/api/products/catalog-jobs/{jobId}": {
      get: {
        response: components['schemas']["CatalogJobProgressDTO"];
      };
    };
    "/api/products/catalog-jobs/{jobId}/events": {
      get: {
        response: unknown;
      };
    };
    "/api/products/category/{categoryId}": {
      get: {
        response: components['schemas']["PageProductDTO"];
      };
    };
    "/api/products/featured": {
      get: {
        response: Array<components['schemas']["ProductDTO"]>;
      };
    };
    "/api/products/hsn/{hsnCode}": {
      get: {
        response: components['schemas']["PageProductDTO"];
      };
    };
    "/api/products/low-stock": {
      get: {
        response: Array<components['schemas']["ProductDTO"]>;
      };
    };
    "/api/products/search": {
      get: {
        response: components['schemas']["PageProductDTO"];
      };
    };
    "/api/products/{id}": {
      get: {
        response: components['schemas']["ProductDTO"];
      };
      put: {
        requestBody: components['schemas']["ProductDTO"];
        response: components['schemas']["ProductDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/products/{id}/availability": {
      patch: {
        response: components['schemas']["ProductDTO"];
      };
    };
    "/api/products/{id}/images": {
      get: {
        response: Array<components['schemas']["ProductImageDTO"]>;
      };
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["ProductImageDTO"];
      };
    };
    "/api/products/{id}/images/{imageId}": {
      delete: {
        response: void;
      };
    };
    "/api/products/{id}/stock": {
      patch: {
        response: void;
      };
    };
    "/api/purchase-orders": {
      get: {
        response: components['schemas']["PagePurchaseOrderDTO"];
      };
      post: {
        requestBody: components['schemas']["PurchaseOrderDTO"];
        response: components['schemas']["PurchaseOrderDTO"];
      };
    };
    "/api/purchase-orders/distributor/{distributorId}": {
      get: {
        response: Array<components['schemas']["PurchaseOrderDTO"]>;
      };
    };
    "/api/purchase-orders/{id}": {
      get: {
        response: components['schemas']["PurchaseOrderDTO"];
      };
      put: {
        requestBody: components['schemas']["PurchaseOrderDTO"];
        response: components['schemas']["PurchaseOrderDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/purchase-orders/{id}/pdf": {
      get: {
        response: Array<string>;
      };
    };
    "/api/purchase-orders/{id}/receive": {
      post: {
        response: components['schemas']["PurchaseOrderDTO"];
      };
    };
    "/api/purchase-orders/{id}/status": {
      patch: {
        response: components['schemas']["PurchaseOrderDTO"];
      };
    };
    "/api/quotations": {
      get: {
        response: components['schemas']["PageQuotationDTO"];
      };
      post: {
        requestBody: components['schemas']["QuotationDTO"];
        response: components['schemas']["QuotationDTO"];
      };
    };
    "/api/quotations/customer/{customerId}": {
      get: {
        response: Array<components['schemas']["QuotationDTO"]>;
      };
    };
    "/api/quotations/import-boq": {
      post: {
        requestBody: {
          file: Blob | string;
        };
        response: components['schemas']["BoqImportResponseDTO"];
      };
    };
    "/api/quotations/{id}": {
      get: {
        response: components['schemas']["QuotationDTO"];
      };
      put: {
        requestBody: components['schemas']["QuotationDTO"];
        response: components['schemas']["QuotationDTO"];
      };
      delete: {
        response: void;
      };
    };
    "/api/quotations/{id}/back-to-back-preview": {
      get: {
        response: components['schemas']["BackToBackPoPreviewDTO"];
      };
    };
    "/api/quotations/{id}/generate-purchase-orders": {
      post: {
        requestBody: components['schemas']["GenerateBackToBackPoRequestDTO"];
        response: Array<components['schemas']["PurchaseOrderDTO"]>;
      };
    };
    "/api/quotations/{id}/pdf": {
      get: {
        response: Array<string>;
      };
    };
    "/api/quotations/{id}/send-whatsapp": {
      post: {
        requestBody: components['schemas']["WhatsAppMessageRequest"];
        response: components['schemas']["WhatsAppMessageResponse"];
      };
    };
    "/api/quotations/{id}/status": {
      patch: {
        response: components['schemas']["QuotationDTO"];
      };
    };
    "/api/reports/brand-margins": {
      get: {
        response: components['schemas']["BrandMarginReport"];
      };
    };
    "/api/reports/customer-outstanding": {
      get: {
        response: components['schemas']["CustomerOutstandingReport"];
      };
    };
    "/api/reports/dead-stock": {
      get: {
        response: components['schemas']["DeadStockReport"];
      };
    };
    "/api/reports/distributor-outstanding": {
      get: {
        response: components['schemas']["DistributorOutstandingReport"];
      };
    };
    "/api/reports/gst-summary": {
      get: {
        response: components['schemas']["GstTaxSummaryReport"];
      };
    };
    "/api/reports/gst-summary/export": {
      get: {
        response: Array<string>;
      };
    };
    "/api/reports/inventory-summary": {
      get: {
        response: components['schemas']["InventorySummaryReport"];
      };
    };
    "/api/reports/payment-aging": {
      get: {
        response: components['schemas']["PaymentAgingReport"];
      };
    };
    "/api/reports/payment-aging/export": {
      get: {
        response: Array<string>;
      };
    };
    "/api/reports/payment-summary": {
      get: {
        response: components['schemas']["PaymentSummaryReport"];
      };
    };
    "/api/reports/purchase-summary": {
      get: {
        response: components['schemas']["PurchaseSummaryReport"];
      };
    };
    "/api/reports/sales-summary": {
      get: {
        response: components['schemas']["SalesSummaryReport"];
      };
    };
    "/api/settings": {
      get: {
        response: components['schemas']["SystemSettingsDTO"];
      };
      put: {
        requestBody: components['schemas']["SystemSettingsDTO"];
        response: components['schemas']["SystemSettingsDTO"];
      };
    };
    "/api/users": {
      get: {
        response: Array<components['schemas']["UserAdminDTO"]>;
      };
      post: {
        requestBody: components['schemas']["CreateManagedUserRequest"];
        response: components['schemas']["UserAdminDTO"];
      };
    };
    "/api/users/{id}/access": {
      patch: {
        requestBody: components['schemas']["UpdateUserAccessRequest"];
        response: components['schemas']["UserAdminDTO"];
      };
    };
    "/api/webhooks/whatsapp": {
      get: {
        response: unknown;
      };
      post: {
        requestBody: string;
        response: Record<string, Record<string, unknown>>;
      };
    };
}

export type Schema<K extends keyof components['schemas']> = components['schemas'][K];
