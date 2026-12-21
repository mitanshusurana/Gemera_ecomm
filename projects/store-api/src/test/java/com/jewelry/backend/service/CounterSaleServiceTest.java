package com.jewelry.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jewelry.backend.dto.CounterSaleRequest;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.entity.Order;
import com.jewelry.backend.entity.OrderItem;
import com.jewelry.backend.entity.Product;
import com.jewelry.backend.repository.AuditLogRepository;
import com.jewelry.backend.repository.OrderItemRepository;
import com.jewelry.backend.repository.OrderRepository;
import com.jewelry.backend.repository.ProductRepository;
import com.jewelry.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Counter sales: totals, the statutory limits, stock, and what kind of order
 * comes out. Repositories and the tax rate are mocked; no Spring context.
 */
class CounterSaleServiceTest {

    private CounterSaleService service;
    private ProductRepository productRepository;
    private OrderRepository orderRepository;
    private InvoiceService invoiceService;
    private LoyaltyService loyaltyService;

    @BeforeEach
    void setUp() {
        productRepository = mock(ProductRepository.class);
        orderRepository = mock(OrderRepository.class);
        invoiceService = mock(InvoiceService.class);
        loyaltyService = mock(LoyaltyService.class);
        UserRepository userRepository = mock(UserRepository.class);
        CartService cartService = mock(CartService.class);

        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(cartService.taxRateFor(any())).thenReturn(new BigDecimal("0.03")); // any() also matches the null product of a custom piece

        service = new CounterSaleService();
        service.orderRepository = orderRepository;
        service.orderItemRepository = mock(OrderItemRepository.class);
        service.productRepository = productRepository;
        service.userRepository = userRepository;
        service.auditLogRepository = mock(AuditLogRepository.class);
        service.cartService = cartService;
        service.invoiceService = invoiceService;
        service.loyaltyService = loyaltyService;
        service.objectMapper = new ObjectMapper();
    }

    private Product product(String price, Integer stock) {
        Product p = new Product();
        p.setId(UUID.randomUUID());
        p.setName("Ruby 2 ct");
        p.setPrice(new BigDecimal(price));
        p.setStock(stock);
        when(productRepository.findByIdWithPessimisticWrite(p.getId())).thenReturn(Optional.of(p));
        when(productRepository.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    private static CounterSaleRequest request(Product product, int quantity, String mode) {
        CounterSaleRequest.Line line = new CounterSaleRequest.Line();
        line.setProductId(product.getId());
        line.setQuantity(quantity);
        CounterSaleRequest request = new CounterSaleRequest();
        request.setCustomerName("Farah Khan");
        request.setCustomerPhone("+91 90000 00010");
        request.setLines(List.of(line));
        request.setPaymentMode(mode);
        return request;
    }

    @Test
    void aCashSaleIsADeliveredCounterOrderWithTaxAndLessStock() {
        Product ruby = product("10000", 2);

        Order order = service.create(request(ruby, 1, "cash"), "staff@example.test");

        assertThat(order.getStatus()).isEqualTo("DELIVERED");
        assertThat(order.getDeliveredAt()).isNotNull();
        assertThat(order.getChannel()).isEqualTo("COUNTER");
        assertThat(order.getPaymentMethod()).isEqualTo("CASH");
        assertThat(order.getUser()).as("no account is created for a walk-in customer").isNull();
        assertThat(order.getSubtotal()).isEqualByComparingTo("10000.00");
        assertThat(order.getTax()).isEqualByComparingTo("300.00");
        assertThat(order.getShipping()).isEqualByComparingTo("0");
        assertThat(order.getTotal()).isEqualByComparingTo("10300.00");
        assertThat(order.getDispatchBy()).isNull();
        assertThat(order.getBillingAddress()).contains("Farah").contains("9000000010");
        assertThat(order.getItems()).hasSize(1);
        OrderItem item = order.getItems().get(0);
        assertThat(item.getPrice()).isEqualByComparingTo("10000.00");
        assertThat(item.getMakingDays()).isNull();
        assertThat(ruby.getStock()).isEqualTo(1);
        verify(invoiceService).issueAfterCommit(order);
        verify(loyaltyService).earnForOrder(order);
        verify(service.auditLogRepository).save(any(AuditLog.class));
    }

    @Test
    void aDiscountAndAPriceOverrideFeedTheTotal() {
        Product ruby = product("10000", 5);
        CounterSaleRequest request = request(ruby, 2, "UPI");
        request.getLines().get(0).setUnitPrice(new BigDecimal("9000"));
        request.setDiscount(new BigDecimal("1000"));
        request.setPaymentReference(" 412345678901 ");

        CounterSaleService.Quote quote = service.quote(request);
        assertThat(quote.subtotal()).isEqualByComparingTo("18000.00");
        assertThat(quote.tax()).isEqualByComparingTo("510.00"); // 3% of 17,000
        assertThat(quote.total()).isEqualByComparingTo("17510.00");
        assertThat(quote.panRequired()).isFalse();
        assertThat(quote.cashAllowed()).isTrue();
        assertThat(ruby.getStock()).as("a quote does not touch stock").isEqualTo(5);

        Order order = service.create(request, "staff@example.test");
        assertThat(order.getTotal()).isEqualByComparingTo("17510.00");
        assertThat(order.getDiscount()).isEqualByComparingTo("1000.00");
        assertThat(order.getPaymentReference()).isEqualTo("412345678901");
        assertThat(ruby.getStock()).isEqualTo(3);
    }

    @Test
    void aMadeToOrderPieceStaysPaidUntilTheWorkshopFinishes() {
        Product ring = product("50000", null);
        ring.setMadeToOrder(true);
        ring.setLeadTimeDays(21);

        Order order = service.create(request(ring, 1, "CARD"), "staff@example.test");

        assertThat(order.getStatus()).isEqualTo("PAID");
        assertThat(order.getDeliveredAt()).isNull();
        assertThat(order.getDispatchBy()).isEqualTo(LocalDate.now().plusDays(21));
        assertThat(order.getItems().get(0).getMakingDays()).isEqualTo(21);
    }

    @Test
    void fromTwoLakhAPanIsNeededAndCashIsRefused() {
        Product necklace = product("200000", 1);

        assertThat(service.quote(request(necklace, 1, "CASH")).cashAllowed()).isFalse();
        assertThatThrownBy(() -> service.create(request(necklace, 1, "CASH"), "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PAN");

        CounterSaleRequest withPan = request(necklace, 1, "CASH");
        withPan.setBuyerPan("abcde1234f");
        assertThatThrownBy(() -> service.create(withPan, "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("269ST");

        withPan.setPaymentMode("BANK_TRANSFER");
        Order order = service.create(withPan, "staff@example.test");
        assertThat(order.getBuyerPan()).isEqualTo("ABCDE1234F");
    }

    @Test
    void aSaleIsRefusedBeforeAnythingIsSaved() {
        Product ruby = product("10000", 1);

        assertThatThrownBy(() -> service.create(request(ruby, 2, "CASH"), "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("in stock");

        CounterSaleRequest badPhone = request(ruby, 1, "CASH");
        badPhone.setCustomerPhone("12345");
        assertThatThrownBy(() -> service.create(badPhone, "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mobile");

        assertThatThrownBy(() -> service.create(request(ruby, 1, "CHEQUE"), "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("paid");

        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void aSaleAtAStoreTakesFromThatStoresCountAndLeavesTheMainStockAlone() {
        Product ruby = product("10000", 4);
        UUID storeId = UUID.randomUUID();
        StockService stockService = mock(StockService.class);
        when(stockService.storeExists(storeId)).thenReturn(true);
        service.stockService = stockService;

        CounterSaleRequest request = request(ruby, 2, "CASH");
        request.setStoreId(storeId);
        Order order = service.create(request, "staff@example.test");

        assertThat(order.getCounterStoreId()).isEqualTo(storeId);
        assertThat(ruby.getStock()).as("the main stock is untouched").isEqualTo(4);
        verify(stockService).sellFromStore(ruby.getId(), storeId, 2);

        CounterSaleRequest unknown = request(ruby, 1, "CASH");
        unknown.setStoreId(UUID.randomUUID());
        assertThatThrownBy(() -> service.create(unknown, "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("store");
    }

    @Test
    void aCustomPieceIsSoldFromItsDescriptionAndClosesItsEnquiry() {
        com.jewelry.backend.repository.CustomInquiryRepository inquiries =
                mock(com.jewelry.backend.repository.CustomInquiryRepository.class);
        com.jewelry.backend.entity.CustomInquiry inquiry = new com.jewelry.backend.entity.CustomInquiry();
        UUID inquiryId = UUID.randomUUID();
        when(inquiries.findById(inquiryId)).thenReturn(Optional.of(inquiry));
        service.customInquiryRepository = inquiries;

        CounterSaleRequest.Line line = new CounterSaleRequest.Line();
        line.setDescription("  Emerald ring in 18K gold, made to the customer's sketch  ");
        line.setUnitPrice(new BigDecimal("40000"));
        line.setMakingDays(20);
        CounterSaleRequest request = new CounterSaleRequest();
        request.setCustomerName("Farah Khan");
        request.setCustomerPhone("9000000010");
        request.setLines(List.of(line));
        request.setPaymentMode("UPI");
        request.setInquiryId(inquiryId);

        Order order = service.create(request, "staff@example.test");

        OrderItem item = order.getItems().get(0);
        assertThat(item.getProduct()).isNull();
        assertThat(item.getDescription()).isEqualTo("Emerald ring in 18K gold, made to the customer's sketch");
        assertThat(item.getPrice()).isEqualByComparingTo("40000.00");
        assertThat(item.getMakingDays()).isEqualTo(20);
        assertThat(order.getStatus()).as("still to be made").isEqualTo("PAID");
        assertThat(order.getDispatchBy()).isEqualTo(LocalDate.now().plusDays(20));
        assertThat(order.getTotal()).isEqualByComparingTo("41200.00");
        assertThat(inquiry.getStatus()).isEqualTo("CLOSED");
        verify(inquiries).save(inquiry);

        CounterSaleRequest.Line bare = new CounterSaleRequest.Line();
        bare.setUnitPrice(new BigDecimal("100"));
        request.setLines(List.of(bare));
        assertThatThrownBy(() -> service.create(request, "staff@example.test"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Describe");
    }

    @Test
    void phoneNumbersAreReducedToTenDigits() {
        assertThat(CounterSaleService.phoneDigits("+91 90000 00010")).isEqualTo("9000000010");
        assertThat(CounterSaleService.phoneDigits("09000000010")).isEqualTo("9000000010");
        assertThat(CounterSaleService.phoneDigits("9000000010")).isEqualTo("9000000010");
        assertThat(CounterSaleService.phoneDigits("12345")).isNull();
        assertThat(CounterSaleService.phoneDigits("1234567890")).as("mobile numbers start with 6 to 9").isNull();
        assertThat(CounterSaleService.phoneDigits(null)).isNull();
    }
}
