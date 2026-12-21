package com.jewelry.backend.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jewelry.backend.dto.*;
import com.jewelry.backend.entity.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class EntityMapper {

    @Autowired
    private ObjectMapper objectMapper;

    // Invoice and ERP state are looked up per order rather than mapped on
    // the entity: Order is a Lombok @Data class and a bidirectional link
    // would recurse in toString/hashCode.
    @Autowired
    private com.jewelry.backend.repository.InvoiceRepository invoiceRepository;

    @Autowired
    private com.jewelry.backend.repository.ErpSyncEventRepository erpSyncEventRepository;

    @Autowired
    private com.jewelry.backend.repository.OrderRepository orderRepository;

    @Autowired
    private com.jewelry.backend.repository.ReturnRequestRepository returnRequestRepository;

    // --- User ---
    public UserDTO toUserDTO(User user) {
        if (user == null) return null;
        UserDTO dto = new UserDTO();
        dto.setId(user.getId());
        dto.setEmail(user.getEmail());
        dto.setFirstName(user.getFirstName());
        dto.setLastName(user.getLastName());
        dto.setPhone(user.getPhone());
        dto.setRole(user.getRole());
        dto.setLoyaltyPoints(user.getLoyaltyPoints());
        dto.setReferralCode(user.getReferralCode());
        if (user.getAddresses() != null) {
            dto.setAddresses(user.getAddresses().stream().map(this::toAddressDTO).collect(Collectors.toList()));
        }
        dto.setTotalSpend(java.math.BigDecimal.ZERO);
        // Tier comes from the loyalty ledger (LoyaltyService); callers that show it set it (AdminController).
        dto.setTier(null);
        return dto;
    }

    public Product toProductEntity(ProductDTO dto) {
        if (dto == null) return null;
        Product product = new Product();
        product.setId(dto.getId()); // Usually not set for create, but handled by service if needed
        product.setName(dto.getName());
        product.setDescription(dto.getDescription());
        product.setPrice(dto.getPrice());
        product.setCategory(dto.getCategory());
        product.setSubCategory(dto.getSubCategory());
        product.setSku(dto.getSku());
        product.setIsVerified(dto.getIsVerified());
        product.setStock(dto.getStock());
        product.setVideoUrl(dto.getVideoUrl());
        product.setFeatured(dto.getFeatured());
        product.setPublished(dto.getPublished());
        product.setExcludeFromFeeds(dto.getExcludeFromFeeds());
        if (dto.getReturnable() != null) {
            product.setReturnable(dto.getReturnable());
        }
        product.setMadeToOrder(dto.getMadeToOrder());
        product.setLeadTimeDays(dto.getLeadTimeDays());
        product.setInternalNotes(dto.getInternalNotes());

        product.setSeoTitle(dto.getSeoTitle());
        product.setSeoDescription(dto.getSeoDescription());
        product.setOgImage(dto.getOgImage());

        product.setInventoryOwnership(dto.getInventoryOwnership());
        product.setSupplierName(dto.getSupplierName());
        product.setReturnDueDate(dto.getReturnDueDate());
        product.setCommissionPercentage(dto.getCommissionPercentage());
        product.setSeoQualifiers(dto.getSeoQualifiers());
        product.setOccasionKeywords(dto.getOccasionKeywords());

        product.setImages(dto.getImages());
        product.setSpecifications(dto.getSpecifications());
        product.setOccasions(dto.getOccasions());
        product.setStyles(dto.getStyles());

        // 1. Finished Jewelry
        product.setGrossWeight(dto.getGrossWeight());
        product.setTotalCaratWeight(dto.getTotalCaratWeight());
        product.setDimensions(dto.getDimensions());
        product.setCurrentLocation(dto.getCurrentLocation());
        product.setHsnCode(dto.getHsnCode());
        product.setErpMaterialCode(dto.getErpMaterialCode());
        // costUpdatedAt is server-stamped in ProductService, never taken from the client.
        product.setCostPrice(dto.getCostPrice());
        product.setHuid(dto.getHuid());
        product.setBisHallmark(dto.getBisHallmark());
        product.setHallmarkingDate(dto.getHallmarkingDate());
        product.setDesignStyle(dto.getDesignStyle());
        product.setMetalColor(dto.getMetalColor());
        product.setManufacturingTerminology(dto.getManufacturingTerminology());
        product.setStoneDetailIds(dto.getStoneDetailIds());

        if (dto.getMetalDetails() != null) {
            MetalDetail metalDetail = new MetalDetail();
            metalDetail.setId(dto.getMetalDetails().getId());
            metalDetail.setMetalType(dto.getMetalDetails().getMetalType());
            metalDetail.setMetalPurity(dto.getMetalDetails().getMetalPurity());
            metalDetail.setNetWeight(dto.getMetalDetails().getNetWeight());
            product.setMetalDetails(metalDetail);
        }

        if (dto.getStoneDetails() != null) {
            product.setStoneDetails(dto.getStoneDetails().stream().map(stoneDto -> {
                StoneDetail stone = new StoneDetail();
                stone.setId(stoneDto.getId());
                stone.setStoneType(stoneDto.getStoneType());
                stone.setShape(stoneDto.getShape());
                stone.setPieceCount(stoneDto.getPieceCount());
                stone.setTotalCaratWeight(stoneDto.getTotalCaratWeight());
                stone.setSettingType(stoneDto.getSettingType());
                stone.setCaratWeight(stoneDto.getCaratWeight());
                stone.setClarity(stoneDto.getClarity());
                stone.setColour(stoneDto.getColour());
                stone.setCut(stoneDto.getCut());
                stone.setCertificateLab(stoneDto.getCertificateLab());
                stone.setCertificateNumber(stoneDto.getCertificateNumber());
                stone.setRatePerCarat(stoneDto.getRatePerCarat());
                stone.setOrigin(stoneDto.getOrigin());
                stone.setTreatment(stoneDto.getTreatment());
                stone.setPosition(stoneDto.getPosition());
                return stone;
            }).collect(Collectors.toList()));
        }

        // 2. Loose Gemstones
        product.setStoneSku(dto.getStoneSku());
        product.setSpecies(dto.getSpecies());
        product.setVariety(dto.getVariety());
        product.setShape(dto.getShape());
        product.setCut(dto.getCut());
        product.setCaratWeight(dto.getCaratWeight());
        product.setColorHue(dto.getColorHue());
        product.setColorTone(dto.getColorTone());
        product.setColorSaturation(dto.getColorSaturation());
        product.setColorTradeTerm(dto.getColorTradeTerm());
        product.setClarity(dto.getClarity());
        product.setMeasurements(dto.getMeasurements());
        product.setTreatmentStatus(dto.getTreatmentStatus());
        product.setLabReportNumber(dto.getLabReportNumber());
        product.setCertificateLab(dto.getCertificateLab());
        product.setCertificateImage(dto.getCertificateImage());
        product.setPolish(dto.getPolish());
        product.setSymmetry(dto.getSymmetry());
        product.setFluorescence(dto.getFluorescence());
        product.setGirdle(dto.getGirdle());
        product.setCulet(dto.getCulet());
        product.setTablePercentage(dto.getTablePercentage());
        product.setDepthPercentage(dto.getDepthPercentage());
        product.setOriginProvenance(dto.getOriginProvenance());
        product.setStockStatus(dto.getStockStatus());

        // 3. Spiritual Idols
        product.setSubjectDeityName(dto.getSubjectDeityName());
        product.setGemstoneMaterial(dto.getGemstoneMaterial());
        product.setCarvingStyle(dto.getCarvingStyle());
        product.setQualityDescription(dto.getQualityDescription());
        product.setAsana(dto.getAsana());
        product.setMudra(dto.getMudra());
        product.setAyudha(dto.getAyudha());
        product.setVahana(dto.getVahana());
        product.setArtistName(dto.getArtistName());
        product.setHistoricalContext(dto.getHistoricalContext());
        product.setCarvingTechnique(dto.getCarvingTechnique());

        // 4. Materials & Roughs
        product.setLotNumber(dto.getLotNumber());
        product.setMineOrigin(dto.getMineOrigin());
        product.setRoughMaterial(dto.getRoughMaterial());
        product.setRoughWeight(dto.getRoughWeight());
        product.setPurchaseDate(dto.getPurchaseDate());
        product.setSupplierCode(dto.getSupplierCode());
        product.setAcquisitionCost(dto.getAcquisitionCost());
        product.setMatrixParentRock(dto.getMatrixParentRock());
        product.setCrystalMorphology(dto.getCrystalMorphology());
        product.setYieldEstimate(dto.getYieldEstimate());
        product.setWastageLog(dto.getWastageLog());
        product.setManufacturingStage(dto.getManufacturingStage());

        // 5. Components
        product.setComponentType(dto.getComponentType());
        product.setMaterial(dto.getMaterial());
        product.setPurity(dto.getPurity());
        product.setQuantityPcs(dto.getQuantityPcs());
        product.setWeightPerPiece(dto.getWeightPerPiece());
        product.setTotalWeight(dto.getTotalWeight());
        product.setReorderPointAlert(dto.getReorderPointAlert());
        product.setBeadStyle(dto.getBeadStyle());
        product.setLayoutPattern(dto.getLayoutPattern());
        product.setVendorInformation(dto.getVendorInformation());
        product.setMinOrderQuantity(dto.getMinOrderQuantity());

        // 6. Sale mode, lots, strands, carvings
        product.setSaleMode(dto.getSaleMode());
        product.setUnitPrice(dto.getUnitPrice());
        product.setPieceCount(dto.getPieceCount());
        product.setLotTotalCaratWeight(dto.getLotTotalCaratWeight());
        product.setAveragePieceWeight(dto.getAveragePieceWeight());
        product.setSizeRange(dto.getSizeRange());
        product.setCalibrated(dto.getCalibrated());
        product.setBeadSizeMm(dto.getBeadSizeMm());
        product.setStrandLengthInches(dto.getStrandLengthInches());
        product.setStrandCount(dto.getStrandCount());
        product.setHeightInches(dto.getHeightInches());
        product.setCraft(dto.getCraft());
        product.setPlainOrStudded(dto.getPlainOrStudded());
        product.setGemGrade(dto.getGemGrade());

        // Metal-rate pricing inputs; metalRateUsed and pricedAt are stamped by ProductService.
        product.setPricingMode(dto.getPricingMode());
        product.setPricingMetal(dto.getPricingMetal());
        product.setPricingPurity(dto.getPricingPurity());
        product.setPricingNetWeightGrams(dto.getPricingNetWeightGrams());
        product.setMakingChargeType(dto.getMakingChargeType());
        product.setMakingChargeValue(dto.getMakingChargeValue());
        product.setWastagePct(dto.getWastagePct());
        product.setStoneValue(dto.getStoneValue());
        product.setOtherCharges(dto.getOtherCharges());

        if (dto.getPriceBreakup() != null) {
            com.jewelry.backend.entity.Product.PriceBreakup pb = new com.jewelry.backend.entity.Product.PriceBreakup();
            pb.setMetal(dto.getPriceBreakup().getMetal());
            pb.setGemstone(dto.getPriceBreakup().getGemstone());
            pb.setMakingCharges(dto.getPriceBreakup().getMakingCharges());
            pb.setTax(dto.getPriceBreakup().getTax());
            pb.setTotal(dto.getPriceBreakup().getTotal());
            pb.setDiscount(dto.getPriceBreakup().getDiscount());
            pb.setGrandTotal(dto.getPriceBreakup().getGrandTotal());
            product.setPriceBreakup(pb);
        }



        if (dto.getCustomizationOptions() != null) {
            product.setCustomizationOptions(dto.getCustomizationOptions().stream().map(optDto -> {
                Product.CustomizationOption opt = new Product.CustomizationOption();
                opt.setType(optDto.getType());
                opt.setName(optDto.getName());
                opt.setPriceModifier(optDto.getPriceModifier());
                return opt;
            }).collect(Collectors.toList()));
        }


        return product;
    }

    public AddressDTO toAddressDTO(Address address) {
        if (address == null) return null;
        AddressDTO dto = new AddressDTO();
        dto.setId(address.getId());
        dto.setFirstName(address.getFirstName());
        dto.setLastName(address.getLastName());
        dto.setStreet(address.getStreet());
        dto.setCity(address.getCity());
        dto.setState(address.getState());
        dto.setZipCode(address.getZipCode());
        dto.setCountry(address.getCountry());
        dto.setPhone(address.getPhone());
        dto.setDefault(address.isDefault());
        return dto;
    }

    public Address toAddressEntity(AddressDTO dto) {
        if (dto == null) return null;
        Address address = new Address();
        address.setFirstName(dto.getFirstName());
        address.setLastName(dto.getLastName());
        address.setStreet(dto.getStreet());
        address.setCity(dto.getCity());
        address.setState(dto.getState());
        address.setZipCode(dto.getZipCode());
        address.setCountry(dto.getCountry());
        address.setPhone(dto.getPhone());
        address.setDefault(dto.isDefault());
        return address;
    }

    // --- Product ---
    public ProductDTO toProductDTO(Product product) {
        if (product == null) return null;
        ProductDTO dto = new ProductDTO();
        dto.setId(product.getId());
        dto.setName(product.getName());
        dto.setDescription(product.getDescription());
        dto.setPrice(product.getPrice());
        dto.setCategory(product.getCategory());
        dto.setSubCategory(product.getSubCategory());
        dto.setSku(product.getSku());
        dto.setIsVerified(product.getIsVerified());
        dto.setStock(product.getStock());
        dto.setVideoUrl(product.getVideoUrl());
        dto.setFeatured(Boolean.TRUE.equals(product.getFeatured()));
        // Null means published (rows older than the column). internalNotes, cost
        // price and every other business-internal field (supplier, acquisition
        // cost, consignment terms, location, ERP code, reorder alerts, ...) are
        // deliberately NOT copied here: this mapper also builds cart, wishlist and
        // order responses, and the storefront was listing them under
        // "Additional Specifications". ProductController.withStaffFields adds
        // them for staff callers of the product endpoints.
        dto.setPublished(!Boolean.FALSE.equals(product.getPublished()));
        boolean madeToOrder = Boolean.TRUE.equals(product.getMadeToOrder());
        dto.setMadeToOrder(madeToOrder);
        dto.setLeadTimeDays(madeToOrder ? com.jewelry.backend.service.ProductRulesService.makingDays(product) : null);
        dto.setReturnable(!Boolean.FALSE.equals(product.getReturnable()) && !madeToOrder);

        dto.setSeoTitle(product.getSeoTitle());
        dto.setSeoDescription(product.getSeoDescription());
        dto.setOgImage(product.getOgImage());

        dto.setSeoQualifiers(product.getSeoQualifiers() != null ? new java.util.ArrayList<>(product.getSeoQualifiers()) : null);
        dto.setOccasionKeywords(product.getOccasionKeywords() != null ? new java.util.ArrayList<>(product.getOccasionKeywords()) : null);

        dto.setImages(product.getImages() != null ? new java.util.ArrayList<>(product.getImages()) : null);
        dto.setSpecifications(product.getSpecifications() != null ? new java.util.HashMap<>(product.getSpecifications()) : null);
        dto.setOccasions(product.getOccasions() != null ? new java.util.ArrayList<>(product.getOccasions()) : null);
        dto.setStyles(product.getStyles() != null ? new java.util.ArrayList<>(product.getStyles()) : null);

        // 1. Finished Jewelry
        dto.setGrossWeight(product.getGrossWeight());
        dto.setTotalCaratWeight(product.getTotalCaratWeight());
        dto.setDimensions(product.getDimensions());
        dto.setHsnCode(product.getHsnCode());
        dto.setHuid(product.getHuid());
        dto.setBisHallmark(product.getBisHallmark());
        dto.setHallmarkingDate(product.getHallmarkingDate());
        dto.setDesignStyle(product.getDesignStyle());
        dto.setMetalColor(product.getMetalColor());
        dto.setManufacturingTerminology(product.getManufacturingTerminology());
        dto.setStoneDetailIds(product.getStoneDetailIds() != null ? new java.util.ArrayList<>(product.getStoneDetailIds()) : null);

        if (product.getMetalDetails() != null) {
            MetalDetailDTO metalDetailDTO = new MetalDetailDTO();
            metalDetailDTO.setId(product.getMetalDetails().getId());
            metalDetailDTO.setMetalType(product.getMetalDetails().getMetalType());
            metalDetailDTO.setMetalPurity(product.getMetalDetails().getMetalPurity());
            metalDetailDTO.setNetWeight(product.getMetalDetails().getNetWeight());
            dto.setMetalDetails(metalDetailDTO);
        }

        if (product.getStoneDetails() != null) {
            dto.setStoneDetails(product.getStoneDetails().stream().map(stone -> {
                StoneDetailDTO stoneDto = new StoneDetailDTO();
                stoneDto.setId(stone.getId());
                stoneDto.setStoneType(stone.getStoneType());
                stoneDto.setShape(stone.getShape());
                stoneDto.setPieceCount(stone.getPieceCount());
                stoneDto.setTotalCaratWeight(stone.getTotalCaratWeight());
                stoneDto.setSettingType(stone.getSettingType());
                stoneDto.setCaratWeight(stone.getCaratWeight());
                stoneDto.setClarity(stone.getClarity());
                stoneDto.setColour(stone.getColour());
                stoneDto.setCut(stone.getCut());
                stoneDto.setCertificateLab(stone.getCertificateLab());
                stoneDto.setCertificateNumber(stone.getCertificateNumber());
                stoneDto.setRatePerCarat(stone.getRatePerCarat());
                stoneDto.setOrigin(stone.getOrigin());
                stoneDto.setTreatment(stone.getTreatment());
                stoneDto.setPosition(stone.getPosition());
                return stoneDto;
            }).collect(Collectors.toList()));
        }

        // 2. Loose Gemstones
        dto.setStoneSku(product.getStoneSku());
        dto.setSpecies(product.getSpecies());
        dto.setVariety(product.getVariety());
        dto.setShape(product.getShape());
        dto.setCut(product.getCut());
        dto.setCaratWeight(product.getCaratWeight());
        dto.setColorHue(product.getColorHue());
        dto.setColorTone(product.getColorTone());
        dto.setColorSaturation(product.getColorSaturation());
        dto.setColorTradeTerm(product.getColorTradeTerm());
        dto.setClarity(product.getClarity());
        dto.setMeasurements(product.getMeasurements());
        dto.setTreatmentStatus(product.getTreatmentStatus());
        dto.setLabReportNumber(product.getLabReportNumber());
        dto.setCertificateLab(product.getCertificateLab());
        dto.setCertificateImage(product.getCertificateImage());
        dto.setPolish(product.getPolish());
        dto.setSymmetry(product.getSymmetry());
        dto.setFluorescence(product.getFluorescence());
        dto.setGirdle(product.getGirdle());
        dto.setCulet(product.getCulet());
        dto.setTablePercentage(product.getTablePercentage());
        dto.setDepthPercentage(product.getDepthPercentage());
        dto.setOriginProvenance(product.getOriginProvenance());

        // 3. Spiritual Idols
        dto.setSubjectDeityName(product.getSubjectDeityName());
        dto.setGemstoneMaterial(product.getGemstoneMaterial());
        dto.setCarvingStyle(product.getCarvingStyle());
        dto.setQualityDescription(product.getQualityDescription());
        dto.setAsana(product.getAsana());
        dto.setMudra(product.getMudra());
        dto.setAyudha(product.getAyudha());
        dto.setVahana(product.getVahana());
        dto.setArtistName(product.getArtistName());
        dto.setHistoricalContext(product.getHistoricalContext());
        dto.setCarvingTechnique(product.getCarvingTechnique());

        // 4. Materials & Roughs
        dto.setLotNumber(product.getLotNumber());
        dto.setMineOrigin(product.getMineOrigin());
        dto.setRoughMaterial(product.getRoughMaterial());
        dto.setRoughWeight(product.getRoughWeight());
        dto.setMatrixParentRock(product.getMatrixParentRock());
        dto.setCrystalMorphology(product.getCrystalMorphology());

        // 5. Components
        dto.setComponentType(product.getComponentType());
        dto.setMaterial(product.getMaterial());
        dto.setPurity(product.getPurity());
        dto.setQuantityPcs(product.getQuantityPcs());
        dto.setWeightPerPiece(product.getWeightPerPiece());
        dto.setTotalWeight(product.getTotalWeight());
        dto.setBeadStyle(product.getBeadStyle());
        dto.setLayoutPattern(product.getLayoutPattern());

        // 6. Sale mode, lots, strands, carvings. Rows created before the column
        // existed have a null saleMode; the contract default is PER_PIECE.
        dto.setSaleMode(product.getSaleMode() != null ? product.getSaleMode() : "PER_PIECE");
        dto.setUnitPrice(product.getUnitPrice());
        dto.setPieceCount(product.getPieceCount());
        dto.setLotTotalCaratWeight(product.getLotTotalCaratWeight());
        dto.setAveragePieceWeight(product.getAveragePieceWeight());
        dto.setSizeRange(product.getSizeRange());
        dto.setCalibrated(product.getCalibrated());
        dto.setBeadSizeMm(product.getBeadSizeMm());
        dto.setStrandLengthInches(product.getStrandLengthInches());
        dto.setStrandCount(product.getStrandCount());
        dto.setHeightInches(product.getHeightInches());
        dto.setCraft(product.getCraft());
        dto.setPlainOrStudded(product.getPlainOrStudded());
        dto.setGemGrade(product.getGemGrade());

        dto.setPricingMode(product.getPricingMode() == null ? "FIXED" : product.getPricingMode());
        dto.setPricingMetal(product.getPricingMetal());
        dto.setPricingPurity(product.getPricingPurity());
        dto.setPricingNetWeightGrams(product.getPricingNetWeightGrams());
        dto.setMakingChargeType(product.getMakingChargeType());
        dto.setMakingChargeValue(product.getMakingChargeValue());
        dto.setWastagePct(product.getWastagePct());
        dto.setStoneValue(product.getStoneValue());
        dto.setOtherCharges(product.getOtherCharges());
        dto.setMetalRateUsed(product.getMetalRateUsed());
        dto.setPricedAt(product.getPricedAt());
        dto.setPriceBreakdown(com.jewelry.backend.pricing.ProductPricing.stored(product));

        if (product.getPriceBreakup() != null) {
            com.jewelry.backend.dto.ProductDTO.PriceBreakupDTO pb = new com.jewelry.backend.dto.ProductDTO.PriceBreakupDTO();
            pb.setMetal(product.getPriceBreakup().getMetal());
            pb.setGemstone(product.getPriceBreakup().getGemstone());
            pb.setMakingCharges(product.getPriceBreakup().getMakingCharges());
            pb.setTax(product.getPriceBreakup().getTax());
            pb.setTotal(product.getPriceBreakup().getTotal());
            pb.setDiscount(product.getPriceBreakup().getDiscount());
            pb.setGrandTotal(product.getPriceBreakup().getGrandTotal());
            dto.setPriceBreakup(pb);
        }



        if (product.getCustomizationOptions() != null) {
            dto.setCustomizationOptions(product.getCustomizationOptions().stream().map(opt -> {
                ProductDTO.CustomizationOptionDTO optDto = new ProductDTO.CustomizationOptionDTO();
                optDto.setType(opt.getType());
                optDto.setName(opt.getName());
                optDto.setPriceModifier(opt.getPriceModifier());
                return optDto;
            }).collect(Collectors.toList()));
        }


        return dto;
    }

    // --- Cart ---
    public CartDTO toCartDTO(Cart cart) {
        if (cart == null) return null;
        CartDTO dto = new CartDTO();
        dto.setId(cart.getId());
        dto.setSubtotal(cart.getSubtotal());
        dto.setTax(cart.getTax());
        dto.setShipping(cart.getShipping());
        dto.setTotal(cart.getTotal());
        dto.setDiscount(cart.getDiscount());
        dto.setAppliedCoupon(cart.getAppliedCoupon());
        dto.setAppliedGiftCard(cart.getAppliedGiftCard());
        java.math.BigDecimal giftCardAmount = cart.getGiftCardAmount() == null
                ? java.math.BigDecimal.ZERO : cart.getGiftCardAmount();
        dto.setGiftCardAmount(giftCardAmount);
        java.math.BigDecimal treasureAmount = cart.getTreasureAmount() == null
                ? java.math.BigDecimal.ZERO : cart.getTreasureAmount();
        dto.setAppliedTreasureAccountId(cart.getAppliedTreasureAccountId());
        dto.setTreasureAmount(treasureAmount);
        dto.setLoyaltyPointsRedeemed(cart.getLoyaltyPointsRedeemed() == null ? 0 : cart.getLoyaltyPointsRedeemed());
        dto.setLoyaltyDiscount(cart.getLoyaltyDiscount() == null ? java.math.BigDecimal.ZERO : cart.getLoyaltyDiscount());
        dto.setTotalBeforeGiftCard((cart.getTotal() == null ? java.math.BigDecimal.ZERO : cart.getTotal())
                .add(giftCardAmount).add(treasureAmount));
        dto.setGiftWrap(cart.isGiftWrap());

        if (cart.getItems() != null) {
            dto.setItems(cart.getItems().stream().map(this::toCartItemDTO).collect(Collectors.toList()));
        }
        if (cart.getWishlist() != null) {
             dto.setWishlist(cart.getWishlist().stream().map(this::toProductDTO).collect(Collectors.toList()));
        }
        return dto;
    }

    public CartItemDTO toCartItemDTO(CartItem item) {
        if (item == null) return null;
        CartItemDTO dto = new CartItemDTO();
        dto.setId(item.getId());
        dto.setProduct(toProductDTO(item.getProduct()));
        dto.setQuantity(item.getQuantity());
        // Price field in CartItemDTO? CartItem entity doesn't have price field explicitly in snippet I saw?
        // Wait, CartItem snippet didn't show price. But CartItemDTO has it.
        // Assuming price is calculated or product price.
        // CartItem snippet has quantity. It doesn't have price.
        // I will use product price * quantity or just product price.
        // Usually CartItem has unit price at purchase time, but CartItem entity snippet didn't show it.
        // Let's use product price.
        if (item.getProduct() != null) {
            dto.setPrice(item.getProduct().getPrice());
        }

        if (item.getOptions() != null) {
             Map<String, Object> optionsMap = new HashMap<>();
             optionsMap.put("metal", item.getOptions().getMetal());
             optionsMap.put("diamond", item.getOptions().getDiamond());
             optionsMap.put("stoneId", item.getOptions().getStoneId());
             optionsMap.put("stoneName", item.getOptions().getStoneName());
             optionsMap.put("customization", item.getOptions().getCustomization());
             dto.setOptions(optionsMap);
        }
        return dto;
    }

    // --- Order ---
    public OrderDTO toOrderDTO(Order order) {
        return toOrderDTO(order, null);
    }

    /**
     * Maps a page of orders with three queries in all for their returns,
     * invoices and ERP state, instead of three per order.
     */
    public org.springframework.data.domain.Page<OrderDTO> toOrderDTOs(org.springframework.data.domain.Page<Order> orders) {
        java.util.List<UUID> ids = orders.getContent().stream()
                .map(Order::getId).filter(java.util.Objects::nonNull).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return orders.map(this::toOrderDTO);
        }
        OrderLinks links = new OrderLinks();
        for (ReturnRequest r : returnRequestRepository.findByOrderIdInOrderByCreatedAtDesc(ids)) {
            links.returns.computeIfAbsent(r.getOrder().getId(), k -> new java.util.ArrayList<>()).add(r.getRmaNumber());
        }
        for (com.jewelry.backend.entity.Invoice invoice : invoiceRepository.findByOrderIdIn(ids)) {
            links.invoices.put(invoice.getOrder().getId(), invoice);
        }
        for (ErpSyncEvent event : erpSyncEventRepository.findByOrderIdInAndEventType(ids, ErpSyncEvent.TYPE_SALE)) {
            links.erpSales.put(event.getOrder().getId(), event);
        }
        return orders.map(order -> toOrderDTO(order, links));
    }

    /** Returns, invoices and ERP sale events of a page of orders, keyed by order id. */
    private static final class OrderLinks {
        final Map<UUID, java.util.List<String>> returns = new HashMap<>();
        final Map<UUID, com.jewelry.backend.entity.Invoice> invoices = new HashMap<>();
        final Map<UUID, ErpSyncEvent> erpSales = new HashMap<>();
    }

    private OrderDTO toOrderDTO(Order order, OrderLinks links) {
        if (order == null) return null;
        OrderDTO dto = new OrderDTO();
        dto.setId(order.getId());
        dto.setOrderNumber(order.getOrderNumber());
        dto.setTotal(order.getTotal());
        dto.setStatus(order.getStatus());
        dto.setEstimatedDelivery(order.getEstimatedDelivery());
        dto.setTrackingNumber(order.getTrackingNumber());
        dto.setPaymentMethod(order.getPaymentMethod());
        dto.setShippingMethod(order.getShippingMethod());
        dto.setRazorpayOrderId(order.getRazorpayOrderId());
        dto.setChannel(order.getChannel());
        dto.setPaymentReference(order.getPaymentReference());
        dto.setCounterStoreId(order.getCounterStoreId());
        dto.setDispatchBy(order.getDispatchBy());

        if (order.getItems() != null) {
            dto.setItems(order.getItems().stream().map(this::toOrderItemDTO).collect(Collectors.toList()));
        }

        try {
            if (order.getShippingAddress() != null) {
                dto.setShippingAddress(objectMapper.readValue(order.getShippingAddress(), AddressDTO.class));
            }
            if (order.getBillingAddress() != null) {
                dto.setBillingAddress(objectMapper.readValue(order.getBillingAddress(), AddressDTO.class));
            }
        } catch (JsonProcessingException e) {
            java.util.logging.Logger.getLogger(EntityMapper.class.getName()).warning(
                    "Order " + order.getOrderNumber() + " has an unreadable address: " + e.getOriginalMessage());
        }

        dto.setSubtotal(order.getSubtotal());
        dto.setTax(order.getTax());
        dto.setShipping(order.getShipping());
        dto.setDiscount(order.getDiscount());
        dto.setAppliedCoupon(order.getAppliedCoupon());
        dto.setAppliedGiftCard(order.getAppliedGiftCard());
        dto.setGiftCardAmount(order.getGiftCardAmount() == null
                ? java.math.BigDecimal.ZERO : order.getGiftCardAmount());
        dto.setAppliedTreasureAccountId(order.getAppliedTreasureAccountId());
        dto.setTreasureAmount(order.getTreasureAmount() == null ? java.math.BigDecimal.ZERO : order.getTreasureAmount());
        dto.setLoyaltyPointsRedeemed(order.getLoyaltyPointsRedeemed() == null ? 0 : order.getLoyaltyPointsRedeemed());
        dto.setLoyaltyDiscount(order.getLoyaltyDiscount() == null ? java.math.BigDecimal.ZERO : order.getLoyaltyDiscount());
        dto.setInternalNotes(order.getInternalNotes());

        // Admin order flow: who to contact, what the admin may do next, and
        // timestamps for the status timeline.
        if (order.getUser() != null) {
            dto.setCustomerEmail(order.getUser().getEmail());
            String first = order.getUser().getFirstName() == null ? "" : order.getUser().getFirstName().trim();
            String last = order.getUser().getLastName() == null ? "" : order.getUser().getLastName().trim();
            String name = (first + " " + last).trim();
            dto.setCustomerName(name.isEmpty() ? null : name);
        }
        dto.setNextStatuses(com.jewelry.backend.service.OrderService.nextStatuses(order.getStatus()));
        dto.setCreatedAt(order.getCreatedAt());
        dto.setUpdatedAt(order.getUpdatedAt());

        // Tax identifiers, refund bookkeeping, invoice and ERP outbox state.
        dto.setBuyerGstin(order.getBuyerGstin());
        dto.setBuyerPan(order.getBuyerPan());
        dto.setRazorpayRefundId(order.getRazorpayRefundId());
        dto.setRefundedAmount(order.getRefundedAmount());
        dto.setDeliveredAt(order.getDeliveredAt());
        if (order.getRfq() != null) {
            dto.setRfqId(order.getRfq().getId());
            dto.setRfqNumber(order.getRfq().getRfqNumber());
        }
        if (order.getId() != null && links != null) {
            dto.setReturnNumbers(links.returns.getOrDefault(order.getId(), java.util.List.of()));
            com.jewelry.backend.entity.Invoice invoice = links.invoices.get(order.getId());
            if (invoice != null) {
                dto.setInvoiceNumber(invoice.getInvoiceNumber());
                dto.setInvoiceDate(invoice.getInvoiceDate());
            }
            ErpSyncEvent event = links.erpSales.get(order.getId());
            if (event != null) {
                dto.setErpSyncStatus(event.getStatus());
                dto.setErpReference(event.getErpReference());
                dto.setErpLastError(event.getLastError());
            }
        } else if (order.getId() != null) {
            dto.setReturnNumbers(returnRequestRepository.findByOrderIdOrderByCreatedAtDesc(order.getId())
                    .stream().map(ReturnRequest::getRmaNumber).collect(Collectors.toList()));
            invoiceRepository.findByOrderId(order.getId()).ifPresent(invoice -> {
                dto.setInvoiceNumber(invoice.getInvoiceNumber());
                dto.setInvoiceDate(invoice.getInvoiceDate());
            });
            erpSyncEventRepository.findByOrderIdAndEventType(order.getId(), ErpSyncEvent.TYPE_SALE)
                    .ifPresent(event -> {
                        dto.setErpSyncStatus(event.getStatus());
                        dto.setErpReference(event.getErpReference());
                        dto.setErpLastError(event.getLastError());
                    });
        }

        return dto;
    }

    public OrderItemDTO toOrderItemDTO(OrderItem item) {
        if (item == null) return null;
        OrderItemDTO dto = new OrderItemDTO();
        dto.setId(item.getId());
        dto.setProduct(toProductDTO(item.getProduct()));
        dto.setDescription(item.getDescription() != null && !item.getDescription().isBlank()
                ? item.getDescription()
                : (item.getProduct() == null ? null : item.getProduct().getName()));
        dto.setQuantity(item.getQuantity());
        dto.setPrice(item.getPrice());
        dto.setMakingDays(item.getMakingDays() != null && item.getMakingDays() > 0 ? item.getMakingDays() : null);

        // OrderItem also has embedded options.
        // Need to check OrderItem entity again if it has same structure.
        // Assuming it has getOptions() returning CartItem.CartItemOptions (as seen in snippet)
        if (item.getOptions() != null) {
             Map<String, Object> optionsMap = new HashMap<>();
             optionsMap.put("metal", item.getOptions().getMetal());
             optionsMap.put("diamond", item.getOptions().getDiamond());
             optionsMap.put("stoneId", item.getOptions().getStoneId());
             optionsMap.put("stoneName", item.getOptions().getStoneName());
             optionsMap.put("customization", item.getOptions().getCustomization());
             dto.setOptions(optionsMap);
        }
        return dto;
    }

    // --- Store ---
    public StoreDTO toStoreDTO(Store store) {
        if (store == null) return null;
        StoreDTO dto = new StoreDTO();
        dto.setId(store.getId());
        dto.setName(store.getName());
        dto.setAddress(store.getAddress());
        dto.setPhone(store.getPhone());
        dto.setHours(store.getHours());
        dto.setLat(store.getLat());
        dto.setLng(store.getLng());
        return dto;
    }

    // --- RFQ ---
    public RFQRequestDTO toRFQRequestDTO(RFQ rfq) {
        if (rfq == null) return null;
        RFQRequestDTO dto = new RFQRequestDTO();
        dto.setId(rfq.getId());
        dto.setRfqNumber(rfq.getRfqNumber());
        dto.setUserId(rfq.getUserId() != null ? rfq.getUserId().toString() : null);
        dto.setEmail(rfq.getEmail());
        dto.setCompanyName(rfq.getCompanyName());
        dto.setEstimatedBudget(rfq.getEstimatedBudget());
        dto.setDeliveryTimeline(rfq.getDeliveryTimeline());
        dto.setAdditionalNotes(rfq.getAdditionalNotes());
        dto.setStatus(rfq.getStatus());
        dto.setExpiresAt(rfq.getExpiresAt());

        if (rfq.getItems() != null) {
            dto.setItems(rfq.getItems().stream().map(item -> {
                RFQItemDTO itemDto = new RFQItemDTO();
                itemDto.setProductId(item.getProductId());
                itemDto.setQuantity(item.getQuantity());
                itemDto.setTargetPrice(item.getTargetPrice());
                itemDto.setDescription(item.getDescription());
                return itemDto;
            }).collect(Collectors.toList()));
        }

        if (rfq.getQuotes() != null) {
            dto.setQuotes(rfq.getQuotes().stream().map(this::toRFQQuoteDTO).collect(Collectors.toList()));
        }
        dto.setCreatedAt(rfq.getCreatedAt());
        if (rfq.getId() != null) {
            java.util.List<Order> orders = orderRepository.findByRfqIdOrderByCreatedAtDesc(rfq.getId());
            if (!orders.isEmpty()) {
                Order order = orders.get(0);
                dto.setOrderId(order.getId());
                dto.setOrderNumber(order.getOrderNumber());
                dto.setOrderStatus(order.getStatus());
            }
        }
        return dto;
    }

    public RFQQuoteDTO toRFQQuoteDTO(RFQQuote quote) {
        if (quote == null) return null;
        RFQQuoteDTO dto = new RFQQuoteDTO();
        dto.setPrice(quote.getQuoteAmount());
        dto.setValidUntil(quote.getValidUntil());
        dto.setNotes(quote.getNotes());
        dto.setStatus(quote.isAccepted() ? "ACCEPTED" : "QUOTED");
        return dto;
    }

    public RFQ toRFQEntity(RFQRequestDTO dto) {
        if (dto == null) return null;
        RFQ rfq = new RFQ();
        rfq.setId(dto.getId());
        rfq.setRfqNumber(dto.getRfqNumber());
        // User handled by service
        rfq.setEmail(dto.getEmail());
        rfq.setCompanyName(dto.getCompanyName());
        rfq.setEstimatedBudget(dto.getEstimatedBudget());
        rfq.setDeliveryTimeline(dto.getDeliveryTimeline());
        rfq.setAdditionalNotes(dto.getAdditionalNotes());
        rfq.setStatus(dto.getStatus());
        rfq.setExpiresAt(dto.getExpiresAt());

        if (dto.getItems() != null) {
            rfq.setItems(dto.getItems().stream().map(itemDto -> {
                RFQItem item = new RFQItem();
                item.setProductId(itemDto.getProductId());
                item.setQuantity(itemDto.getQuantity());
                item.setTargetPrice(itemDto.getTargetPrice());
                item.setDescription(itemDto.getDescription());
                item.setRfq(rfq);
                return item;
            }).collect(Collectors.toList()));
        }
        return rfq;
    }

    // --- Treasure ---
    public TreasureChestAccountDTO toTreasureChestAccountDTO(TreasureChestAccount account) {
        if (account == null) return null;
        TreasureChestAccountDTO dto = new TreasureChestAccountDTO();
        dto.setId(account.getId());
        dto.setPlanName(account.getPlanName());
        dto.setInstallmentAmount(account.getInstallmentAmount());
        dto.setInstallmentsPaid(account.getInstallmentsPaid());
        dto.setTotalInstallments(account.getTotalInstallments());
        dto.setBalance(account.getCurrentBalance());
        dto.setStatus(account.getStatus());
        dto.setStartDate(account.getStartDate());
        dto.setNextDueDate(account.getNextDueDate());
        dto.setBonusAmount(com.jewelry.backend.service.TreasurePlanService.bonusAmount(account));
        dto.setMaturityAmount(com.jewelry.backend.service.TreasurePlanService.maturityAmount(account));
        dto.setClosedAt(account.getClosedAt());
        dto.setSettlementAmount(account.getSettlementAmount());
        dto.setSettlementMode(account.getSettlementMode());
        dto.setSettlementReference(account.getSettlementReference());
        dto.setSettlementNote(account.getSettlementNote());
        return dto;
    }

    // --- Certificate ---
    public CertificateDetailDTO toCertificateDetailDTO(Certificate cert) {
        if (cert == null) return null;
        CertificateDetailDTO dto = new CertificateDetailDTO();
        dto.setId(cert.getId());
        dto.setReportNumber(cert.getReportNumber());
        dto.setLab(cert.getLab());
        dto.setDateIssued(cert.getDateIssued());
        dto.setProductName(cert.getProductName());
        dto.setCarat(cert.getCarat());
        dto.setColor(cert.getColor());
        dto.setClarity(cert.getClarity());
        dto.setCut(cert.getCut());
        dto.setShape(cert.getShape());
        dto.setImageUrl(cert.getImageUrl());
        return dto;
    }

    // --- Email ---
    public EmailNotificationDTO toEmailNotificationDTO(EmailNotification email) {
        if (email == null) return null;
        EmailNotificationDTO dto = new EmailNotificationDTO();
        dto.setId(email.getId());
        dto.setType(email.getType());
        dto.setEmail(email.getEmail());
        dto.setSubject(email.getSubject());
        dto.setTemplateName(email.getTemplateName());
        dto.setData(email.getData());
        dto.setSentAt(email.getSentAt());
        dto.setStatus(email.getStatus());
        return dto;
    }

    public EmailNotification toEmailNotificationEntity(EmailNotificationDTO dto) {
        if (dto == null) return null;
        EmailNotification entity = new EmailNotification();
        entity.setType(dto.getType());
        entity.setEmail(dto.getEmail());
        entity.setSubject(dto.getSubject());
        entity.setTemplateName(dto.getTemplateName());
        entity.setData(dto.getData());
        return entity;
    }

    // --- Category ---

    public Category toCategoryEntity(CategoryDTO dto) {
        if (dto == null) return null;
        Category category = new Category();
        category.setId(dto.getId());
        category.setName(dto.getName());
        category.setDisplayName(dto.getDisplayName());
        category.setImage(dto.getImage());
        category.setActive(dto.isActive());
        category.setItemType(dto.getItemType());
        category.setShowJewelryFields(dto.isShowJewelryFields());
        category.setShowGemstoneFields(dto.isShowGemstoneFields());
        category.setShowComponentFields(dto.isShowComponentFields());
        category.setShowIdolFields(dto.isShowIdolFields());
        category.setShowRoughFields(dto.isShowRoughFields());
        return category;
    }

    public CategoryDTO toCategoryDTO(Category category) {
        if (category == null) return null;
        CategoryDTO dto = new CategoryDTO();
        dto.setId(category.getId());
        dto.setName(category.getName());
        dto.setDisplayName(category.getDisplayName());
        dto.setImage(category.getImage());
        dto.setActive(category.isActive());
        // Expose the effective item type (own or inherited) and derive the legacy
        // section flags from it; fall back to the stored flags when no ancestor
        // declares a type.
        String itemType = category.getEffectiveItemType();
        dto.setItemType(itemType);
        if (itemType != null) {
            dto.setShowJewelryFields("JEWELLERY".equals(itemType) || "SET".equals(itemType));
            dto.setShowGemstoneFields("LOOSE_GEMSTONE".equals(itemType) || "GEMSTONE_LOT".equals(itemType));
            dto.setShowRoughFields("ROUGH".equals(itemType));
            dto.setShowIdolFields("IDOL_CARVING".equals(itemType));
            dto.setShowComponentFields("STRAND_BEADS".equals(itemType) || "COMPONENT".equals(itemType));
        } else {
            dto.setShowJewelryFields(category.isShowJewelryFields());
            dto.setShowGemstoneFields(category.isShowGemstoneFields());
            dto.setShowComponentFields(category.isShowComponentFields());
            dto.setShowIdolFields(category.isShowIdolFields());
            dto.setShowRoughFields(category.isShowRoughFields());
        }
        if (category.getParent() != null) {
            dto.setParentId(category.getParent().getId());
        }
        if (category.getSubcategories() != null) {
            dto.setSubcategories(category.getSubcategories().stream()
                    .map(this::toCategoryDTO)
                    .collect(Collectors.toList()));
        }
        return dto;
    }

    // --- Review ---
    public ReviewDTO toReviewDTO(Review review) {
        if (review == null) return null;
        ReviewDTO dto = new ReviewDTO();
        dto.setId(review.getId());
        dto.setRating(review.getRating());
        dto.setComment(review.getComment());
        if (review.getProduct() != null) {
            dto.setProductId(review.getProduct().getId());
        }
        if (review.getUser() != null) {
            dto.setUserId(review.getUser().getId());
            dto.setUserName(review.getUser().getFirstName() + " " + review.getUser().getLastName());
        }
        dto.setCreatedAt(review.getCreatedAt());
        return dto;
    }
}
