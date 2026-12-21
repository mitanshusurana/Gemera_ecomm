import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { ApiConfigService } from './api-config.service';

/**
 * The Journal: buying guides shown at /journal and /journal/:slug.
 *
 * Staff write the guides in the Admin (Journal page); the store API serves the
 * published ones. Content rules (see AGENTS.md): general, conservative
 * gemmology only. No prices, no claims about this shop's stock, no promise
 * that a stone is certified, and astrological use described as tradition,
 * never as a result.
 */

/** One row of GET /journal: enough for a card and a link. */
export interface JournalSummary {
  /** URL segment: /journal/<slug>. */
  slug: string;
  title: string;
  /** One or two sentences; also the meta description. */
  summary: string;
  /** Short label shown above the title. */
  topic: string;
  readingMinutes: number;
}

/** GET /journal/{slug}: a published guide with its body. */
export interface JournalArticle extends JournalSummary {
  /**
   * Plain text. A line starting with "## " is a section heading and a blank
   * line separates paragraphs. It is never HTML: render it with
   * parseJournalBody() and text interpolation.
   */
  body: string;
}

export interface JournalSection {
  /** Empty for text that comes before the first heading. */
  heading: string;
  paragraphs: string[];
}

/** Lower-case letters and digits in groups joined by single hyphens, as the API stores them. */
const SLUG_PATTERN = /^[a-z0-9]+(-[a-z0-9]+)*$/;

/** The slug as the API stores it, or an empty string when it cannot be one. */
export function normaliseJournalSlug(slug: string | null | undefined): string {
  const key = (slug ?? '').trim().toLowerCase();
  return SLUG_PATTERN.test(key) ? key : '';
}

/**
 * Splits a guide's body into sections. A line starting with "## " opens a
 * section; a blank line ends a paragraph; lines that follow each other without
 * a blank line between them are joined into one paragraph. Everything stays
 * text, so mark-up typed into a guide is shown as typed.
 */
export function parseJournalBody(body: string | null | undefined): JournalSection[] {
  const sections: JournalSection[] = [];
  let lines: string[] = [];
  const endParagraph = () => {
    if (lines.length === 0) return;
    if (sections.length === 0) sections.push({ heading: '', paragraphs: [] });
    sections[sections.length - 1].paragraphs.push(lines.join(' '));
    lines = [];
  };
  for (const raw of (body ?? '').replace(/\r\n?/g, '\n').split('\n')) {
    const line = raw.trim();
    if (line.startsWith('## ')) {
      endParagraph();
      sections.push({ heading: line.slice(3).trim(), paragraphs: [] });
    } else if (line === '') {
      endParagraph();
    } else {
      lines.push(line);
    }
  }
  endParagraph();
  return sections;
}

/** Word count of a guide's headings and paragraphs, for structured data. */
export function journalWordCount(sections: JournalSection[]): number {
  return sections
    .flatMap((s) => [s.heading, ...s.paragraphs])
    .join(' ')
    .split(/\s+/)
    .filter(Boolean).length;
}

@Injectable({
  providedIn: 'root'
})
export class JournalService {
  private http = inject(HttpClient);
  private apiConfig = inject(ApiConfigService);
  private baseUrl = this.apiConfig.getEndpoint('journal');

  /** Published guides, newest first, without their bodies. */
  listArticles(): Observable<JournalSummary[]> {
    return this.http
      .get<JournalSummary[]>(this.baseUrl)
      .pipe(map((res) => (Array.isArray(res) ? res : [])));
  }

  /** One published guide; the API answers 404 for an unknown slug or a draft. */
  getArticle(slug: string): Observable<JournalArticle> {
    return this.http.get<JournalArticle>(`${this.baseUrl}/${encodeURIComponent(slug)}`);
  }
}
