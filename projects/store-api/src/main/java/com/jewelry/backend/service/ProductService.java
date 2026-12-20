package com.jewelry.backend.service;

import org.springframework.transaction.annotation.Transactional;

import com.jewelry.backend.dto.CategoryResponse;
import com.jewelry.backend.dto.DeliveryAvailability;
import com.jewelry.backend.dto.ProductFacetsDTO;
import com.jewelry.backend.entity.Category;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.repository.CategoryRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.specification.ProductSpecifications;
import com.jewelry.backend.specification.ProductSpecifications.Visibility;
import com.jewelry.backend.specification.ProductSpecifications.ProductFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;

import com.jewelry.backend.entity.UserProductView;
import com.jewelry.backend.repository.UserProductViewRepository;
import com.jewelry.backend.repository.UserRepository;
import com.jewelry.backend.entity.User;
import java.time.LocalDateTime;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

import jakarta.persistence.EntityNotFoundException;

import java.math.BigDecimal;
import java.beans.PropertyDescriptor;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class ProductService {

    @Autowired
    ProductRepository productRepository;

    @Autowired
    CategoryRepository categoryRepository;

    @Autowired
    EntityMapper entityMapper;

    @Autowired
    UserProductViewRepository userProductViewRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ProductRulesService productRulesService;

    @Autowired
    InventoryAlertService inventoryAlertService;

    @Autowired
    MetalRateBoardService metalRateBoardService;

    private static final Pattern NON_DIGIT_PATTERN = Pattern.compile("[^0-9]");
    private static final java.time.ZoneId INDIA = java.time.ZoneId.of("Asia/Kolkata");

    /**
     * Legacy signature kept for callers that only know the original filters
     * (SitemapController, product search). Delegates to the full filter set.
     */
    @Transactional(readOnly = true)
    public Page<Product> getAllProducts(
            String category,
            BigDecimal priceMin,
            BigDecimal priceMax,
            String search,
            List<String> occasions,
            List<String> styles,
            Pageable pageable) {
        return getAllProducts(category, null, null, null, null, occasions, styles,
                null, null, null, priceMin, priceMax, search, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Product> getAllProducts(
            String category,
            List<String> subCategories,
            List<String> metals,
            List<String> stones,
            List<String> designStyles,
            List<String> occasions,
            List<String> styles,
            List<String> gemGrades,
            List<String> crafts,
            List<String> saleModes,
            BigDecimal priceMin,
            BigDecimal priceMax,
            String search,
            Boolean certified,
            Boolean featured,
            Pageable pageable) {
        return getAllProducts(category, subCategories, metals, stones, designStyles, occasions, styles,
                gemGrades, crafts, saleModes, priceMin, priceMax, search, certified, featured, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<Product> getAllProducts(
            String category,
            List<String> subCategories,
            List<String> metals,
            List<String> stones,
            List<String> designStyles,
            List<String> occasions,
            List<String> styles,
            List<String> gemGrades,
            List<String> crafts,
            List<String> saleModes,
            BigDecimal priceMin,
            BigDecimal priceMax,
            String search,
            Boolean certified,
            Boolean featured,
            Boolean lowStock,
            Pageable pageable) {
        return getAllProducts(category, subCategories, metals, stones, designStyles, occasions, styles,
                gemGrades, crafts, saleModes, priceMin, priceMax, search, certified, featured, lowStock,
                Visibility.PUBLISHED, pageable);
    }

    /**
     * The full listing. {@code visibility} decides whether drafts are in it:
     * the storefront, the sitemap and search pass PUBLISHED (also what a null
     * means); only a staff caller may ask for DRAFTS or ALL, and the
     * controller is where that is decided.
     */
    @Transactional(readOnly = true)
    public Page<Product> getAllProducts(
            String category,
            List<String> subCategories,
            List<String> metals,
            List<String> stones,
            List<String> designStyles,
            List<String> occasions,
            List<String> styles,
            List<String> gemGrades,
            List<String> crafts,
            List<String> saleModes,
            BigDecimal priceMin,
            BigDecimal priceMax,
            String search,
            Boolean certified,
            Boolean featured,
            Boolean lowStock,
            Visibility visibility,
            Pageable pageable) {

        Integer lowStockThreshold = Boolean.TRUE.equals(lowStock)
                ? inventoryAlertService.lowStockThreshold()
                : null;
        ProductFilter filter = new ProductFilter(
                category, subCategories, metals, stones, designStyles, occasions, styles,
                gemGrades, crafts, saleModes,
                priceMin, priceMax, search, certified, featured,
                lowStock, lowStockThreshold, visibility);
        return productRepository.findAll(ProductSpecifications.withFilter(filter), pageable);
    }

    /** Label QR codes encode the SKU; match is case-insensitive and trimmed. 404 when unknown. */
    @Transactional(readOnly = true)
    public Product getProductBySku(String sku) {
        if (sku == null || sku.trim().isEmpty()) {
            throw new IllegalArgumentException("A SKU is required.");
        }
        return productRepository.findFirstBySkuIgnoreCase(sku.trim())
                .orElseThrow(() -> new EntityNotFoundException("No product with SKU " + sku.trim()));
    }

    @Transactional(readOnly = true)
    public ProductFacetsDTO getFacets() {
        ProductFacetsDTO facets = new ProductFacetsDTO();
        facets.setCategories(distinctSorted(productRepository.findAllCategories()));
        facets.setSubCategories(distinctSorted(productRepository.findDistinctSubCategories()));
        facets.setMetals(distinctSorted(productRepository.findDistinctMetalTypes()));

        List<String> stones = new java.util.ArrayList<>(productRepository.findDistinctStoneTypes());
        stones.addAll(productRepository.findDistinctSpecies());
        facets.setStones(distinctSorted(stones));

        facets.setDesignStyles(distinctSorted(productRepository.findDistinctDesignStyles()));
        facets.setOccasions(distinctSorted(productRepository.findDistinctOccasions()));
        facets.setStyles(distinctSorted(productRepository.findDistinctStyles()));
        facets.setGemGrades(distinctSorted(productRepository.findDistinctGemGrades()));
        facets.setCrafts(distinctSorted(productRepository.findDistinctCrafts()));
        facets.setSaleModes(distinctSorted(productRepository.findDistinctSaleModes()));
        facets.setPriceMin(productRepository.findMinPrice());
        facets.setPriceMax(productRepository.findMaxPrice());
        return facets;
    }

    /**
     * Trims, drops blanks, de-duplicates case-insensitively (first spelling wins)
     * and sorts case-insensitively.
     */
    private static List<String> distinctSorted(List<String> values) {
        if (values == null || values.isEmpty()) {
            return new java.util.ArrayList<>();
        }
        java.util.TreeSet<String> set = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String value : values) {
            if (value == null) {
                continue;
            }
            String trimmed = value.trim();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return new java.util.ArrayList<>(set);
    }

    public DeliveryAvailability checkDeliveryAvailability(String pincode) {
        return checkDeliveryAvailability(pincode, null);
    }

    /** {@code productId} is optional; a made-to-order piece adds its making time to the estimate. */
    public DeliveryAvailability checkDeliveryAvailability(String pincode, UUID productId) {
        if (pincode == null || !pincode.matches("[1-9][0-9]{5}")) {
            return new DeliveryAvailability(false, null, "Enter a valid 6-digit pincode");
        }
        // There is no courier serviceability lookup yet: every valid pincode gets
        // the estimate an order placed today would be given.
        int makingDays = productId == null ? 0
                : productRepository.findById(productId).map(ProductRulesService::makingDays).orElse(0);
        java.time.LocalDate eta = java.time.LocalDate.now().plusDays(makingDays + OrderService.STANDARD_DELIVERY_DAYS);
        String message = makingDays > 0
                ? "Made to order: about " + makingDays + " days to make, then " + OrderService.STANDARD_DELIVERY_DAYS + " days to deliver"
                : "Usually delivered within " + OrderService.STANDARD_DELIVERY_DAYS + " days";
        return new DeliveryAvailability(true,
                eta.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH)),
                message);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "products", key = "#id")
    public Product getProductById(UUID id) {
        return productRepository.findById(id).orElseThrow(() -> new RuntimeException("Product not found"));
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "categories")
    public CategoryResponse getCategories() {
        List<Category> allCategories = categoryRepository.findAll();
        // Return only active root categories to avoid duplication (children are included in parents)
        List<Category> roots = allCategories.stream()
                .filter(c -> c.getParent() == null && c.isActive())
                .collect(Collectors.toList());
        return new CategoryResponse(roots.stream().map(c -> filterInactiveSubcategoriesDTO(entityMapper.toCategoryDTO(c))).collect(Collectors.toList()));
    }

    private com.jewelry.backend.dto.CategoryDTO filterInactiveSubcategoriesDTO(com.jewelry.backend.dto.CategoryDTO dto) {
        if (dto.getSubcategories() != null) {
            List<com.jewelry.backend.dto.CategoryDTO> activeSubcategories = dto.getSubcategories().stream()
                    .filter(com.jewelry.backend.dto.CategoryDTO::isActive)
                    .map(this::filterInactiveSubcategoriesDTO)
                    .collect(Collectors.toList());
            dto.setSubcategories(activeSubcategories);
        }
        return dto;
    }

    /** A draft is hidden from the storefront: only an explicit false, never null. */
    public static boolean isDraft(Product product) {
        return product != null && Boolean.FALSE.equals(product.getPublished());
    }

    /**
     * Prices and validates a product about to be saved. A published product
     * gets the strict item-type rules (400 naming what is missing). A draft
     * gets the lenient pass: it may have no price and no weight yet, and a
     * METAL_RATE draft whose inputs do not price is left unpriced, not refused.
     *
     * @return the resolved item type, or null when the category is unknown
     */
    private String priceAndCheck(Product product) {
        ProductRulesService.applyMadeToOrder(product);
        if (isDraft(product)) {
            com.jewelry.backend.pricing.PriceBreakdown priced = null;
            try {
                priced = priceFromBoard(product);
            } catch (IllegalArgumentException incomplete) {
                // weight or purity still to come; publishing prices it
            }
            String itemType = productRulesService.applyDraftRules(product);
            if (priced != null) {
                product.setPrice(priced.price());
            }
            return itemType;
        }
        // METAL_RATE products are priced from today's board before the rules
        // run (so "price" is present) and again after them (derivePrice must
        // not win over the rate); FIXED products keep the sent price.
        com.jewelry.backend.pricing.PriceBreakdown priced = priceFromBoard(product);
        // Item-type rules: sale mode, derived price, required fields (400 on violation)
        String itemType = productRulesService.applyRules(product);
        if (priced != null) {
            product.setPrice(priced.price());
        }
        return itemType;
    }

    /**
     * A draft's SKU is generated before anyone has said what the stone is, so
     * its material segment is the placeholder XXX (ST-PR-XXX-45ED). When the
     * draft is published the stone is known; the placeholder is filled in and
     * the rest of the SKU, including its unique tail, stays as it was.
     */
    static String skuWithStone(String sku, Product product) {
        if (sku == null || !sku.contains("-XXX-") || product == null) {
            return sku;
        }
        String stone = firstText(product.getVariety(), product.getSpecies(), product.getGemstoneMaterial());
        return stone == null ? sku : sku.replace("-XXX-", "-" + abbreviate(stone, 3, "XXX") + "-");
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    // Admin only - strictly for seeding/testing
    @Transactional(rollbackFor = Exception.class)
    public Product createProduct(Product product) {
        String itemType = priceAndCheck(product);
        if (product.getSku() == null || product.getSku().trim().isEmpty()) {
            product.setSku(generateSku(product, itemType));
        }
        if (product.getFeatured() == null) {
            product.setFeatured(Boolean.FALSE); // column is NOT NULL
        }
        product.setCostUpdatedAt(product.getCostPrice() != null ? java.time.LocalDateTime.now() : null);
        return productRepository.save(product);
    }

    private String generateSku(Product product, String itemType) {
        // Formula: [ItemType prefix]-[Category letters]-[Material][Purity]-[UniqueID]
        // Prefixes (contract section 4): JW, ST, LT, RG, ID, SB, CP, SE; unknown -> JW.
        String effectiveType = itemType != null ? itemType : ProductRulesService.JEWELLERY;
        StringBuilder skuBuilder = new StringBuilder();

        // 0. Item type prefix
        skuBuilder.append(ProductRulesService.skuPrefix(effectiveType)).append("-");

        // 1. Category Abbreviation
        String category = product.getCategory();
        if (category != null && !category.isEmpty()) {
            skuBuilder.append(category.substring(0, Math.min(category.length(), 2)).toUpperCase());
        } else {
            skuBuilder.append("UN"); // Unknown
        }
        skuBuilder.append("-");

        // 2. Material & 3. Purity, chosen by item type
        switch (effectiveType) {
            case ProductRulesService.JEWELLERY, ProductRulesService.SET -> {
                String material = "XX";
                String purity = "00";
                if (product.getMetalDetails() != null) {
                    if (product.getMetalDetails().getMetalType() != null) {
                        material = abbreviate(product.getMetalDetails().getMetalType(), 2, "XX");
                    }
                    if (product.getMetalDetails().getMetalPurity() != null) {
                        purity = NON_DIGIT_PATTERN.matcher(product.getMetalDetails().getMetalPurity()).replaceAll("");
                    }
                }
                skuBuilder.append(material).append(purity).append("-");
            }
            case ProductRulesService.LOOSE_GEMSTONE, ProductRulesService.GEMSTONE_LOT -> {
                String stone = product.getVariety() != null && !product.getVariety().isEmpty() ? product.getVariety() : product.getSpecies();
                skuBuilder.append(abbreviate(stone, 3, "XXX")).append("-");
            }
            case ProductRulesService.IDOL_CARVING -> {
                skuBuilder.append(abbreviate(product.getGemstoneMaterial(), 3, "XXX")).append("-");
            }
            case ProductRulesService.ROUGH -> {
                skuBuilder.append(abbreviate(product.getRoughMaterial(), 2, "XX")).append("-");
            }
            case ProductRulesService.COMPONENT, ProductRulesService.STRAND_BEADS -> {
                String material = abbreviate(product.getMaterial(), 2, "XX");
                String purity = product.getPurity() != null && !product.getPurity().isEmpty() ? NON_DIGIT_PATTERN.matcher(product.getPurity()).replaceAll("") : "00";
                skuBuilder.append(material).append(purity).append("-");
            }
            default -> skuBuilder.append("XX00-");
        }

        // 4. Unique ID
        // Generate a random 4 digit hex
        String uniqueId = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        skuBuilder.append(uniqueId);

        return skuBuilder.toString();
    }

    /** First {@code length} characters upper-cased, or {@code fallback} when blank. */
    private static String abbreviate(String value, int length, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.substring(0, Math.min(trimmed.length(), length)).toUpperCase();
    }

    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", key = "#id")
    public Product updateProduct(UUID id, Product updatedProduct) {
        return productRepository.findById(id).map(existing -> {
            String originalSku = existing.getSku();
            Integer stockBefore = existing.getStock();
            boolean wasDraft = isDraft(existing);

            // Fix: Clear existing collections to let Hibernate manage orphanRemoval properly, rather than replacing the collection instance entirely.
            if (existing.getStoneDetails() != null) {
                existing.getStoneDetails().clear();
            }
            if (updatedProduct.getStoneDetails() != null) {
                if (existing.getStoneDetails() == null) {
                    existing.setStoneDetails(new java.util.ArrayList<>());
                }
                existing.getStoneDetails().addAll(updatedProduct.getStoneDetails());
            }

            // Exclude collections from BeanUtils.copyProperties to prevent "A collection with cascade=all delete-orphan was no longer referenced by the owning entity instance" error
            java.util.List<String> ignoredPropertiesList = new java.util.ArrayList<>(java.util.Arrays.asList(getNullPropertyNames(updatedProduct)));
            ignoredPropertiesList.add("stoneDetails");
            ignoredPropertiesList.add("id");
            ignoredPropertiesList.add("costUpdatedAt"); // server-stamped below
            ignoredPropertiesList.add("metalRateUsed"); // server-stamped by priceFromBoard
            ignoredPropertiesList.add("pricedAt");
            java.math.BigDecimal costBefore = existing.getCostPrice();

            org.springframework.beans.BeanUtils.copyProperties(updatedProduct, existing, ignoredPropertiesList.toArray(new String[0]));

            existing.setId(id);
            if (updatedProduct.getSku() != null && updatedProduct.getSku().trim().isEmpty()) {
                existing.setSku(originalSku);
            }
            if (existing.getFeatured() == null) {
                existing.setFeatured(Boolean.FALSE); // column is NOT NULL
            }
            java.math.BigDecimal costAfter = existing.getCostPrice();
            boolean costChanged = costBefore == null ? costAfter != null
                    : (costAfter == null || costBefore.compareTo(costAfter) != 0);
            if (costChanged) {
                existing.setCostUpdatedAt(java.time.LocalDateTime.now());
            }

            // Pricing and the item-type rules run on the merged record so a
            // partial update is validated against the full product, not just
            // the fields sent. A draft stays lenient until it is published.
            priceAndCheck(existing);
            if (wasDraft && !isDraft(existing)) {
                existing.setSku(skuWithStone(existing.getSku(), existing)); // "Save and publish" in the admin form
            }

            Product saved = productRepository.save(existing);

            // Back in stock: an admin update that takes stock from <= 0 to > 0
            // releases the waiting "notify me" subscriptions. Never fails the update.
            Integer stockAfter = saved.getStock();
            if (stockBefore != null && stockBefore <= 0 && stockAfter != null && stockAfter > 0) {
                inventoryAlertService.notifyBackInStock(saved);
            }
            return saved;
        }).orElseThrow(() -> new RuntimeException("Product not found"));
    }

    /**
     * Quick capture from the counter: a photo, a category and whatever else is
     * known. Always a draft. The weight goes to the item type's own weight
     * field (carats for a stone, a lot or rough; grams for everything else).
     */
    @Transactional(rollbackFor = Exception.class)
    public Product quickCreate(com.jewelry.backend.dto.QuickCaptureRequest request) {
        if (request == null || request.getCategory() == null || request.getCategory().trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required fields: category");
        }
        Product product = new Product();
        product.setPublished(Boolean.FALSE);
        product.setCategory(request.getCategory().trim());
        product.setSubCategory(blankToNull(request.getSubCategory()));
        product.setSaleMode(blankToNull(request.getSaleMode()));
        product.setPrice(request.getPrice());
        product.setUnitPrice(request.getUnitPrice());
        product.setStock(request.getStock() == null ? 1 : request.getStock());
        product.setInternalNotes(blankToNull(request.getNotes()));
        if (request.getImages() != null) {
            List<String> images = new java.util.ArrayList<>();
            for (String url : request.getImages()) {
                if (url != null && !url.trim().isEmpty()) {
                    images.add(url.trim());
                }
            }
            product.setImages(images);
        }
        String name = blankToNull(request.getName());
        product.setName(name != null ? name
                : "Draft " + categoryLabel(product.getCategory()) + " "
                        + java.time.LocalDateTime.now(INDIA).format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm")));

        BigDecimal weight = request.getPrimaryWeight();
        if (weight != null) {
            String itemType = productRulesService.resolveItemType(product);
            if (ProductRulesService.LOOSE_GEMSTONE.equals(itemType)) {
                product.setCaratWeight(weight);
            } else if (ProductRulesService.GEMSTONE_LOT.equals(itemType)) {
                product.setLotTotalCaratWeight(weight);
            } else if (ProductRulesService.ROUGH.equals(itemType)) {
                product.setRoughWeight(weight);
            } else if (ProductRulesService.COMPONENT.equals(itemType)) {
                product.setTotalWeight(weight);
            } else if (itemType != null) {
                product.setGrossWeight(weight);
            }
        }
        return createProduct(product);
    }

    /** "Yellow Sapphire (Pukhraj)" for precious-yellow-sapphire-(pukhraj); the name as sent when it is not a category. */
    private String categoryLabel(String category) {
        for (Category match : categoryRepository.findByNameIgnoreCase(category)) {
            if (match.getDisplayName() != null && !match.getDisplayName().trim().isEmpty()) {
                return match.getDisplayName().trim();
            }
        }
        return category;
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /**
     * Puts a draft on the storefront. The strict item-type rules run first, so
     * a draft without a price, a weight or a species is refused with a 400
     * that names what is missing. Publishing a published product is a no-op
     * that still re-runs the checks.
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", key = "#id")
    public Product publish(UUID id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Product not found"));
        if (product.getImages() == null || product.getImages().isEmpty()) {
            throw new IllegalArgumentException("Missing required fields: at least one photo");
        }
        product.setPublished(Boolean.TRUE);
        priceAndCheck(product);
        product.setSku(skuWithStone(product.getSku(), product));
        return productRepository.save(product);
    }

    /** Takes a product off the storefront without deleting it. */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", key = "#id")
    public Product unpublish(UUID id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Product not found"));
        product.setPublished(Boolean.FALSE);
        return productRepository.save(product);
    }

    /**
     * Prices a METAL_RATE product from today's board and stamps price,
     * metalRateUsed and pricedAt on it; returns null (and normalises the mode
     * to FIXED) for fixed-price products. Missing inputs are a 400.
     */
    private com.jewelry.backend.pricing.PriceBreakdown priceFromBoard(Product product) {
        if (!com.jewelry.backend.pricing.ProductPricing.isMetalRate(product)) {
            product.setPricingMode(com.jewelry.backend.pricing.PricingEngine.normalizeMode(product.getPricingMode()));
            return null;
        }
        return com.jewelry.backend.pricing.ProductPricing.apply(
                product, metalRateBoardService.today(), java.time.LocalDateTime.now(INDIA));
    }

    /**
     * Reprices every METAL_RATE product from {@code board} (the day's lock,
     * or the live board when nothing is locked). A product whose inputs no
     * longer price (missing weight, purity off the board) is skipped, never
     * fatal. Orders, carts and invoices snapshot the price, so they are
     * untouched. The whole product cache is dropped.
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", allEntries = true)
    public com.jewelry.backend.dto.RepriceResultDTO repriceMetalRateProducts(com.jewelry.backend.dto.MetalRateBoardDTO board) {
        java.time.LocalDateTime now = java.time.LocalDateTime.now(INDIA);
        int repriced = 0;
        int skipped = 0;
        for (Product product : productRepository.findByPricingMode(com.jewelry.backend.pricing.PricingEngine.MODE_METAL_RATE)) {
            try {
                com.jewelry.backend.pricing.ProductPricing.apply(product, board, now);
                productRepository.save(product);
                repriced++;
            } catch (IllegalArgumentException e) {
                skipped++;
                java.util.logging.Logger.getLogger(ProductService.class.getName())
                        .warning("Reprice skipped " + product.getSku() + ": " + e.getMessage());
            }
        }
        return new com.jewelry.backend.dto.RepriceResultDTO(repriced, skipped, now);
    }

    private String[] getNullPropertyNames(Object source) {
        final BeanWrapper src = new BeanWrapperImpl(source);
        java.beans.PropertyDescriptor[] pds = src.getPropertyDescriptors();

        Set<String> emptyNames = new HashSet<String>();
        for (java.beans.PropertyDescriptor pd : pds) {
            Object srcValue = src.getPropertyValue(pd.getName());
            if (srcValue == null) emptyNames.add(pd.getName());
        }

        String[] result = new String[emptyNames.size()];
        return emptyNames.toArray(result);
    }

    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", key = "#id")
    public void deleteProduct(UUID id) {
        productRepository.deleteById(id);
    }

    /**
     * CSV-style SKU to ERP material mapping (PUT /admin/inventory/erp-codes).
     * Each row names a SKU; a blank code clears the mapping. Unknown SKUs are
     * reported, not fatal, so one bad line does not lose the rest of a paste.
     * The whole product cache is dropped because many ids may have changed.
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", allEntries = true)
    public com.jewelry.backend.dto.ErpCodeMappingResultDTO bulkSetErpMaterialCodes(
            List<com.jewelry.backend.dto.ErpCodeMappingDTO> rows) {
        com.jewelry.backend.dto.ErpCodeMappingResultDTO result = new com.jewelry.backend.dto.ErpCodeMappingResultDTO();
        if (rows == null) {
            return result;
        }
        for (com.jewelry.backend.dto.ErpCodeMappingDTO row : rows) {
            String sku = row == null || row.getSku() == null ? "" : row.getSku().trim();
            String code = row == null || row.getErpMaterialCode() == null ? "" : row.getErpMaterialCode().trim().toUpperCase();
            if (sku.isEmpty()) {
                result.setInvalid(result.getInvalid() + 1);
                result.getRows().add(new com.jewelry.backend.dto.ErpCodeMappingResultDTO.Row(sku, code, "INVALID", null));
                continue;
            }
            Product product = productRepository.findFirstBySkuIgnoreCase(sku).orElse(null);
            if (product == null) {
                result.setNotFound(result.getNotFound() + 1);
                result.getRows().add(new com.jewelry.backend.dto.ErpCodeMappingResultDTO.Row(sku, code, "NOT_FOUND", null));
                continue;
            }
            String before = product.getErpMaterialCode();
            String after = code.isEmpty() ? null : code;
            String status;
            if (java.util.Objects.equals(before, after)) {
                status = "UNCHANGED";
                result.setUnchanged(result.getUnchanged() + 1);
            } else {
                product.setErpMaterialCode(after);
                productRepository.save(product);
                if (after == null) {
                    status = "CLEARED";
                    result.setCleared(result.getCleared() + 1);
                } else {
                    status = "UPDATED";
                    result.setUpdated(result.getUpdated() + 1);
                }
            }
            result.getRows().add(new com.jewelry.backend.dto.ErpCodeMappingResultDTO.Row(
                    product.getSku(), after, status, product.getName()));
        }
        return result;
    }

    /**
     * CSV-style SKU to landed cost (PUT /admin/inventory/cost-prices), the
     * twin of {@link #bulkSetErpMaterialCodes}. A null cost clears the
     * product's cost; a negative one is INVALID. Every change stamps
     * costUpdatedAt.
     */
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "products", allEntries = true)
    public com.jewelry.backend.dto.CostPriceImportResultDTO bulkSetCostPrices(
            List<com.jewelry.backend.dto.CostPriceImportDTO> rows) {
        com.jewelry.backend.dto.CostPriceImportResultDTO result = new com.jewelry.backend.dto.CostPriceImportResultDTO();
        if (rows == null) {
            return result;
        }
        for (com.jewelry.backend.dto.CostPriceImportDTO row : rows) {
            String sku = row == null || row.getSku() == null ? "" : row.getSku().trim();
            java.math.BigDecimal cost = row == null ? null : row.getCostPrice();
            if (sku.isEmpty() || (cost != null && cost.signum() < 0)) {
                result.setInvalid(result.getInvalid() + 1);
                result.getRows().add(new com.jewelry.backend.dto.CostPriceImportResultDTO.Row(sku, cost, "INVALID", null));
                continue;
            }
            Product product = productRepository.findFirstBySkuIgnoreCase(sku).orElse(null);
            if (product == null) {
                result.setNotFound(result.getNotFound() + 1);
                result.getRows().add(new com.jewelry.backend.dto.CostPriceImportResultDTO.Row(sku, cost, "NOT_FOUND", null));
                continue;
            }
            java.math.BigDecimal before = product.getCostPrice();
            boolean same = before == null ? cost == null : (cost != null && before.compareTo(cost) == 0);
            String status;
            if (same) {
                status = "UNCHANGED";
                result.setUnchanged(result.getUnchanged() + 1);
            } else {
                product.setCostPrice(cost);
                product.setCostUpdatedAt(java.time.LocalDateTime.now());
                productRepository.save(product);
                if (cost == null) {
                    status = "CLEARED";
                    result.setCleared(result.getCleared() + 1);
                } else {
                    status = "UPDATED";
                    result.setUpdated(result.getUpdated() + 1);
                }
            }
            result.getRows().add(new com.jewelry.backend.dto.CostPriceImportResultDTO.Row(
                    product.getSku(), cost, status, product.getName()));
        }
        return result;
    }

    public void logProductView(String email, UUID productId) {
        User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new RuntimeException("User not found"));
        Product product = getProductById(productId);

        UserProductView view = userProductViewRepository.findByUserIdAndProductId(user.getId(), productId)
            .orElse(new UserProductView());
            
        view.setUser(user);
        view.setProduct(product);
        view.setViewedAt(LocalDateTime.now());
        
        userProductViewRepository.save(view);
    }

    public Page<Product> getSimilarProducts(UUID productId, Pageable pageable) {
        Product product = getProductById(productId);
        if (product.getPrice() == null) {
             return Page.empty(); // Or fallback logic
        }
        
        BigDecimal minPrice = product.getPrice().multiply(new BigDecimal("0.8")); // -20%
        BigDecimal maxPrice = product.getPrice().multiply(new BigDecimal("1.2")); // +20%
        
        return productRepository.findSimilarProducts(product.getCategory(), productId, minPrice, maxPrice, pageable);
    }
}
