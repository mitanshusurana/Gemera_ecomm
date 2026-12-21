import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { AdminOrder } from './order.service';

export type CounterPaymentMode = 'CASH' | 'UPI' | 'CARD' | 'BANK_TRANSFER';

export interface CounterSaleLine {
  productId: string;
  quantity: number;
  /** Price charged per piece before tax; the product's price when absent. */
  unitPrice?: number | null;
}

/** Mirrors CounterSaleRequest on the server. */
export interface CounterSaleRequest {
  customerName?: string;
  customerPhone?: string;
  customerEmail?: string | null;
  state?: string | null;
  lines: CounterSaleLine[];
  /** The shop the pieces are taken from; absent means the main stock. */
  storeId?: string | null;
  discount?: number | null;
  paymentMode?: CounterPaymentMode;
  paymentReference?: string | null;
  buyerPan?: string | null;
  buyerGstin?: string | null;
  note?: string | null;
}

/** Totals as the server computes them; nothing is saved to produce a quote. */
export interface CounterSaleQuote {
  subtotal: number;
  discount: number;
  tax: number;
  total: number;
  /** A PAN is needed from Rs 2,00,000 (Rule 114B). */
  panRequired: boolean;
  /** Cash cannot be taken from Rs 2,00,000 (Section 269ST). */
  cashAllowed: boolean;
}

@Injectable({ providedIn: 'root' })
export class CounterSaleService {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/admin/counter-sales`;

  /** The shops, from the public list every signed-in member of staff can read. */
  stores(): Observable<{ id: string; name: string }[]> {
    return this.http.get<{ id: string; name: string }[]>(`${environment.apiUrl}/stores`);
  }

  quote(request: CounterSaleRequest): Observable<CounterSaleQuote> {
    return this.http.post<CounterSaleQuote>(`${this.apiUrl}/quote`, request);
  }

  /** Records the sale; the order it creates is read through the ordinary order endpoints. */
  create(request: CounterSaleRequest): Observable<AdminOrder> {
    return this.http.post<AdminOrder>(this.apiUrl, request);
  }
}
