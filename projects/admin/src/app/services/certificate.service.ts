import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpEvent, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Page } from '../core/page';

/** Mirrors CertificateDTO: one row of the certificate register behind the storefront's verify page. */
export interface Certificate {
  id: string;
  reportNumber: string;
  lab: string;
  /** ISO date (yyyy-MM-dd), or null. */
  dateIssued: string | null;
  /** The stone or piece as the report describes it. */
  productName: string | null;
  carat: number | null;
  color: string | null;
  clarity: string | null;
  cut: string | null;
  shape: string | null;
  /** The uploaded report, PDF or image. */
  fileUrl: string | null;
  /** Set by the server to fileUrl when that file is an image. */
  imageUrl: string | null;
  /** Linked product, when there is one. */
  productId: string | null;
  productSku: string | null;
  linkedProductName: string | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/** POST / PUT body. PUT replaces every field, so a value left out is cleared. */
export interface CertificateRequest {
  reportNumber: string;
  lab: string;
  dateIssued?: string | null;
  productName?: string | null;
  carat?: number | null;
  color?: string | null;
  clarity?: string | null;
  cut?: string | null;
  shape?: string | null;
  fileUrl?: string | null;
  /** Link by SKU (wins when both are sent) or by product id; neither means no link. */
  productSku?: string | null;
  productId?: string | null;
}

/** Body of POST /products/upload-image. */
export interface UploadResponse {
  url?: string;
  error?: string;
}

@Injectable({
  providedIn: 'root'
})
export class CertificateService {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/admin/certificates`;

  /** Newest first; `search` matches part of the report number. */
  getCertificates(search: string = '', page: number = 0, size: number = 20): Observable<Page<Certificate>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (search.trim()) {
      params = params.set('search', search.trim());
    }
    return this.http.get<Page<Certificate>>(this.apiUrl, { params });
  }

  getCertificate(id: string): Observable<Certificate> {
    return this.http.get<Certificate>(`${this.apiUrl}/${id}`);
  }

  createCertificate(body: CertificateRequest): Observable<Certificate> {
    return this.http.post<Certificate>(this.apiUrl, body);
  }

  updateCertificate(id: string, body: CertificateRequest): Observable<Certificate> {
    return this.http.put<Certificate>(`${this.apiUrl}/${id}`, body);
  }

  deleteCertificate(id: string): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }

  /**
   * Sends the report file through the same endpoint product photos use
   * (it needs the same `products.write` permission) and reports progress.
   * A PDF is stored as it is; a photo is converted to WebP like a product photo.
   */
  uploadFile(file: File): Observable<HttpEvent<UploadResponse>> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<UploadResponse>(`${environment.apiUrl}/products/upload-image`, formData, {
      reportProgress: true,
      observe: 'events',
    });
  }
}
