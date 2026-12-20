package com.jewelry.backend.controller;

import com.jewelry.backend.dto.CategoryResponse;
import com.jewelry.backend.dto.DeliveryAvailability;
import com.jewelry.backend.dto.ProductDTO;
import com.jewelry.backend.dto.ProductFacetsDTO;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.service.ProductService;
import com.jewelry.backend.service.StorageService;
import com.jewelry.backend.specification.ProductSpecifications.Visibility;
import com.jewelry.backend.util.CustomMultipartFile;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.security.Principal;
import java.util.stream.Collectors;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Products", description = "Product catalog APIs")
public class ProductController {

    @Autowired
    ProductService productService;

    @Autowired
    EntityMapper entityMapper;

    @Autowired
    StorageService storageService;

    @Autowired
    com.jewelry.backend.security.AccessService access;

    /**
     * Business-internal product data is staff-only. The mapper leaves it null
     * so cart, order, wishlist and anonymous product responses never carry it
     * (the storefront used to list supplier, location and consignment terms
     * under "Additional Specifications"); only the product endpoints here add
     * it back for signed-in staff. Cost price additionally needs products.write.
     */
    private ProductDTO withStaffFields(ProductDTO dto, Product product) {
        if (dto == null || product == null) {
            return dto;
        }
        if (access.isStaff()) {
            dto.setExcludeFromFeeds(Boolean.TRUE.equals(product.getExcludeFromFeeds()));
            dto.setInternalNotes(product.getInternalNotes());
            dto.setInventoryOwnership(product.getInventoryOwnership());
            dto.setSupplierName(product.getSupplierName());
            dto.setReturnDueDate(product.getReturnDueDate());
            dto.setCommissionPercentage(product.getCommissionPercentage());
            dto.setCurrentLocation(product.getCurrentLocation());
            dto.setErpMaterialCode(product.getErpMaterialCode());
            dto.setStockStatus(product.getStockStatus());
            dto.setPurchaseDate(product.getPurchaseDate());
            dto.setSupplierCode(product.getSupplierCode());
            dto.setAcquisitionCost(product.getAcquisitionCost());
            dto.setYieldEstimate(product.getYieldEstimate());
            dto.setWastageLog(product.getWastageLog());
            dto.setManufacturingStage(product.getManufacturingStage());
            dto.setReorderPointAlert(product.getReorderPointAlert());
            dto.setVendorInformation(product.getVendorInformation());
            dto.setMinOrderQuantity(product.getMinOrderQuantity());
        }
        if (access.has("products.write")) {
            dto.setCostPrice(product.getCostPrice());
            dto.setCostUpdatedAt(product.getCostUpdatedAt());
        }
        return dto;
    }

    private ProductDTO toStaffDTO(Product product) {
        return withStaffFields(entityMapper.toProductDTO(product), product);
    }

    /**
     * Drafts are staff-only. A shopper or an anonymous caller always gets
     * published products, whatever {@code published} says; staff get
     * everything by default, drafts with {@code published=false} and the
     * storefront's view with {@code published=true}.
     */
    private Visibility visibilityFor(Boolean published) {
        if (!access.isStaff()) {
            return Visibility.PUBLISHED;
        }
        if (published == null) {
            return Visibility.ALL;
        }
        return published ? Visibility.PUBLISHED : Visibility.DRAFTS;
    }

    /** A draft does not exist as far as the storefront is concerned: 404, not 403. */
    private Product visible(Product product) {
        if (ProductService.isDraft(product) && !access.isStaff()) {
            throw new jakarta.persistence.EntityNotFoundException("Product not found");
        }
        return product;
    }


    @GetMapping
    @Transactional(readOnly = true)
    @Operation(summary = "Get paginated products")
    public ResponseEntity<Page<ProductDTO>> getAllProducts(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) List<String> subCategory,
            @RequestParam(required = false) List<String> metals,
            @RequestParam(required = false) List<String> stones,
            @RequestParam(required = false) List<String> designStyles,
            @RequestParam(required = false) List<String> occasions,
            @RequestParam(required = false) List<String> styles,
            @RequestParam(required = false) List<String> gemGrade,
            @RequestParam(required = false) List<String> craft,
            @RequestParam(required = false) List<String> saleMode,
            @RequestParam(required = false) BigDecimal priceMin,
            @RequestParam(required = false) BigDecimal priceMax,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean certified,
            @RequestParam(required = false) Boolean featured,
            @RequestParam(required = false) Boolean lowStock,
            @RequestParam(required = false) Boolean published,
            @Parameter(hidden = true) Pageable pageable) {
        Page<Product> products = productService.getAllProducts(
                category, subCategory, metals, stones, designStyles, occasions, styles,
                gemGrade, craft, saleMode,
                priceMin, priceMax, search, certified, featured, lowStock,
                visibilityFor(published), pageable);
        return ResponseEntity.ok(products.map(this::toStaffDTO));
    }

    // Declared before the "/{id}" mappings so "sku" is never parsed as a UUID.
    @GetMapping("/sku/{sku}")
    @Transactional(readOnly = true)
    @Operation(summary = "Get product by SKU (label QR codes and the admin scanner); case-insensitive, 404 when unknown")
    public ResponseEntity<ProductDTO> getProductBySku(@PathVariable String sku) {
        return ResponseEntity.ok(toStaffDTO(visible(productService.getProductBySku(sku))));
    }

    // Declared before the "/{id}" mappings so "facets" is never parsed as a UUID.
    @GetMapping("/facets")
    @Transactional(readOnly = true)
    @Operation(summary = "Distinct filter values (categories, metals, stones, gem grades, crafts, sale modes, price range) across the catalogue")
    public ResponseEntity<ProductFacetsDTO> getFacets() {
        return ResponseEntity.ok(productService.getFacets());
    }

    @GetMapping("/delivery-availability")
    @Operation(summary = "Check delivery availability")
    public ResponseEntity<DeliveryAvailability> checkDelivery(@RequestParam String pincode,
                                                              @RequestParam(required = false) UUID productId) {
        return ResponseEntity.ok(productService.checkDeliveryAvailability(pincode, productId));
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    @Operation(summary = "Get product details")
    public ResponseEntity<ProductDTO> getProductById(@PathVariable UUID id) {
        ProductDTO productDTO = toStaffDTO(visible(productService.getProductById(id)));
        return ResponseEntity.ok()
                .header("Link", "<https://www.caratloop.com/products/" + id + ">; rel=\"canonical\"")
                .header("X-Robots-Tag", "index, follow")
                .body(productDTO);
    }

    @PostMapping("/{id}/view")
    @Operation(summary = "Log product view for recommendations")
    public ResponseEntity<Void> logProductView(@PathVariable UUID id, Principal principal) {
        if (principal != null) {
            productService.logProductView(principal.getName(), id);
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{id}/similar")
    @Operation(summary = "Get similar products")
    public ResponseEntity<Page<ProductDTO>> getSimilarProducts(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "4") int size) {
        visible(productService.getProductById(id));
        Page<Product> products = productService.getSimilarProducts(id, PageRequest.of(page, size));
        return ResponseEntity.ok(products.map(this::toStaffDTO));
    }

    @GetMapping("/categories")
    @Operation(summary = "Get all categories")
    public ResponseEntity<CategoryResponse> getCategories() {
        return ResponseEntity.ok(productService.getCategories());
    }

    @GetMapping("/search")
    @Transactional(readOnly = true)
    @Operation(summary = "Search products")
    public ResponseEntity<Map<String, List<ProductDTO>>> searchProducts(
            @RequestParam String query,
            @RequestParam(defaultValue = "10") int limit) {
        Page<Product> page = productService.getAllProducts(null, null, null, null, null, null, null,
                null, null, null, null, null, query, null, null, null,
                visibilityFor(null), PageRequest.of(0, limit));
        List<ProductDTO> dtos = page.getContent().stream().map(this::toStaffDTO).collect(Collectors.toList());
        return ResponseEntity.ok(Map.of("results", dtos));
    }

    // Helper to seed data
    @PostMapping
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Create product (Admin)")
    public ResponseEntity<ProductDTO> createProduct(@RequestBody @jakarta.validation.Valid ProductDTO productDTO) {
        Product product = entityMapper.toProductEntity(productDTO);
        Product created = productService.createProduct(product);
        return ResponseEntity.status(201).body(toStaffDTO(created));
    }

    @PostMapping("/quick")
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Quick capture: create a draft from a category, photos and whatever else is known")
    public ResponseEntity<ProductDTO> quickCreate(
            @RequestBody @jakarta.validation.Valid com.jewelry.backend.dto.QuickCaptureRequest request) {
        return ResponseEntity.status(201).body(toStaffDTO(productService.quickCreate(request)));
    }

    @PostMapping("/{id}/publish")
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Publish a draft; 400 lists the fields its item type still needs")
    public ResponseEntity<ProductDTO> publish(@PathVariable UUID id) {
        return ResponseEntity.ok(toStaffDTO(productService.publish(id)));
    }

    @PostMapping("/{id}/unpublish")
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Take a product off the storefront without deleting it")
    public ResponseEntity<ProductDTO> unpublish(@PathVariable UUID id) {
        return ResponseEntity.ok(toStaffDTO(productService.unpublish(id)));
    }

    @PutMapping("/{id}")
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Update product (Admin)")
    public ResponseEntity<ProductDTO> updateProduct(@PathVariable UUID id, @RequestBody @jakarta.validation.Valid ProductDTO productDTO) {
        Product product = entityMapper.toProductEntity(productDTO);
        Product updated = productService.updateProduct(id, product);
        return ResponseEntity.ok(toStaffDTO(updated));
    }

    @DeleteMapping("/{id}")
    @Transactional
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Delete product (Admin)")
    public ResponseEntity<Void> deleteProduct(@PathVariable UUID id) {
        productService.deleteProduct(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/upload-image")
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Upload image to Cloudflare R2")
    public ResponseEntity<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file) {
        Path tempInputFile = null;
        Path tempWebpFile = null;
        try {
            String contentType = file.getContentType();
            if (contentType != null && contentType.startsWith("image/") && !contentType.equals("image/webp")) {

                String originalExtension = ".jpg";
                if (file.getOriginalFilename() != null && file.getOriginalFilename().contains(".")) {
                    originalExtension = file.getOriginalFilename().substring(file.getOriginalFilename().lastIndexOf("."));
                }
                tempInputFile = Files.createTempFile("image_in_", originalExtension);
                tempWebpFile = Files.createTempFile("image_out_", ".webp");
                file.transferTo(tempInputFile.toFile());

                // Execute ImageMagick to optimize and convert to WebP
                // Using parameters to preserve quality, natural lighting, and enhance jewelry sparkle
                ProcessBuilder processBuilder = new ProcessBuilder(
                        "magick", tempInputFile.toAbsolutePath().toString(),
                        "-quality", "85",
                        "-auto-level",
                        "-enhance",
                        tempWebpFile.toAbsolutePath().toString()
                );
                processBuilder.redirectErrorStream(true);
                Process process = processBuilder.start();

                // Consume process output to prevent deadlocks
                java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
                executor.submit(() -> {
                    try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()))) {
                        String line;
                        java.util.logging.Logger logger = java.util.logging.Logger.getLogger(ProductController.class.getName());
                        while ((line = reader.readLine()) != null) {
                            logger.fine("imagemagick: " + line);
                        }
                    } catch (IOException e) {
                        java.util.logging.Logger.getLogger(ProductController.class.getName()).severe("Error reading imagemagick output: " + e.getMessage());
                    }
                });

                try {
                    int exitCode = process.waitFor();
                    executor.shutdown();
                    if (exitCode == 0 && Files.exists(tempWebpFile) && Files.size(tempWebpFile) > 0) {
                        CustomMultipartFile customFile = new CustomMultipartFile(tempWebpFile, "image/webp");
                        String fileUrl = storageService.uploadFile(customFile);
                        return ResponseEntity.ok(Map.of("url", fileUrl));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return ResponseEntity.internalServerError().body(Map.of("error", "Image processing interrupted"));
                }
            }

            // Fallback to original
            String fileUrl = storageService.uploadFile(file);
            return ResponseEntity.ok(Map.of("url", fileUrl));
        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to upload file"));
        } finally {
            if (tempInputFile != null) {
                try {
                    Files.deleteIfExists(tempInputFile);
                } catch (IOException ignored) {}
            }
            if (tempWebpFile != null) {
                try {
                    Files.deleteIfExists(tempWebpFile);
                } catch (IOException ignored) {}
            }
        }
    }

    @PostMapping("/upload-video")
    @PreAuthorize("@access.has('products.write')")
    @Operation(summary = "Upload video and strip audio asynchronously")
    public ResponseEntity<Map<String, String>> uploadVideo(@RequestParam("file") MultipartFile file) {
        Path tempInputFile = null;
        Path tempOutputFile = null;
        try {
            // Write the uploaded video to a temporary file
            tempInputFile = Files.createTempFile("video_in_", ".mp4");
            tempOutputFile = Files.createTempFile("video_out_", ".mp4");
            file.transferTo(tempInputFile.toFile());

            // Synchronously process video with fast ffmpeg operation
            ProcessBuilder processBuilder = new ProcessBuilder(
                    "ffmpeg", "-y", "-i", tempInputFile.toAbsolutePath().toString(),
                    "-c", "copy", "-an", tempOutputFile.toAbsolutePath().toString()
            );
            processBuilder.redirectErrorStream(true);
            Process process = processBuilder.start();

            // Consume the process output on a separate thread to avoid deadlocks
            java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
            executor.submit(() -> {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()))) {
                    String line;
                    java.util.logging.Logger logger = java.util.logging.Logger.getLogger(ProductController.class.getName());
                    while ((line = reader.readLine()) != null) {
                        logger.fine("ffmpeg: " + line); // Log instead of silently ignoring
                    }
                } catch (IOException e) {
                    java.util.logging.Logger.getLogger(ProductController.class.getName()).severe("Error reading ffmpeg output: " + e.getMessage());
                }
            });

            try {
                int exitCode = process.waitFor();
                executor.shutdown();
                if (exitCode != 0) {
                    // Fall back to original file if ffmpeg fails (e.g. format issues, or existing no-audio)
                    CustomMultipartFile customFile = new CustomMultipartFile(tempInputFile, file.getContentType() != null ? file.getContentType() : "video/mp4");
                    String fallbackUrl = storageService.uploadFile(customFile);
                    return ResponseEntity.ok(Map.of("url", fallbackUrl));
                }

                // Upload the processed video
                CustomMultipartFile customFile = new CustomMultipartFile(tempOutputFile, "video/mp4");
                String fileUrl = storageService.uploadFile(customFile);

                return ResponseEntity.ok(Map.of("url", fileUrl));

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return ResponseEntity.internalServerError().body(Map.of("error", "Video processing interrupted"));
            }

        } catch (IOException e) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Failed to upload file"));
        } finally {
            // Cleanup temporary files
            if (tempInputFile != null) {
                try {
                    Files.deleteIfExists(tempInputFile);
                } catch (IOException ignored) {}
            }
            if (tempOutputFile != null) {
                try {
                    Files.deleteIfExists(tempOutputFile);
                } catch (IOException ignored) {}
            }
        }
    }


}
