import { Component, OnDestroy, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { Subject, Subscription, of } from 'rxjs';
import { catchError, debounceTime, switchMap } from 'rxjs/operators';
import { ProductService } from '../../services/product.service';
import { StockService } from '../../services/stock.service';
import { AdminOrder, OrderService, saveBlobAs } from '../../services/order.service';
import {
  CounterPaymentMode,
  CounterSaleQuote,
  CounterSaleRequest,
  CounterSaleService,
} from '../../services/counter-sale.service';

interface SaleLine {
  /** Stable key for the list. */
  key: string;
  /** Null for a custom piece, which is sold from its description. */
  productId: string | null;
  /** Days the workshop needs for a custom piece still to be made; 0 when handed over now. */
  makingDays: number;
  name: string;
  sku: string;
  /** What the chosen place holds: the main stock, or the chosen shop's own count. Null when unknown or not counted. */
  stock: number | null;
  /** The product's main stock figure, kept so the line can switch back when the shop is cleared. */
  mainStock: number | null;
  madeToOrder: boolean;
  quantity: number;
  unitPrice: number;
}

/**
 * A sale made in the shop: pick the pieces, see the total with GST, take the
 * payment, record it. The server creates an ordinary order, so the invoice,
 * stock and the books follow as they do for a web order.
 */
@Component({
  selector: 'app-counter-sale',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterModule],
  templateUrl: './counter-sale.component.html',
})
export class CounterSaleComponent implements OnInit, OnDestroy {
  private productService = inject(ProductService);
  private orderService = inject(OrderService);
  private counterSaleService = inject(CounterSaleService);
  private stockService = inject(StockService);

  // Product search
  search = '';
  searching = false;
  searchError = '';
  results: any[] = [];

  /** Shops the pieces can be taken from; '' means the main stock. */
  stores: { id: string; name: string }[] = [];
  storeId = '';

  // A piece made for this customer that is not in the catalogue
  customDescription = '';
  customPrice: number | null = null;
  customMakingDays: number | null = null;
  /** The custom-design enquiry this sale settles, when the page was opened from one. */
  inquiry: { id: string; name: string } | null = null;

  // The bill
  lines: SaleLine[] = [];
  discount: number | null = null;
  quote: CounterSaleQuote | null = null;
  quoteError = '';
  quoting = false;

  // Customer and payment
  customerName = '';
  customerPhone = '';
  customerEmail = '';
  state = '';
  paymentMode: CounterPaymentMode = 'CASH';
  paymentReference = '';
  buyerPan = '';
  buyerGstin = '';
  note = '';

  saving = false;
  saveError = '';
  /** The order just recorded; the form is replaced by its confirmation. */
  saved: AdminOrder | null = null;
  downloading = false;

  readonly modes: { value: CounterPaymentMode; label: string }[] = [
    { value: 'CASH', label: 'Cash' },
    { value: 'UPI', label: 'UPI' },
    { value: 'CARD', label: 'Card' },
    { value: 'BANK_TRANSFER', label: 'Bank transfer' },
  ];

  private quoteRequests = new Subject<CounterSaleRequest | null>();
  private quoteSub: Subscription = this.quoteRequests
    .pipe(
      debounceTime(350),
      switchMap((request) => {
        if (!request) return of({ quote: null as CounterSaleQuote | null, error: '' });
        this.quoting = true;
        return this.counterSaleService.quote(request).pipe(
          switchMap((quote) => of({ quote: quote as CounterSaleQuote | null, error: '' })),
          catchError((err) => of({ quote: null as CounterSaleQuote | null, error: this.message(err, 'Could not work out the total.') })),
        );
      }),
    )
    .subscribe(({ quote, error }) => {
      this.quoting = false;
      this.quote = quote;
      this.quoteError = error;
      if (quote && !quote.cashAllowed && this.paymentMode === 'CASH') {
        this.paymentMode = 'UPI';
      }
    });

  ngOnInit(): void {
    // Opened from Inquiries, "Create sale": the customer and the idea arrive in the navigation state.
    const from = (typeof history !== 'undefined' ? history.state?.inquiry : null) as
      | { id?: string; name?: string; email?: string; phone?: string; concept?: string }
      | null
      | undefined;
    if (from?.id) {
      this.inquiry = { id: from.id, name: from.name || 'the customer' };
      this.customerName = from.name || '';
      this.customerPhone = from.phone || '';
      this.customerEmail = from.email || '';
      this.customDescription = (from.concept || '').replace(/\s+/g, ' ').trim().slice(0, 250);
    }
    // Without the list the sale simply comes from the main stock.
    this.counterSaleService.stores().subscribe({
      next: (stores) => (this.stores = (stores || []).filter((s) => !!s?.id)),
      error: () => (this.stores = []),
    });
  }

  ngOnDestroy(): void {
    this.quoteSub.unsubscribe();
  }

  // ---- finding pieces ---------------------------------------------------

  /** Enter in the search box: an exact SKU (a scanned label) is added at once, otherwise a name search runs. */
  find(): void {
    const term = this.search.trim();
    if (!term || this.searching) return;
    this.searching = true;
    this.searchError = '';
    this.results = [];
    this.productService.getProductBySku(term).subscribe({
      next: (product) => {
        this.searching = false;
        this.add(product);
      },
      error: () => {
        this.productService.getProducts(term, { size: 8 }).subscribe({
          next: (page) => {
            this.searching = false;
            this.results = page?.content ?? [];
            if (!this.results.length) this.searchError = `Nothing found for "${term}".`;
          },
          error: (err) => {
            this.searching = false;
            this.searchError = this.message(err, 'Search failed.');
          },
        });
      },
    });
  }

  add(product: any): void {
    if (!product?.id) return;
    const existing = this.lines.find((l) => l.productId === product.id);
    if (existing) {
      existing.quantity += 1;
    } else {
      this.lines.push({
        key: product.id,
        makingDays: 0,
        productId: product.id,
        name: product.name || 'Unnamed piece',
        sku: product.sku || '',
        stock: product.stock ?? null,
        mainStock: product.stock ?? null,
        madeToOrder: product.madeToOrder === true,
        quantity: 1,
        unitPrice: Number(product.price) || 0,
      });
    }
    this.search = '';
    this.results = [];
    this.searchError = '';
    this.refreshStock();
    this.requote();
  }

  get canAddCustom(): boolean {
    return this.customDescription.trim().length > 0 && Number(this.customPrice) > 0;
  }

  /** Adds a piece that is not in the catalogue: described in words, priced by hand. */
  addCustom(): void {
    if (!this.canAddCustom) return;
    const making = Math.max(0, Math.floor(Number(this.customMakingDays) || 0));
    this.lines.push({
      key: `custom-${Date.now()}-${this.lines.length}`,
      productId: null,
      makingDays: making,
      name: this.customDescription.trim().slice(0, 250),
      sku: '',
      stock: null,
      mainStock: null,
      madeToOrder: true,
      quantity: 1,
      unitPrice: Number(this.customPrice),
    });
    this.customDescription = '';
    this.customPrice = null;
    this.customMakingDays = null;
    this.requote();
  }

  /** The shop changed: show each line's count at the place the pieces will be taken from. */
  storeChanged(): void {
    this.refreshStock();
  }

  /**
   * With a shop chosen, a line shows that shop's count of the piece (0 when
   * the shop holds none). With the main stock chosen it shows the product's
   * own figure. A lookup that fails leaves the count unknown; the server
   * still refuses a sale the shop cannot cover.
   */
  private refreshStock(): void {
    const storeId = this.storeId;
    for (const line of this.lines) {
      if (line.madeToOrder || !line.productId) continue;
      if (!storeId) {
        line.stock = line.mainStock;
        continue;
      }
      line.stock = null;
      this.stockService.getProductStock(line.productId).subscribe({
        next: (locations) => {
          if (this.storeId !== storeId) return; // the shop changed while this was loading
          const here = (locations?.stores || []).find((s) => s.storeId === storeId);
          line.stock = here ? Number(here.quantity) || 0 : 0;
        },
        error: () => {
          if (this.storeId === storeId) line.stock = null;
        },
      });
    }
  }

  remove(line: SaleLine): void {
    this.lines = this.lines.filter((l) => l !== line);
    this.requote();
  }

  /**
   * True when the line asks for more than the chosen place holds. A
   * made-to-order piece has no stock figure, and an unknown count is left to
   * the server, which checks every sale again.
   */
  overStock(line: SaleLine): boolean {
    return !line.madeToOrder && line.stock !== null && line.quantity > line.stock;
  }

  lineValue(line: SaleLine): number {
    return (Number(line.unitPrice) || 0) * (Number(line.quantity) || 0);
  }

  requote(): void {
    this.quote = null;
    this.quoteError = '';
    this.quoteRequests.next(this.lines.length ? { lines: this.requestLines(), discount: this.discount || 0 } : null);
  }

  // ---- recording the sale -----------------------------------------------

  get canSave(): boolean {
    return !!this.quote && !this.saving && !this.quoting && this.lines.length > 0
      && this.customerName.trim().length > 0 && /^[6-9][0-9]{9}$/.test(this.customerPhone.replace(/\D/g, '').slice(-10))
      && (!this.quote.panRequired || this.buyerPan.trim().length === 10)
      && !this.lines.some((l) => this.overStock(l));
  }

  save(): void {
    if (!this.canSave) return;
    this.saving = true;
    this.saveError = '';
    this.counterSaleService
      .create({
        customerName: this.customerName.trim(),
        customerPhone: this.customerPhone.trim(),
        customerEmail: this.customerEmail.trim() || null,
        state: this.state.trim() || null,
        storeId: this.storeId || null,
        lines: this.requestLines(),
        discount: this.discount || 0,
        paymentMode: this.paymentMode,
        paymentReference: this.paymentReference.trim() || null,
        buyerPan: this.buyerPan.trim() || null,
        buyerGstin: this.buyerGstin.trim() || null,
        note: this.note.trim() || null,
        inquiryId: this.inquiry?.id || null,
      })
      .subscribe({
        next: (order) => {
          this.saving = false;
          this.saved = order;
        },
        error: (err) => {
          this.saving = false;
          this.saveError = this.message(err, 'The sale could not be recorded.');
        },
      });
  }

  downloadInvoice(): void {
    if (!this.saved || this.downloading) return;
    this.downloading = true;
    this.orderService.downloadInvoice(this.saved.id).subscribe({
      next: (blob) => {
        this.downloading = false;
        saveBlobAs(blob, `invoice-${this.saved?.orderNumber || this.saved?.id}.pdf`);
      },
      error: (err) => {
        this.downloading = false;
        this.saveError = this.message(err, 'The invoice is not ready yet; open the order and try again.');
      },
    });
  }

  newSale(): void {
    this.saved = null;
    this.inquiry = null;
    this.customDescription = '';
    this.customPrice = null;
    this.customMakingDays = null;
    // The shop stays selected: the next sale is at the same counter.
    this.lines = [];
    this.discount = null;
    this.quote = null;
    this.quoteError = '';
    this.customerName = '';
    this.customerPhone = '';
    this.customerEmail = '';
    this.state = '';
    this.paymentMode = 'CASH';
    this.paymentReference = '';
    this.buyerPan = '';
    this.buyerGstin = '';
    this.note = '';
    this.saveError = '';
  }

  trackLine(_i: number, line: SaleLine): string {
    return line.key;
  }

  private requestLines() {
    return this.lines.map((l) => ({
      productId: l.productId,
      quantity: Math.max(1, Math.floor(Number(l.quantity) || 1)),
      unitPrice: Number(l.unitPrice) || 0,
      description: l.productId ? null : l.name,
      makingDays: l.productId ? null : l.makingDays,
    }));
  }

  private message(err: unknown, fallback: string): string {
    if (err instanceof HttpErrorResponse) {
      return err.error?.message || err.error?.detail || fallback;
    }
    return fallback;
  }
}
