import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';
import { Page } from '../core/page';

export type ReviewStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

/** Mirrors AdminReviewDTO in the store API. The reviewer is a display name only. */
export interface AdminReview {
  id: string;
  rating: number | null;
  comment: string | null;
  status: ReviewStatus;
  createdAt: string;
  moderatedAt: string | null;
  moderationNote: string | null;
  productId: string | null;
  productName: string | null;
  productSku: string | null;
  reviewerName: string;
}

@Injectable({
  providedIn: 'root'
})
export class ReviewService {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/admin/reviews`;

  /** Newest first. Leave `status` out for every review. */
  getReviews(status: ReviewStatus | null, page: number = 0, size: number = 20): Observable<Page<AdminReview>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (status) {
      params = params.set('status', status);
    }
    return this.http.get<Page<AdminReview>>(this.apiUrl, { params });
  }

  approve(id: string): Observable<AdminReview> {
    return this.http.post<AdminReview>(`${this.apiUrl}/${id}/approve`, {});
  }

  reject(id: string, note?: string): Observable<AdminReview> {
    return this.http.post<AdminReview>(`${this.apiUrl}/${id}/reject`, note ? { note } : {});
  }

  delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}
