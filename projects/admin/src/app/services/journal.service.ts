import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { environment } from '../../environments/environment';

/**
 * One buying guide of the storefront Journal. Mirrors AdminJournalArticleDTO.
 *
 * `body` is plain text: a line starting with "## " is a section heading and a
 * blank line separates paragraphs. It is never HTML.
 */
export interface JournalGuide {
  id: string;
  /** URL segment on the storefront: /journal/<slug>. */
  slug: string;
  title: string;
  summary: string | null;
  topic: string | null;
  readingMinutes: number | null;
  body: string;
  /** Only published guides are shown on the storefront and listed in the sitemap. */
  published: boolean;
  createdAt?: string | null;
  updatedAt?: string | null;
}

/** POST / PUT body; the server owns id and the dates. */
export interface JournalGuideRequest {
  slug: string;
  title: string;
  summary: string;
  topic: string;
  /** null lets the server estimate it from the length of the body. */
  readingMinutes: number | null;
  body: string;
  published: boolean;
}

@Injectable({
  providedIn: 'root'
})
export class JournalService {
  private http = inject(HttpClient);
  private apiUrl = `${environment.apiUrl}/admin/journal`;

  /** Every guide, drafts included, newest first. */
  getGuides(): Observable<JournalGuide[]> {
    return this.http.get<JournalGuide[]>(this.apiUrl).pipe(
      map(res => (Array.isArray(res) ? res : []))
    );
  }

  createGuide(body: JournalGuideRequest): Observable<JournalGuide> {
    return this.http.post<JournalGuide>(this.apiUrl, body);
  }

  updateGuide(id: string, body: JournalGuideRequest): Observable<JournalGuide> {
    return this.http.put<JournalGuide>(`${this.apiUrl}/${id}`, body);
  }

  /** Removes the guide for good; to take one off the storefront and keep the text, unpublish it instead. */
  deleteGuide(id: string): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }
}
